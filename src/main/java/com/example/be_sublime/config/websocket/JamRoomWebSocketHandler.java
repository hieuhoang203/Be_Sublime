package com.example.be_sublime.config.websocket;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
@RequiredArgsConstructor
public class JamRoomWebSocketHandler extends TextWebSocketHandler {

    private static final int MAX_ROOM_MESSAGES = 60;
    private static final int MAX_CHAT_LENGTH = 500;

    private final ObjectMapper objectMapper;

    private final Map<String, JamRoom> rooms = new ConcurrentHashMap<>();
    private final Map<String, Participant> participants = new ConcurrentHashMap<>();

    private static class Participant {
        final WebSocketSession session;
        volatile String roomCode;
        volatile String userId;
        volatile String sender;
        volatile String avatar;

        Participant(WebSocketSession session) {
            this.session = session;
            this.userId = session.getId();
            this.sender = "Listener";
        }
    }

    private static class QueueSong {
        final String id;
        final String title;
        final String artist;
        final String album;
        final int duration;
        final String audioUrl;
        final String coverUrl;
        final Set<String> voters = ConcurrentHashMap.newKeySet();

        QueueSong(String id, String title, String artist, String album, int duration, String audioUrl, String coverUrl) {
            this.id = id;
            this.title = title;
            this.artist = artist;
            this.album = album;
            this.duration = duration;
            this.audioUrl = audioUrl;
            this.coverUrl = coverUrl;
        }

        Map<String, Object> toMap() {
            Map<String, Object> m = new HashMap<>();
            m.put("id", id);
            m.put("title", title);
            m.put("artist", artist);
            m.put("album", album);
            m.put("duration", duration);
            m.put("audioUrl", audioUrl);
            m.put("coverUrl", coverUrl);
            m.put("votes", voters.size());
            m.put("voterIds", new ArrayList<>(voters));
            return m;
        }
    }

    private static class JamRoom {
        final String code;
        final Set<String> sessionIds = ConcurrentHashMap.newKeySet();
        final LinkedList<Map<String, Object>> messages = new LinkedList<>();
        final Map<String, QueueSong> queue = new ConcurrentHashMap<>();
        volatile Map<String, Object> currentSong;

        JamRoom(String code) {
            this.code = code;
        }

        synchronized void addMessage(Map<String, Object> msg) {
            messages.addLast(msg);
            while (messages.size() > MAX_ROOM_MESSAGES) {
                messages.removeFirst();
            }
        }

        synchronized List<Map<String, Object>> snapshotMessages() {
            return new ArrayList<>(messages);
        }

        List<Map<String, Object>> snapshotQueue() {
            return queue.values().stream()
                    .sorted(Comparator.comparingInt((QueueSong s) -> s.voters.size()).reversed()
                            .thenComparing(s -> s.title.toLowerCase(Locale.ROOT)))
                    .map(QueueSong::toMap)
                    .toList();
        }
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        participants.put(session.getId(), new Participant(session));
        log.debug("Jam WebSocket connected: {}", session.getId());
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        Participant participant = participants.get(session.getId());
        if (participant == null) {
            return;
        }

        Map<String, Object> payload;
        try {
            payload = objectMapper.readValue(message.getPayload(), new TypeReference<>() {});
        } catch (Exception e) {
            log.warn("Invalid Jam WS JSON from {}: {}", session.getId(), e.getMessage());
            return;
        }

        String type = asString(payload.get("type"), "").toUpperCase(Locale.ROOT);
        switch (type) {
            case "PING" -> sendToSession(session, Map.of("type", "PONG", "ts", Instant.now().toEpochMilli()));
            case "JOIN" -> handleJoin(participant, payload);
            case "CHAT" -> handleChat(participant, payload);
            case "REACTION" -> handleReaction(participant, payload);
            case "PLAY_SONG" -> handlePlaySong(participant, payload);
            case "ADD_QUEUE" -> handleAddQueue(participant, payload);
            case "VOTE_QUEUE" -> handleVoteQueue(participant, payload);
            default -> log.debug("Unknown Jam WS message type: {}", type);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        Participant removed = participants.remove(session.getId());
        if (removed != null && removed.roomCode != null) {
            leaveRoom(removed);
        }
        log.debug("Jam WebSocket closed: {} ({})", session.getId(), status);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("Jam WebSocket transport error for {}: {}", session.getId(), exception.getMessage());
    }

