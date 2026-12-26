package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.common.TextSearchUtil;
import com.example.be_sublime.config.email.ResendMailService;
import com.example.be_sublime.config.redis.CacheInvalidationService;
import com.example.be_sublime.entity.Album;
import com.example.be_sublime.entity.Follow;
import com.example.be_sublime.entity.LikedSong;
import com.example.be_sublime.entity.Own;
import com.example.be_sublime.entity.PlayList;
import com.example.be_sublime.entity.RecentSong;
import com.example.be_sublime.entity.Song;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.AlbumRepository;
import com.example.be_sublime.repository.FollowRepository;
import com.example.be_sublime.repository.LikedSongRepository;
import com.example.be_sublime.repository.OwnRepository;
import com.example.be_sublime.repository.PlayListRepository;
import com.example.be_sublime.repository.RecentSongRepository;
import com.example.be_sublime.repository.SongRepository;
import com.example.be_sublime.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;
    private final OwnRepository ownRepository;
    private final AlbumRepository albumRepository;
    private final FollowRepository followRepository;
    private final LikedSongRepository likedSongRepository;
    private final PlayListRepository playListRepository;
    private final RecentSongRepository recentSongRepository;
    private final SongRepository songRepository;
    private final ResendMailService resendMailService;
    private final NotificationService notificationService;
    private final CacheInvalidationService cacheInvalidationService;

    private Map<String, Object> toSafeDto(User user) {
        Map<String, Object> dto = new HashMap<>();
        dto.put("id", user.getId());
        dto.put("firstName", user.getFirstName());
        dto.put("lastName", user.getLastName());
        dto.put("stageName", user.getStageName());
        dto.put("avatar", user.getAvatar());
        dto.put("bio", user.getBio());
        dto.put("location", user.getLocation());
        dto.put("email", user.getEmail());
        dto.put("role", user.getRole());
        dto.put("status", user.getStatus());
        dto.put("createdDate", user.getCreatedDate());
        dto.put("updatedDate", user.getUpdatedDate());
        if (Constant.Role.ARTIST.name().equalsIgnoreCase(user.getRole())) {
            long acceptedSongs = ownRepository.findByUserId(user.getId()).stream()
                    .filter(o -> o.getStatus() == null || Objects.equals(o.getStatus(), Constant.StatusOwn.ACCEPTED))
                    .count();
            dto.put("totalSongs", acceptedSongs);
            dto.put("followerCount", followRepository.countByIdolId(user.getId()));
        } else {
            dto.put("likedCount", likedSongRepository.findByUserIdOrderByCreatedDateDesc(user.getId()).size());
            dto.put("playlistCount", playListRepository.findByUserIdOrderByCreatedDateDesc(user.getId()).size());
            dto.put("followingCount", followRepository.findByUserIdOrderByCreatedDateDesc(user.getId()).size());
        }
        return dto;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getUsers(String role, Byte status, String q) {
        Map<Object, Object> map = new HashMap<>();
        List<User> users = (role != null && !role.isBlank())
                ? userRepository.findByRoleIgnoreCaseOrderByCreatedDateDesc(role.trim())
                : userRepository.findAllByOrderByCreatedDateDesc();

        if (status != null) {
            users = users.stream()
                    .filter(u -> Objects.equals(u.getStatus(), status))
                    .toList();
        }
        if (q != null && !q.isBlank()) {
            users = users.stream()
                    .filter(u -> TextSearchUtil.matchesAny(
                            q,
                            u.getStageName(),
                            u.getFirstName(),
                            u.getLastName(),
                            (u.getFirstName() + " " + u.getLastName()).trim(),
                            u.getEmail(),
                            u.getRole(),
                            u.getLocation()
                    ))
                    .toList();
        }

        List<Map<String, Object>> result = users.stream().map(this::toSafeDto).toList();
        map.put(Constant.RESPONSE_KEY.DATA, result);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getUserDetail(String id) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findById(id);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }

        User user = userOpt.get();
        Map<String, Object> detail = new HashMap<>(toSafeDto(user));
        boolean isArtist = Constant.Role.ARTIST.name().equalsIgnoreCase(user.getRole());

        if (isArtist) {
            List<Song> songs = ownRepository.findByUserId(user.getId()).stream()
                    .filter(o -> o.getStatus() == null || Objects.equals(o.getStatus(), Constant.StatusOwn.ACCEPTED))
                    .map(Own::getSong)
                    .filter(Objects::nonNull)
                    .toList();

            long approvedSongs = songs.stream().filter(s -> Objects.equals(s.getStatus(), (byte) 1)).count();
            long pendingSongs = songs.stream().filter(s -> Objects.equals(s.getStatus(), (byte) 0)).count();
            long rejectedSongs = songs.stream().filter(s -> Objects.equals(s.getStatus(), (byte) 2)).count();

            List<Album> albums = albumRepository.findByUserIdOrderByCreatedDateDesc(user.getId());
            long followerCount = followRepository.countByIdolId(user.getId());

            Map<String, Object> stats = new HashMap<>();
            stats.put("totalSongs", songs.size());
            stats.put("approvedSongs", approvedSongs);
            stats.put("pendingSongs", pendingSongs);
            stats.put("rejectedSongs", rejectedSongs);
            stats.put("totalAlbums", albums.size());
            stats.put("followerCount", followerCount);
            detail.put("stats", stats);

            List<Map<String, Object>> songList = songs.stream().map(s -> {
                Map<String, Object> sm = new HashMap<>();
                sm.put("id", s.getId());
                sm.put("name", s.getName());
                sm.put("avatar", s.getAvatar());
                sm.put("duration", s.getDuration() != null ? s.getDuration() : 0);
                sm.put("status", s.getStatus() != null ? s.getStatus() : 0);
                sm.put("releaseDate", s.getReleaseDate());
                sm.put("createdDate", s.getCreatedDate());
                return sm;
            }).toList();
            detail.put("songs", songList);

            List<Map<String, Object>> albumList = albums.stream().map(a -> {
                Map<String, Object> am = new HashMap<>();
                am.put("id", a.getId());
                am.put("name", a.getName());
                am.put("avatar", a.getAvatar());
                am.put("totalTrack", songRepository.findByAlbumIdOrderByCreatedDateDesc(a.getId()).size());
                am.put("recordLabel", a.getRecordLabel());
                am.put("status", a.getStatus() != null ? a.getStatus() : 1);
                am.put("createdDate", a.getCreatedDate());
                return am;
            }).toList();
            detail.put("albums", albumList);
        } else {
            List<LikedSong> liked = likedSongRepository.findByUserIdOrderByCreatedDateDesc(user.getId());
            List<PlayList> playlists = playListRepository.findByUserIdOrderByCreatedDateDesc(user.getId());
            List<Follow> follows = followRepository.findByUserIdOrderByCreatedDateDesc(user.getId());
            List<RecentSong> recents = recentSongRepository.findTop20ByUserIdOrderByCreatedDateDesc(user.getId());

            Map<String, Object> stats = new HashMap<>();
            stats.put("likedSongsCount", liked.size());
            stats.put("playlistCount", playlists.size());
            stats.put("followingCount", follows.size());
            stats.put("recentPlaysCount", recents.size());
            detail.put("stats", stats);

            List<Map<String, Object>> playlistDtos = playlists.stream().map(p -> {
                Map<String, Object> pm = new HashMap<>();
                pm.put("id", p.getId());
                pm.put("name", p.getName());
                pm.put("avatar", p.getAvatar());
                pm.put("makePublic", Boolean.TRUE.equals(p.getMakePublic()));
                pm.put("createdDate", p.getCreatedDate());
                return pm;
            }).toList();
            detail.put("playlists", playlistDtos);

            List<Map<String, Object>> likedDtos = liked.stream()
                    .limit(12)
                    .filter(ls -> ls.getSong() != null)
                    .map(ls -> {
                        Song s = ls.getSong();
                        Map<String, Object> sm = new HashMap<>();
                        sm.put("id", s.getId());
                        sm.put("name", s.getName());
                        sm.put("avatar", s.getAvatar());
                        sm.put("duration", s.getDuration() != null ? s.getDuration() : 0);
                        sm.put("likedAt", ls.getCreatedDate());
                        return sm;
                    }).toList();
            detail.put("likedSongs", likedDtos);

            List<Map<String, Object>> followingDtos = follows.stream()
                    .limit(12)
                    .filter(f -> f.getIdol() != null)
                    .map(f -> {
                        User idol = f.getIdol();
                        Map<String, Object> fm = new HashMap<>();
                        fm.put("id", idol.getId());
                        fm.put("stageName", idol.getStageName());
                        fm.put("firstName", idol.getFirstName());
                        fm.put("lastName", idol.getLastName());
                        fm.put("avatar", idol.getAvatar());
                        fm.put("email", idol.getEmail());
                        return fm;
                    }).toList();
            detail.put("followingArtists", followingDtos);

            List<Map<String, Object>> recentDtos = recents.stream()
                    .limit(12)
                    .filter(r -> r.getSong() != null)
                    .map(r -> {
                        Song s = r.getSong();
                        Map<String, Object> rm = new HashMap<>();
                        rm.put("id", s.getId());
                        rm.put("name", s.getName());
                        rm.put("avatar", s.getAvatar());
                        rm.put("duration", s.getDuration() != null ? s.getDuration() : 0);
                        rm.put("playedAt", r.getCreatedDate());
                        return rm;
                    }).toList();
            detail.put("recentSongs", recentDtos);
        }

        map.put(Constant.RESPONSE_KEY.DATA, detail);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    public Map<Object, Object> updateUserStatus(String id, Byte status, String adminEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findById(id);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }

        User user = userOpt.get();
        if (user.getEmail().equalsIgnoreCase(adminEmail)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.UNABLE_TO_UPDATE_USER_STATUS.getCode(), "You cannot change your own account status."));
            return map;
        }

        if (!Objects.equals(status, Constant.StatusUser.PENDING)
                && !Objects.equals(status, Constant.StatusUser.ACTIVE)
                && !Objects.equals(status, Constant.StatusUser.INACTIVE)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.UNABLE_TO_UPDATE_USER_STATUS.getCode(), "Invalid status value (0=Pending, 1=Active, 2=Inactive)."));
            return map;
        }

        user.setStatus(status);
        user.setUpdatedBy(adminEmail);
        user.setUpdatedDate(new Timestamp(System.currentTimeMillis()));
        User saved = userRepository.save(user);
        cacheInvalidationService.evictArtistCaches(saved.getId());

        User adminActor = userRepository.findByEmailIgnoreCase(adminEmail).orElse(null);

        if (Constant.Role.ARTIST.name().equalsIgnoreCase(saved.getRole())
                && (Objects.equals(status, Constant.StatusUser.ACTIVE) || Objects.equals(status, Constant.StatusUser.INACTIVE))) {
            String artistName = saved.getStageName() != null && !saved.getStageName().isBlank()
                    ? saved.getStageName()
                    : (saved.getFirstName() + " " + saved.getLastName()).trim();
            boolean approved = Objects.equals(status, Constant.StatusUser.ACTIVE);
            resendMailService.sendArtistStatus(saved.getEmail(), artistName, approved);
            notificationService.notifyUser(
                    saved,
                    adminActor,
                    approved ? "ARTIST_APPROVED" : "ACCOUNT_SUSPENDED",
                    approved ? "Artist Account Approved!" : "Artist Account Suspended",
                    approved
                            ? "Congratulations! Your Sublime for Artists account is now active. Start uploading your tracks."
                            : "Your artist account has been suspended by an administrator.",
                    approved ? "/artist" : "/",
                    null
            );
        } else if (Objects.equals(status, Constant.StatusUser.ACTIVE) || Objects.equals(status, Constant.StatusUser.INACTIVE)) {
            boolean active = Objects.equals(status, Constant.StatusUser.ACTIVE);
            notificationService.notifyUser(
                    saved,
                    adminActor,
                    active ? "ACCOUNT_ACTIVATED" : "ACCOUNT_SUSPENDED",
                    active ? "Account Reactivated" : "Account Suspended",
                    active
                            ? "Your Sublime account has been reactivated by an administrator."
                            : "Your Sublime account has been suspended by an administrator.",
                    "/",
                    null
            );
        }

        map.put(Constant.RESPONSE_KEY.DATA, toSafeDto(saved));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    public Map<Object, Object> deleteUser(String id, String adminEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findById(id);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        if (userOpt.get().getEmail().equalsIgnoreCase(adminEmail)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "You cannot delete your own admin account."));
            return map;
        }

        userRepository.deleteById(id);
        cacheInvalidationService.evictArtistCaches(id);
        map.put(Constant.RESPONSE_KEY.DATA, id);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

}
