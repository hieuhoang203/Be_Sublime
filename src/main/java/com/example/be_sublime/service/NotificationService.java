package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.config.firebase.FirebaseConfig;
import com.example.be_sublime.config.redis.CacheInvalidationService;
import com.example.be_sublime.config.redis.RedisService;
import com.example.be_sublime.config.websocket.NotificationWebSocketHandler;
import com.example.be_sublime.entity.Follow;
import com.example.be_sublime.entity.Notification;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.entity.UserFcmToken;
import com.example.be_sublime.repository.FollowRepository;
import com.example.be_sublime.repository.NotificationRepository;
import com.example.be_sublime.repository.UserFcmTokenRepository;
import com.example.be_sublime.repository.UserRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private static final Duration NOTIF_TTL = Duration.ofMinutes(2);

    private final NotificationRepository notificationRepository;
    private final UserFcmTokenRepository fcmTokenRepository;
    private final UserRepository userRepository;
    private final FollowRepository followRepository;
    private final NotificationWebSocketHandler webSocketHandler;
    private final FirebaseConfig firebaseConfig;
    private final RedisService redisService;
    private final CacheInvalidationService cacheInvalidationService;
    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${resend.frontend-url:http://localhost:3000}")
    private String frontendUrl;

    public static String displayName(User user) {
        if (user == null) return "Sublime";
        if (user.getStageName() != null && !user.getStageName().isBlank()) {
            return user.getStageName().trim();
        }
        String full = ((user.getFirstName() != null ? user.getFirstName() : "") + " "
                + (user.getLastName() != null ? user.getLastName() : "")).trim();
        return full.isEmpty() ? user.getEmail() : full;
    }

    public static String resolveSectionRoute(String type, String link) {
        if (type == null) return link != null ? link : "/";
        return switch (type) {
            case "ARTIST_REGISTERED" -> "/admin/artists";
            case "SONG_SUBMITTED" -> "/admin/songs";
            case "SONG_APPROVED", "SONG_REJECTED", "COLLAB_INVITED", "COLLAB_ACCEPTED", "COLLAB_DECLINED", "SONG_MOMENT" -> "/artist/songs";
            case "ALBUM_STATUS_UPDATED" -> "/artist/albums";
            case "SONG_LIKED", "ARTIST_FOLLOWED" -> "/artist/analytics";
            case "ALBUM_PUBLISHED" -> "/user/library";
            case "PLAYLIST_COLLAB_ADDED", "PLAYLIST_COLLAB_REMOVED" -> "/user/playlists";
            case "ARTIST_APPROVED" -> "/artist";
            default -> {
                if (link != null && link.startsWith("/user/playlist/")) yield "/user/playlists";
                yield link != null && !link.isBlank() ? link : "/";
            }
        };
    }

    private Map<String, Object> toDto(Notification n) {
        Map<String, Object> dto = new HashMap<>();
        dto.put("id", n.getId());
        dto.put("type", n.getType());
        dto.put("title", n.getTitle());
        dto.put("message", n.getMessage());
        dto.put("link", n.getLink() != null ? n.getLink() : "/");
        dto.put("sectionRoute", resolveSectionRoute(n.getType(), n.getLink()));
        dto.put("imageUrl", n.getImageUrl());
        dto.put("isRead", Boolean.TRUE.equals(n.getIsRead()));
        dto.put("createdDate", n.getCreatedDate());
        User actor = n.getActor();
        if (actor != null) {
            dto.put("actorId", actor.getId());
            dto.put("actorName", displayName(actor));
            dto.put("actorAvatar", actor.getAvatar());
        } else {
            dto.put("actorId", null);
            dto.put("actorName", "Sublime");
            dto.put("actorAvatar", null);
        }
        return dto;
    }

    /**
     * Persists notification in PostgreSQL, pushes instantly over WebSocket,
     * and dispatches Firebase Cloud Messaging (FCM) push to all registered devices.
     */
    @Transactional
    public void notifyUser(
            User recipient,
            User actor,
            String type,
            String title,
            String message,
            String link,
            String imageUrl
    ) {
        if (recipient == null) return;
        if (actor != null && Objects.equals(recipient.getId(), actor.getId())) {
            return;
        }

        Notification saved = notificationRepository.save(Notification.builder()
                .recipient(recipient)
                .actor(actor)
                .type(type)
                .title(title)
                .message(message)
                .link(link != null ? link : "/")
                .imageUrl(imageUrl != null ? imageUrl : (actor != null ? actor.getAvatar() : null))
                .isRead(false)
                .createdDate(new Timestamp(System.currentTimeMillis()))
                .build());

        Map<String, Object> dto = toDto(saved);
        cacheInvalidationService.evictNotificationUnread(recipient.getId());

        // 1. Live in-app WebSocket push
        webSocketHandler.pushToUser(recipient.getId(), dto);

        // 2. Firebase Cloud Messaging push (async so caller API stays snappy)
        List<String> tokens = fcmTokenRepository.findByUserId(recipient.getId())
                .stream()
                .map(UserFcmToken::getToken)
                .filter(t -> t != null && !t.isBlank())
                .distinct()
                .toList();

        if (!tokens.isEmpty() && firebaseConfig.isFirebaseReady()) {
            String notificationId = saved.getId();
            String finalLink = saved.getLink();
            String finalImage = saved.getImageUrl();
            CompletableFuture.runAsync(() ->
                    dispatchFcmPush(tokens, notificationId, type, title, message, finalLink, finalImage)
            );
        }
    }

    @Transactional
    public void notifyAdmins(
            User actor,
            String type,
            String title,
            String message,
            String link,
            String imageUrl
    ) {
        List<User> admins = userRepository.findByRoleIgnoreCaseOrderByCreatedDateDesc(Constant.Role.ADMIN.name());
        for (User admin : admins) {
            if (Objects.equals(admin.getStatus(), Constant.StatusUser.ACTIVE)) {
                notifyUser(admin, actor, type, title, message, link, imageUrl);
            }
        }
    }

    @Transactional
    public void notifyArtistFollowers(
            User artist,
            String type,
            String title,
            String message,
            String link,
            String imageUrl
    ) {
        if (artist == null) return;
        List<Follow> followers = followRepository.findByIdolId(artist.getId());
        for (Follow f : followers) {
            if (f.getUser() != null) {
                notifyUser(f.getUser(), artist, type, title, message, link, imageUrl);
            }
        }
    }

    private void dispatchFcmPush(
            List<String> tokens,
            String notificationId,
            String type,
            String title,
            String message,
            String link,
            String imageUrl
    ) {
        try {
            String oauthToken = firebaseConfig.getAccessToken();
            if (oauthToken == null || oauthToken.isBlank()) {
                return;
            }

            String base = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
            String fullClickUrl = (link != null && link.startsWith("http"))
                    ? link
                    : base + (link != null && link.startsWith("/") ? link : "/" + (link != null ? link : ""));

            Map<String, String> dataPayload = new HashMap<>();
            dataPayload.put("id", notificationId != null ? notificationId : "");
            dataPayload.put("type", type != null ? type : "GENERAL");
            dataPayload.put("title", title != null ? title : "Sublime");
            dataPayload.put("message", message != null ? message : "");
            dataPayload.put("link", link != null ? link : "/");
            if (imageUrl != null && !imageUrl.isBlank()) {
                dataPayload.put("imageUrl", imageUrl);
            }

            Map<String, Object> notificationBlock = new HashMap<>();
            notificationBlock.put("title", title);
            notificationBlock.put("body", message);
            if (imageUrl != null && !imageUrl.isBlank()) {
                notificationBlock.put("image", imageUrl);
            }

            Map<String, Object> webpushNotification = new HashMap<>();
            webpushNotification.put("title", title);
            webpushNotification.put("body", message);
            webpushNotification.put("icon", base + "/logo.png");
            if (imageUrl != null && !imageUrl.isBlank()) {
                webpushNotification.put("image", imageUrl);
            }

            Map<String, Object> webpushBlock = new HashMap<>();
            webpushBlock.put("notification", webpushNotification);
            webpushBlock.put("fcm_options", Map.of("link", fullClickUrl));

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(oauthToken);

            String fcmUrl = firebaseConfig.getFcmSendUrl();
            int successCount = 0;

            for (String deviceToken : tokens) {
                Map<String, Object> msgBody = new HashMap<>();
                msgBody.put("token", deviceToken);
                msgBody.put("notification", notificationBlock);
                msgBody.put("data", dataPayload);
                msgBody.put("webpush", webpushBlock);

                Map<String, Object> requestPayload = Map.of("message", msgBody);
                try {
                    restTemplate.postForEntity(fcmUrl, new HttpEntity<>(requestPayload, headers), String.class);
                    successCount++;
                } catch (HttpClientErrorException e) {
                    String respBody = e.getResponseBodyAsString();
                    if (e.getStatusCode().value() == 404 || respBody.contains("UNREGISTERED") || respBody.contains("INVALID_ARGUMENT")) {
                        fcmTokenRepository.findByToken(deviceToken).ifPresent(fcmTokenRepository::delete);
                    }
                    log.debug("FCM send failed for token: {} ({})", e.getStatusCode(), respBody);
                } catch (Exception e) {
                    log.debug("FCM send error: {}", e.getMessage());
                }
            }
            log.info("FCM HTTP v1 push dispatched: {}/{} delivered", successCount, tokens.size());
        } catch (Exception e) {
            log.warn("FCM push error: {}", e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getMyNotifications(String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        User user = userOpt.get();
        Map<String, Object> data = redisService.getOrLoad(
                "notif:inbox:" + user.getId(),
                NOTIF_TTL,
                new TypeReference<Map<String, Object>>() {},
                () -> {
                    List<Map<String, Object>> items = notificationRepository
                            .findTop50ByRecipientIdOrderByCreatedDateDesc(user.getId())
                            .stream()
                            .map(this::toDto)
                            .toList();
                    List<Notification> allUnread = notificationRepository.findByRecipientIdAndIsReadFalse(user.getId());
                    long unreadCount = allUnread.size();

                    Map<String, Long> unreadByType = new HashMap<>();
                    Map<String, Long> unreadByRoute = new HashMap<>();
                    for (Notification n : allUnread) {
                        String typeKey = n.getType() != null ? n.getType() : "GENERAL";
                        unreadByType.merge(typeKey, 1L, Long::sum);
                        String routeKey = resolveSectionRoute(n.getType(), n.getLink());
                        unreadByRoute.merge(routeKey, 1L, Long::sum);
                    }

                    Map<String, Object> payload = new HashMap<>();
                    payload.put("items", items);
                    payload.put("unreadCount", unreadCount);
                    payload.put("unreadByType", unreadByType);
                    payload.put("unreadByRoute", unreadByRoute);
                    payload.put("fcmReady", firebaseConfig.isFirebaseReady());
                    return payload;
                }
        );
        map.put(Constant.RESPONSE_KEY.DATA, data);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> markRouteAsRead(String route, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        String targetRoute = route != null ? route.trim() : "";
        List<Notification> unread = notificationRepository.findByRecipientIdAndIsReadFalse(userOpt.get().getId());
        List<Notification> matched = new java.util.ArrayList<>();
        for (Notification n : unread) {
            if (targetRoute.equals(resolveSectionRoute(n.getType(), n.getLink()))) {
                n.setIsRead(true);
                matched.add(n);
            }
        }
        if (!matched.isEmpty()) {
            notificationRepository.saveAll(matched);
            cacheInvalidationService.evictNotificationUnread(userOpt.get().getId());
        }
        map.put(Constant.RESPONSE_KEY.DATA, Map.of("route", targetRoute, "updated", matched.size()));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> markAsRead(String notificationId, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        Optional<Notification> notifOpt = notificationRepository.findById(notificationId);
        if (userOpt.isEmpty() || notifOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Notification not found."));
            return map;
        }

        Notification n = notifOpt.get();
        if (n.getRecipient() == null || !n.getRecipient().getId().equals(userOpt.get().getId())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "Permission denied."));
            return map;
        }
        n.setIsRead(true);
        notificationRepository.save(n);
        cacheInvalidationService.evictNotificationUnread(userOpt.get().getId());

        map.put(Constant.RESPONSE_KEY.DATA, toDto(n));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> markAllAsRead(String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        List<Notification> unread = notificationRepository.findByRecipientIdAndIsReadFalse(userOpt.get().getId());
        for (Notification n : unread) {
            n.setIsRead(true);
        }
        if (!unread.isEmpty()) {
            notificationRepository.saveAll(unread);
            cacheInvalidationService.evictNotificationUnread(userOpt.get().getId());
        }

        map.put(Constant.RESPONSE_KEY.DATA, Map.of("updated", unread.size()));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> deleteNotification(String notificationId, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        Optional<Notification> notifOpt = notificationRepository.findById(notificationId);
        if (userOpt.isEmpty() || notifOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Notification not found."));
            return map;
        }
        Notification n = notifOpt.get();
        if (n.getRecipient() == null || !n.getRecipient().getId().equals(userOpt.get().getId())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "Permission denied."));
            return map;
        }
        notificationRepository.delete(n);
        cacheInvalidationService.evictNotificationUnread(userOpt.get().getId());
        map.put(Constant.RESPONSE_KEY.DATA, notificationId);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> registerFcmToken(String token, String deviceInfo, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        if (token == null || token.isBlank()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR400", "FCM token is required."));
            return map;
        }
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }

        User user = userOpt.get();
        String trimmed = token.trim();
        Timestamp now = new Timestamp(System.currentTimeMillis());

        Optional<UserFcmToken> existingOpt = fcmTokenRepository.findByToken(trimmed);
        if (existingOpt.isPresent()) {
            UserFcmToken existing = existingOpt.get();
            existing.setUser(user);
            existing.setDeviceInfo(deviceInfo != null ? deviceInfo : existing.getDeviceInfo());
            existing.setUpdatedDate(now);
            fcmTokenRepository.save(existing);
        } else {
            fcmTokenRepository.save(UserFcmToken.builder()
                    .user(user)
                    .token(trimmed)
                    .deviceInfo(deviceInfo != null ? deviceInfo : "Web")
                    .createdDate(now)
                    .updatedDate(now)
                    .build());
        }

        map.put(Constant.RESPONSE_KEY.DATA, Map.of("registered", true, "fcmReady", firebaseConfig.isFirebaseReady()));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> unregisterFcmToken(String token) {
        Map<Object, Object> map = new HashMap<>();
        if (token != null && !token.isBlank()) {
            fcmTokenRepository.deleteByToken(token.trim());
        }
        map.put(Constant.RESPONSE_KEY.DATA, Map.of("removed", true));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

}
