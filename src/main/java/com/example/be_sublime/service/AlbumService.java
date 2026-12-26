package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.common.TextSearchUtil;
import com.example.be_sublime.config.redis.CacheInvalidationService;
import com.example.be_sublime.config.redis.RedisService;
import com.example.be_sublime.entity.Album;
import com.example.be_sublime.entity.Genre;
import com.example.be_sublime.entity.GenreAlbum;
import com.example.be_sublime.entity.GenreSong;
import com.example.be_sublime.entity.Own;
import com.example.be_sublime.entity.Song;
import com.example.be_sublime.entity.TagAlbum;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.AlbumRepository;
import com.example.be_sublime.repository.GenreAlbumRepository;
import com.example.be_sublime.repository.GenreRepository;
import com.example.be_sublime.repository.GenreSongRepository;
import com.example.be_sublime.repository.LikedSongRepository;
import com.example.be_sublime.repository.OwnRepository;
import com.example.be_sublime.repository.RecentSongRepository;
import com.example.be_sublime.repository.SongRepository;
import com.example.be_sublime.repository.TagAlbumRepository;
import com.example.be_sublime.repository.UserRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AlbumService {

    private static final Duration ALBUMS_TTL = Duration.ofMinutes(5);

    private final AlbumRepository albumRepository;
    private final UserRepository userRepository;
    private final GenreRepository genreRepository;
    private final GenreAlbumRepository genreAlbumRepository;
    private final GenreSongRepository genreSongRepository;
    private final TagAlbumRepository tagAlbumRepository;
    private final SongRepository songRepository;
    private final OwnRepository ownRepository;
    private final LikedSongRepository likedSongRepository;
    private final RecentSongRepository recentSongRepository;
    private final NotificationService notificationService;
    private final RedisService redisService;
    private final CacheInvalidationService cacheInvalidationService;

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

        // Always reflect actual linked tracks & duration from PostgreSQL (never stale/fake manual numbers)
        int finalDuration = computedDuration;
        int finalTrackCount = albumSongs.size();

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

    private Set<String> getLikedSongIdsForViewer(String viewerId) {
        if (viewerId == null) return Set.of();
        List<String> ids = redisService.getOrLoad(
                "user:liked-ids:" + viewerId,
                ALBUMS_TTL,
                new TypeReference<List<String>>() {},
                () -> likedSongRepository.findByUserIdOrderByCreatedDateDesc(viewerId).stream()
                        .map(ls -> ls.getSong() != null ? ls.getSong().getId() : null)
                        .filter(Objects::nonNull)
                        .toList()
        );
        return new HashSet<>(ids);
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getPublicAlbums() {
        Map<Object, Object> map = new HashMap<>();
        List<Map<String, Object>> list = redisService.getOrLoad(
                "albums:public",
                ALBUMS_TTL,
                new TypeReference<List<Map<String, Object>>>() {},
                () -> albumRepository
                        .findByStatusOrderByCreatedDateDesc(Constant.StatusAlbum.PUBLISHED)
                        .stream()
                        .map(this::toDto)
                        .toList()
        );
        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    private Map<String, Object> buildAlbumDetailBase(Album album, boolean includeUnapproved) {
        Map<String, Object> detail = new HashMap<>(toDto(album));
        List<Song> albumSongs = songRepository.findByAlbumIdOrderByCreatedDateDesc(album.getId())
                .stream()
                .filter(s -> includeUnapproved || Objects.equals(s.getStatus(), Constant.StatusSong.APPROVED))
                .toList();

        int approvedDuration = 0;
        long totalPlays = 0;
        List<Map<String, Object>> songDtos = new ArrayList<>();
        for (Song song : albumSongs) {
            List<Own> owners = ownRepository.findBySongIdOrderByCreatedDateAsc(song.getId()).stream()
                    .filter(o -> o.getUser() != null)
                    .filter(o -> o.getStatus() == null || Objects.equals(o.getStatus(), Constant.StatusOwn.ACCEPTED))
                    .sorted(java.util.Comparator.comparingInt(o ->
                            (o.getArtistRole() == null || Constant.ArtistRole.MAIN.equalsIgnoreCase(o.getArtistRole())) ? 0 : 1))
                    .toList();

            List<Map<String, Object>> artistCredits = owners.stream().map(o -> {
                User u = o.getUser();
                Map<String, Object> cm = new HashMap<>();
                cm.put("id", u.getId());
                cm.put("name", NotificationService.displayName(u));
                cm.put("avatar", u.getAvatar());
                cm.put("artistRole", o.getArtistRole() != null ? o.getArtistRole() : Constant.ArtistRole.MAIN);
                return cm;
            }).toList();

            String artistName = artistCredits.isEmpty()
                    ? String.valueOf(detail.getOrDefault("artist", "Unknown Artist"))
                    : artistCredits.stream()
                    .map(c -> String.valueOf(c.get("name")))
                    .reduce((a, b) -> a + ", " + b)
                    .orElse("Unknown Artist");

            List<GenreSong> genreLinks = genreSongRepository.findBySongId(song.getId());
            Genre genre = genreLinks.isEmpty() ? null : genreLinks.get(0).getGenre();
            long plays = recentSongRepository.countBySongId(song.getId());
            totalPlays += plays;
            int dur = song.getDuration() != null ? song.getDuration() : 0;
            approvedDuration += dur;

            Map<String, Object> sm = new HashMap<>();
            sm.put("id", song.getId());
            sm.put("name", song.getName());
            sm.put("audio", song.getAudio());
            sm.put("avatar", song.getAvatar() != null ? song.getAvatar() : album.getAvatar());
            sm.put("duration", dur);
            sm.put("description", song.getDescription());
            sm.put("lyrics", song.getLyrics());
            sm.put("releaseDate", song.getReleaseDate());
            sm.put("artistId", artistCredits.isEmpty() ? detail.get("artistId") : artistCredits.get(0).get("id"));
            sm.put("artistName", artistName);
            sm.put("artists", artistCredits);
            sm.put("genreName", genre != null ? genre.getName() : null);
            sm.put("albumId", album.getId());
            sm.put("albumName", album.getName());
            sm.put("playCount", plays);
            sm.put("isLiked", false);
            songDtos.add(sm);
        }

        detail.put("totalTracks", songDtos.size());
        detail.put("durationSeconds", approvedDuration);
        detail.put("duration", formatDuration(approvedDuration));
        detail.put("plays", totalPlays);
        detail.put("songs", songDtos);
        return detail;
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    public Map<Object, Object> getAlbumDetail(String albumId, String viewerEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<Album> albumOpt = albumRepository.findById(albumId);
        if (albumOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Album does not exist."));
            return map;
        }
        Album album = albumOpt.get();
        String viewerId = viewerEmail != null
                ? userRepository.findByEmailIgnoreCase(viewerEmail).map(User::getId).orElse(null)
                : null;
        boolean isOwner = viewerId != null && album.getUser() != null && viewerId.equals(album.getUser().getId());

        if (!Objects.equals(album.getStatus(), Constant.StatusAlbum.PUBLISHED) && !isOwner) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Album is not published."));
            return map;
        }

        Map<String, Object> detail = isOwner
                ? buildAlbumDetailBase(album, true)
                : redisService.getOrLoad(
                        "album:detail:" + albumId,
                        ALBUMS_TTL,
                        new TypeReference<Map<String, Object>>() {},
                        () -> buildAlbumDetailBase(album, false)
                );

        if (viewerId != null && detail.get("songs") instanceof List<?> rawSongs) {
            Set<String> likedIds = getLikedSongIdsForViewer(viewerId);
            for (Object item : rawSongs) {
                if (item instanceof Map<?, ?> rawMap) {
                    Map<String, Object> sm = (Map<String, Object>) rawMap;
                    String sid = sm.get("id") != null ? String.valueOf(sm.get("id")) : null;
                    sm.put("isLiked", sid != null && likedIds.contains(sid));
                }
            }
        }

        map.put(Constant.RESPONSE_KEY.DATA, detail);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    private boolean matchesAlbumQuery(Map<String, Object> dto, String q) {
        return TextSearchUtil.matchesAny(
                q,
                String.valueOf(dto.getOrDefault("title", "")),
                String.valueOf(dto.getOrDefault("artist", "")),
                String.valueOf(dto.getOrDefault("genre", "")),
                String.valueOf(dto.getOrDefault("description", "")),
                String.valueOf(dto.getOrDefault("label", ""))
        );
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getMyAlbums(String artistEmail, String q) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(artistEmail);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        List<Map<String, Object>> list = albumRepository.findByUserIdOrderByCreatedDateDesc(userOpt.get().getId())
                .stream()
                .map(this::toDto)
                .filter(dto -> matchesAlbumQuery(dto, q))
                .toList();
        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getAllAlbumsForAdmin(String q) {
        Map<Object, Object> map = new HashMap<>();
        List<Map<String, Object>> list = albumRepository.findAllByOrderByCreatedDateDesc()
                .stream()
                .map(this::toDto)
                .filter(dto -> matchesAlbumQuery(dto, q))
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
        cacheInvalidationService.evictAlbumCaches(saved.getId());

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
        cacheInvalidationService.evictAlbumCaches(saved.getId());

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
        cacheInvalidationService.evictAlbumCaches(saved.getId());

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
        cacheInvalidationService.evictAlbumCaches(albumId);

        map.put(Constant.RESPONSE_KEY.DATA, albumId);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

}