    private void handleJoin(Participant participant, Map<String, Object> payload) {
        String roomCode = normalizeRoomCode(asString(payload.get("roomCode"), "SUB-8492"));
        String sender = asString(payload.get("sender"), "Listener");
        String userId = asString(payload.get("userId"), participant.session.getId());
        String avatar = asString(payload.get("avatar"), null);

        if (participant.roomCode != null && !participant.roomCode.equals(roomCode)) {
            leaveRoom(participant);
        }

        participant.roomCode = roomCode;
        participant.sender = sender.length() > 40 ? sender.substring(0, 40) : sender;
        participant.userId = userId;
        participant.avatar = avatar;

        JamRoom room = rooms.computeIfAbsent(roomCode, JamRoom::new);
        room.sessionIds.add(participant.session.getId());

        // Send full snapshot to the newly joined participant
        Map<String, Object> state = new HashMap<>();
        state.put("type", "ROOM_STATE");
        state.put("roomCode", roomCode);
        state.put("listenerCount", room.sessionIds.size());
        state.put("listeners", buildListenerList(room));
        state.put("messages", room.snapshotMessages());
        state.put("currentSong", room.currentSong);
        state.put("queue", room.snapshotQueue());
        sendToSession(participant.session, state);

        // Broadcast updated presence to everyone in room
        broadcastPresence(room);
    }

    private void handleChat(Participant participant, Map<String, Object> payload) {
        if (participant.roomCode == null) return;
        JamRoom room = rooms.get(participant.roomCode);
        if (room == null) return;

        String text = asString(payload.get("text"), "").trim();
        if (text.isEmpty()) return;
        if (text.length() > MAX_CHAT_LENGTH) {
            text = text.substring(0, MAX_CHAT_LENGTH);
        }

        Map<String, Object> chatMsg = new HashMap<>();
        chatMsg.put("id", UUID.randomUUID().toString());
        chatMsg.put("sender", participant.sender);
        chatMsg.put("userId", participant.userId);
        chatMsg.put("avatar", participant.avatar);
        chatMsg.put("text", text);
        chatMsg.put("timestamp", Instant.now().toEpochMilli());

        room.addMessage(chatMsg);

        Map<String, Object> event = new HashMap<>();
        event.put("type", "CHAT");
        event.put("roomCode", room.code);
        event.put("message", chatMsg);
        broadcastToRoom(room, event);
    }

    private void handleReaction(Participant participant, Map<String, Object> payload) {
        if (participant.roomCode == null) return;
        JamRoom room = rooms.get(participant.roomCode);
        if (room == null) return;

        String emoji = asString(payload.get("emoji"), "").trim();
        if (emoji.isEmpty() || emoji.length() > 12) return;

        Map<String, Object> event = new HashMap<>();
        event.put("type", "REACTION");
        event.put("roomCode", room.code);
        event.put("id", UUID.randomUUID().toString());
        event.put("emoji", emoji);
        event.put("sender", participant.sender);
        broadcastToRoom(room, event);
    }

    @SuppressWarnings("unchecked")
    private void handlePlaySong(Participant participant, Map<String, Object> payload) {
        if (participant.roomCode == null) return;
        JamRoom room = rooms.get(participant.roomCode);
        if (room == null) return;

        Object songObj = payload.get("song");
        if (!(songObj instanceof Map<?, ?> rawSong)) return;

        String id = asString(rawSong.get("id"), "");
        String title = asString(rawSong.get("title"), "");
        if (id.isEmpty() || title.isEmpty()) return;

        Map<String, Object> cleanSong = new HashMap<>();
        cleanSong.put("id", id);
        cleanSong.put("title", title);
        cleanSong.put("artist", asString(rawSong.get("artist"), "Unknown Artist"));
        cleanSong.put("album", asString(rawSong.get("album"), "Single"));
        cleanSong.put("duration", asInt(rawSong.get("duration"), 180));
        cleanSong.put("audioUrl", asString(rawSong.get("audioUrl"), ""));
        cleanSong.put("coverUrl", asString(rawSong.get("coverUrl"), ""));
        cleanSong.put("startedBy", participant.sender);
        cleanSong.put("startedAt", Instant.now().toEpochMilli());

        room.currentSong = cleanSong;
        room.queue.remove(id);

        Map<String, Object> syncEvent = new HashMap<>();
        syncEvent.put("type", "SONG_SYNC");
        syncEvent.put("roomCode", room.code);
        syncEvent.put("song", cleanSong);
        syncEvent.put("queue", room.snapshotQueue());
        broadcastToRoom(room, syncEvent);
    }

