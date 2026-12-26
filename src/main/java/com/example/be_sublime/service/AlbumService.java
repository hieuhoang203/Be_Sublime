package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.entity.Album;
import com.example.be_sublime.entity.Genre;
import com.example.be_sublime.entity.GenreAlbum;
import com.example.be_sublime.entity.Song;
import com.example.be_sublime.entity.TagAlbum;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.AlbumRepository;
import com.example.be_sublime.repository.GenreAlbumRepository;
import com.example.be_sublime.repository.GenreRepository;
import com.example.be_sublime.repository.RecentSongRepository;
import com.example.be_sublime.repository.SongRepository;
import com.example.be_sublime.repository.TagAlbumRepository;
import com.example.be_sublime.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AlbumService {

    private final AlbumRepository albumRepository;
    private final UserRepository userRepository;
    private final GenreRepository genreRepository;
    private final GenreAlbumRepository genreAlbumRepository;
    private final TagAlbumRepository tagAlbumRepository;
    private final SongRepository songRepository;
    private final RecentSongRepository recentSongRepository;
    private final NotificationService notificationService;

    private Byte parseStatus(Object statusObj) {
        if (statusObj == null) return Constant.StatusAlbum.DRAFT;
        if (statusObj instanceof Number n) {
            byte val = n.byteValue();
            if (val == 0 || val == 1 || val == 2) return val;
            return Constant.StatusAlbum.DRAFT;
        }
        String s = String.valueOf(statusObj).trim().toLowerCase();
        return switch (s) {
            case "1", "published" -> Constant.StatusAlbum.PUBLISHED;
            case "2", "archived" -> Constant.StatusAlbum.ARCHIVED;
            default -> Constant.StatusAlbum.DRAFT;
        };
    }

    private String statusLabel(Byte status) {
        if (Objects.equals(status, Constant.StatusAlbum.PUBLISHED)) return "published";
        if (Objects.equals(status, Constant.StatusAlbum.ARCHIVED)) return "archived";
        return "draft";
    }

    private Integer parseDurationSeconds(Object durationObj) {
        if (durationObj == null) return 0;
        if (durationObj instanceof Number n) return Math.max(0, n.intValue());
        String raw = String.valueOf(durationObj).trim();
        if (raw.isEmpty()) return 0;
        try {
            if (raw.contains(":")) {
                String[] parts = raw.split(":");
                if (parts.length == 2) {
                    return Math.max(0, Integer.parseInt(parts[0].trim()) * 60 + Integer.parseInt(parts[1].trim()));
                } else if (parts.length == 3) {
                    return Math.max(0, Integer.parseInt(parts[0].trim()) * 3600
                            + Integer.parseInt(parts[1].trim()) * 60
                            + Integer.parseInt(parts[2].trim()));
                }
            }
            return Math.max(0, Integer.parseInt(raw));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private String formatDuration(int totalSeconds) {
        if (totalSeconds <= 0) return "0:00";
        int hours = totalSeconds / 3600;
        int mins = (totalSeconds % 3600) / 60;
        int secs = totalSeconds % 60;
        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, mins, secs);
        }
        return String.format("%d:%02d", mins, secs);
    }

    private Date parseDate(Object dateObj) {
        if (dateObj == null) return new Date(System.currentTimeMillis());
        String raw = String.valueOf(dateObj).trim();
        if (raw.isEmpty()) return new Date(System.currentTimeMillis());
        try {
            return Date.valueOf(raw.length() >= 10 ? raw.substring(0, 10) : raw);
        } catch (IllegalArgumentException e) {
            return new Date(System.currentTimeMillis());
        }
    }

    private List<String> extractStringList(Object obj) {
        List<String> out = new ArrayList<>();
        if (obj instanceof List<?> list) {
            for (Object item : list) {
                if (item != null && !String.valueOf(item).trim().isEmpty()) {
                    out.add(String.valueOf(item).trim());
                }
            }
        } else if (obj instanceof String s && !s.isBlank()) {
            for (String part : s.split(",")) {
                if (!part.trim().isEmpty()) out.add(part.trim());
            }
        }
        return out;
    }

    private Map<String, Object> toDto(Album album) {
        User artist = album.getUser();
        String artistName = artist != null
                ? (artist.getStageName() != null && !artist.getStageName().isBlank()
                ? artist.getStageName()
                : (artist.getFirstName() + " " + artist.getLastName()).trim())
                : "Unknown Artist";

        List<String> genreNames = genreAlbumRepository.findByAlbumId(album.getId()).stream()
                .map(GenreAlbum::getGenre)
                .filter(Objects::nonNull)
                .map(Genre::getName)
                .toList();

        List<String> tags = tagAlbumRepository.findByAlbumId(album.getId()).stream()
                .map(TagAlbum::getName)
                .filter(Objects::nonNull)
                .toList();

        List<Song> albumSongs = songRepository.findByAlbumIdOrderByCreatedDateDesc(album.getId());
        long totalPlays = 0;
        int computedDuration = 0;
        for (Song s : albumSongs) {
            totalPlays += recentSongRepository.countBySongId(s.getId());
            if (s.getDuration() != null) computedDuration += s.getDuration();
        }

        int finalDuration = computedDuration > 0
                ? computedDuration
                : (album.getDuration() != null ? album.getDuration() : 0);
        int finalTrackCount = !albumSongs.isEmpty()
                ? albumSongs.size()
                : (album.getTotalTrack() != null ? album.getTotalTrack() : 0);

        Map<String, Object> dto = new HashMap<>();
        dto.put("id", album.getId());
        dto.put("title", album.getName());
        dto.put("name", album.getName());
        dto.put("artistId", artist != null ? artist.getId() : null);
        dto.put("artist", artistName);
        dto.put("coverImage", album.getAvatar());
        dto.put("avatar", album.getAvatar());
        dto.put("releaseDate", album.getReleaseDate() != null ? album.getReleaseDate().toString() : null);
        dto.put("genres", genreNames.stream().map(String::toLowerCase).toList());
        dto.put("genre", String.join(", ", genreNames));
        dto.put("description", album.getDescription() != null ? album.getDescription() : "");
        dto.put("totalTracks", finalTrackCount);
        dto.put("durationSeconds", finalDuration);
        dto.put("duration", formatDuration(finalDuration));
        dto.put("status", statusLabel(album.getStatus()));
        dto.put("statusCode", album.getStatus() != null ? album.getStatus() : 0);
        dto.put("label", album.getRecordLabel() != null ? album.getRecordLabel() : "");
        dto.put("copyright", album.getCopyRight() != null ? album.getCopyRight() : "");
        dto.put("language", album.getLanguage() != null ? album.getLanguage() : "en");
        dto.put("explicit", Boolean.TRUE.equals(album.getExplicit()));
        dto.put("tags", tags);
        dto.put("plays", totalPlays);
        dto.put("createdDate", album.getCreatedDate());
        dto.put("updatedDate", album.getUpdatedDate());
        return dto;
    }

    private void syncGenresAndTags(Album album, Map<String, Object> body, String actorId, Timestamp now) {
        if (body.containsKey("genres") || body.containsKey("genre")) {
            genreAlbumRepository.deleteByAlbumId(album.getId());
            List<String> requestedGenres = body.containsKey("genres")
                    ? extractStringList(body.get("genres"))
                    : extractStringList(body.get("genre"));
            for (String gKey : requestedGenres) {
                Optional<Genre> genreOpt = genreRepository.findById(gKey);
                if (genreOpt.isEmpty()) {
                    genreOpt = genreRepository.findByNameIgnoreCase(gKey);
                }
                genreOpt.ifPresent(genre -> genreAlbumRepository.save(GenreAlbum.builder()
                        .album(album)
                        .genre(genre)
                        .status((byte) 1)
                        .createdBy(actorId)
                        .createdDate(now)
                        .build()));
            }
        }

        if (body.containsKey("tags")) {
            tagAlbumRepository.deleteByAlbumId(album.getId());
            List<String> tags = extractStringList(body.get("tags"));
            for (String tag : tags) {
                tagAlbumRepository.save(TagAlbum.builder()
                        .album(album)
                        .name(tag)
                        .status((byte) 1)
                        .createdBy(actorId)
                        .createdDate(now)
                        .build());
            }
        }
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getPublicAlbums() {
        Map<Object, Object> map = new HashMap<>();
        List<Map<String, Object>> list = albumRepository
                .findByStatusOrderByCreatedDateDesc(Constant.StatusAlbum.PUBLISHED)
                .stream()
                .map(this::toDto)
                .toList();
        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getMyAlbums(String artistEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(artistEmail);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        List<Map<String, Object>> list = albumRepository.findByUserIdOrderByCreatedDateDesc(userOpt.get().getId())
                .stream()
                .map(this::toDto)
                .toList();
        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getAllAlbumsForAdmin() {
        Map<Object, Object> map = new HashMap<>();
        List<Map<String, Object>> list = albumRepository.findAllByOrderByCreatedDateDesc()
                .stream()
                .map(this::toDto)
                .toList();
        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> createAlbum(Map<String, Object> body, String actorEmail, boolean isAdmin) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> actorOpt = userRepository.findByEmailIgnoreCase(actorEmail);
        if (actorOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }

        String title = body.get("title") != null ? String.valueOf(body.get("title")).trim()
                : (body.get("name") != null ? String.valueOf(body.get("name")).trim() : "");
        if (title.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR400", "Album title is required."));
            return map;
        }

        User owner = actorOpt.get();
        if (isAdmin && body.get("artistId") instanceof String artistId && !artistId.isBlank()) {
            owner = userRepository.findById(artistId).orElse(owner);
        }

        String avatar = body.get("coverImage") != null ? String.valueOf(body.get("coverImage")).trim()
                : (body.get("avatar") != null ? String.valueOf(body.get("avatar")).trim() : null);
        if (avatar != null && avatar.isBlank()) avatar = null;

        int totalTrack = body.get("totalTracks") instanceof Number n ? Math.max(0, n.intValue()) : 0;
        int durationSec = parseDurationSeconds(body.get("duration"));
        Timestamp now = new Timestamp(System.currentTimeMillis());

        Album album = Album.builder()
                .name(title)
                .avatar(avatar)
                .user(owner)
                .totalTrack(totalTrack)
                .duration(durationSec)
                .recordLabel(body.get("label") != null ? String.valueOf(body.get("label")).trim() : "")
                .copyRight(body.get("copyright") != null ? String.valueOf(body.get("copyright")).trim() : "")
                .description(body.get("description") != null ? String.valueOf(body.get("description")).trim() : "")
                .explicit(Boolean.TRUE.equals(body.get("explicit")))
                .releaseDate(parseDate(body.get("releaseDate")))
                .language(body.get("language") != null && !String.valueOf(body.get("language")).isBlank()
                        ? String.valueOf(body.get("language")).trim() : "en")
                .status(parseStatus(body.get("status")))
                .createdBy(actorOpt.get().getId())
                .createdDate(now)
                .updatedBy(actorOpt.get().getId())
                .updatedDate(now)
                .build();

        Album saved = albumRepository.save(album);
        syncGenresAndTags(saved, body, actorOpt.get().getId(), now);

        if (Objects.equals(saved.getStatus(), Constant.StatusAlbum.PUBLISHED) && saved.getUser() != null) {
            String artistName = NotificationService.displayName(saved.getUser());
            notificationService.notifyArtistFollowers(
                    saved.getUser(),
                    "ALBUM_PUBLISHED",
                    "New Album from " + artistName,
                    artistName + " just published the album \"" + saved.getName() + "\".",
                    "/user/library",
                    saved.getAvatar()
            );
        }

        map.put(Constant.RESPONSE_KEY.DATA, toDto(saved));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> updateAlbum(String albumId, Map<String, Object> body, String actorEmail, boolean isAdmin) {
        Map<Object, Object> map = new HashMap<>();
        Optional<Album> albumOpt = albumRepository.findById(albumId);
        if (albumOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Album does not exist."));
            return map;
        }
        Optional<User> actorOpt = userRepository.findByEmailIgnoreCase(actorEmail);
        if (actorOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }

        Album album = albumOpt.get();
        if (!isAdmin && (album.getUser() == null || !album.getUser().getId().equals(actorOpt.get().getId()))) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "You do not have permission to edit this album."));
            return map;
        }

        if (body.get("title") instanceof String t && !t.isBlank()) album.setName(t.trim());
        else if (body.get("name") instanceof String n && !n.isBlank()) album.setName(n.trim());

        if (body.containsKey("coverImage")) {
            String cov = body.get("coverImage") != null ? String.valueOf(body.get("coverImage")).trim() : "";
            album.setAvatar(cov.isEmpty() ? null : cov);
        } else if (body.containsKey("avatar")) {
            String cov = body.get("avatar") != null ? String.valueOf(body.get("avatar")).trim() : "";
            album.setAvatar(cov.isEmpty() ? null : cov);
        }

        if (body.get("totalTracks") instanceof Number n) album.setTotalTrack(Math.max(0, n.intValue()));
        if (body.containsKey("duration")) album.setDuration(parseDurationSeconds(body.get("duration")));
        if (body.containsKey("label")) album.setRecordLabel(body.get("label") != null ? String.valueOf(body.get("label")).trim() : "");
        if (body.containsKey("copyright")) album.setCopyRight(body.get("copyright") != null ? String.valueOf(body.get("copyright")).trim() : "");
        if (body.containsKey("description")) album.setDescription(body.get("description") != null ? String.valueOf(body.get("description")).trim() : "");
        if (body.containsKey("explicit")) album.setExplicit(Boolean.TRUE.equals(body.get("explicit")));
        if (body.containsKey("releaseDate")) album.setReleaseDate(parseDate(body.get("releaseDate")));
        if (body.get("language") instanceof String lang && !lang.isBlank()) album.setLanguage(lang.trim());
        Byte previousStatus = album.getStatus();
        if (body.containsKey("status")) album.setStatus(parseStatus(body.get("status")));

        Timestamp now = new Timestamp(System.currentTimeMillis());
        album.setUpdatedBy(actorOpt.get().getId());
        album.setUpdatedDate(now);
        Album saved = albumRepository.save(album);
        syncGenresAndTags(saved, body, actorOpt.get().getId(), now);

        if (!Objects.equals(previousStatus, Constant.StatusAlbum.PUBLISHED)
                && Objects.equals(saved.getStatus(), Constant.StatusAlbum.PUBLISHED)
                && saved.getUser() != null) {
            String artistName = NotificationService.displayName(saved.getUser());
            notificationService.notifyArtistFollowers(
                    saved.getUser(),
                    "ALBUM_PUBLISHED",
                    "New Album from " + artistName,
                    artistName + " just published the album \"" + saved.getName() + "\".",
                    "/user/library",
                    saved.getAvatar()
            );
        }

        map.put(Constant.RESPONSE_KEY.DATA, toDto(saved));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> updateAlbumStatus(String albumId, String statusStr, String adminEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<Album> albumOpt = albumRepository.findById(albumId);
        if (albumOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Album does not exist."));
            return map;
        }
        Album album = albumOpt.get();
        album.setStatus(parseStatus(statusStr));
        album.setUpdatedBy(adminEmail);
        album.setUpdatedDate(new Timestamp(System.currentTimeMillis()));
        Album saved = albumRepository.save(album);

        if (saved.getUser() != null) {
            User adminActor = userRepository.findByEmailIgnoreCase(adminEmail).orElse(null);
            String label = statusLabel(saved.getStatus());
            notificationService.notifyUser(
                    saved.getUser(),
                    adminActor,
                    "ALBUM_STATUS_UPDATED",
                    "Album Status Updated",
                    "An administrator updated your album \"" + saved.getName() + "\" to " + label + ".",
                    "/artist/albums",
                    saved.getAvatar()
            );
        }

        map.put(Constant.RESPONSE_KEY.DATA, toDto(saved));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> deleteAlbum(String albumId, String actorEmail, boolean isAdmin) {
        Map<Object, Object> map = new HashMap<>();
        Optional<Album> albumOpt = albumRepository.findById(albumId);
        if (albumOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Album does not exist."));
            return map;
        }
        if (!isAdmin) {
            Optional<User> actorOpt = userRepository.findByEmailIgnoreCase(actorEmail);
            boolean owns = actorOpt.isPresent()
                    && albumOpt.get().getUser() != null
                    && albumOpt.get().getUser().getId().equals(actorOpt.get().getId());
            if (!owns) {
                map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "You do not have permission to delete this album."));
                return map;
            }
        }

        // Unlink songs belonging to this album before deleting
        List<Song> linkedSongs = songRepository.findByAlbumIdOrderByCreatedDateDesc(albumId);
        for (Song s : linkedSongs) {
            s.setAlbum(null);
        }
        if (!linkedSongs.isEmpty()) {
            songRepository.saveAll(linkedSongs);
        }

        genreAlbumRepository.deleteByAlbumId(albumId);
        tagAlbumRepository.deleteByAlbumId(albumId);
        albumRepository.deleteById(albumId);

        map.put(Constant.RESPONSE_KEY.DATA, albumId);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

}