    private void handleAddQueue(Participant participant, Map<String, Object> payload) {
        if (participant.roomCode == null) return;
        JamRoom room = rooms.get(participant.roomCode);
        if (room == null) return;

        Object songObj = payload.get("song");
        if (!(songObj instanceof Map<?, ?> rawSong)) return;

        String id = asString(rawSong.get("id"), "");
        String title = asString(rawSong.get("title"), "");
        if (id.isEmpty() || title.isEmpty()) return;

        QueueSong song = room.queue.computeIfAbsent(id, k -> new QueueSong(
                id,
                title,
                asString(rawSong.get("artist"), "Unknown Artist"),
                asString(rawSong.get("album"), "Single"),
                asInt(rawSong.get("duration"), 180),
                asString(rawSong.get("audioUrl"), ""),
                asString(rawSong.get("coverUrl"), "")
        ));
        song.voters.add(participant.userId);

        broadcastQueue(room);
    }

    private void handleVoteQueue(Participant participant, Map<String, Object> payload) {
        if (participant.roomCode == null) return;
        JamRoom room = rooms.get(participant.roomCode);
        if (room == null) return;

        String songId = asString(payload.get("songId"), "");
        QueueSong song = room.queue.get(songId);
        if (song == null) return;

        if (!song.voters.add(participant.userId)) {
            song.voters.remove(participant.userId);
        }
        broadcastQueue(room);
    }

    private void leaveRoom(Participant participant) {
        String code = participant.roomCode;
        participant.roomCode = null;
        if (code == null) return;

        JamRoom room = rooms.get(code);
        if (room == null) return;

        room.sessionIds.remove(participant.session.getId());
        if (room.sessionIds.isEmpty()) {
            rooms.remove(code);
        } else {
            broadcastPresence(room);
        }
    }

    private void broadcastPresence(JamRoom room) {
        Map<String, Object> event = new HashMap<>();
        event.put("type", "PRESENCE");
        event.put("roomCode", room.code);
        event.put("listenerCount", room.sessionIds.size());
        event.put("listeners", buildListenerList(room));
        broadcastToRoom(room, event);
    }

    private void broadcastQueue(JamRoom room) {
        Map<String, Object> event = new HashMap<>();
        event.put("type", "QUEUE_UPDATE");
        event.put("roomCode", room.code);
        event.put("queue", room.snapshotQueue());
        broadcastToRoom(room, event);
    }

    private List<Map<String, Object>> buildListenerList(JamRoom room) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (String sid : room.sessionIds) {
            Participant p = participants.get(sid);
            if (p != null) {
                Map<String, Object> m = new HashMap<>();
                m.put("userId", p.userId);
                m.put("sender", p.sender);
                m.put("avatar", p.avatar);
                list.add(m);
            }
        }
        return list;
    }

    private void broadcastToRoom(JamRoom room, Map<String, Object> payload) {
        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            log.error("Failed to serialize Jam WS event: {}", e.getMessage());
            return;
        }
        TextMessage textMessage = new TextMessage(json);
        for (String sid : room.sessionIds) {
            Participant p = participants.get(sid);
            if (p != null && p.session.isOpen()) {
                sendRaw(p.session, textMessage);
            }
        }
    }

    private void sendToSession(WebSocketSession session, Map<String, Object> payload) {
        if (!session.isOpen()) return;
        try {
            String json = objectMapper.writeValueAsString(payload);
            sendRaw(session, new TextMessage(json));
        } catch (Exception e) {
            log.warn("Failed to send Jam WS message to {}: {}", session.getId(), e.getMessage());
        }
    }

    private void sendRaw(WebSocketSession session, TextMessage message) {
        synchronized (session) {
            if (session.isOpen()) {
                try {
                    session.sendMessage(message);
                } catch (IOException e) {
                    log.debug("Failed writing to Jam WS session {}: {}", session.getId(), e.getMessage());
                }
            }
        }
    }

    private String normalizeRoomCode(String raw) {
        String cleaned = raw.trim().toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9-]", "");
        if (cleaned.isEmpty()) return "SUB-8492";
        return cleaned.length() > 20 ? cleaned.substring(0, 20) : cleaned;
    }

    private String asString(Object obj, String fallback) {
        if (obj == null) return fallback;
        String str = String.valueOf(obj);
        return str.isBlank() ? fallback : str;
    }

    private int asInt(Object obj, int fallback) {
        if (obj instanceof Number n) return n.intValue();
        try {
            return obj != null ? Integer.parseInt(String.valueOf(obj)) : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

}
