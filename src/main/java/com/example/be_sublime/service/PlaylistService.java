package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.common.TextSearchUtil;
import com.example.be_sublime.config.redis.CacheInvalidationService;
import com.example.be_sublime.entity.Genre;
import com.example.be_sublime.entity.PlayList;
import com.example.be_sublime.entity.PlaylistSong;
import com.example.be_sublime.entity.Song;
import com.example.be_sublime.entity.TagPlayList;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.GenreSongRepository;
import com.example.be_sublime.repository.LikedSongRepository;
import com.example.be_sublime.repository.OwnRepository;
import com.example.be_sublime.repository.PlayListRepository;
import com.example.be_sublime.repository.PlaylistSongRepository;
import com.example.be_sublime.repository.SongRepository;
import com.example.be_sublime.repository.TagPlayListRepository;
import com.example.be_sublime.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PlaylistService {

    private final PlayListRepository playListRepository;
    private final PlaylistSongRepository playlistSongRepository;
    private final TagPlayListRepository tagPlayListRepository;
    private final UserRepository userRepository;
    private final SongRepository songRepository;
    private final OwnRepository ownRepository;
    private final GenreSongRepository genreSongRepository;
    private final LikedSongRepository likedSongRepository;
    private final NotificationService notificationService;
    private final CacheInvalidationService cacheInvalidationService;

    private String formatDurationHuman(int totalSeconds) {
        if (totalSeconds <= 0) return "0m";
        int hours = totalSeconds / 3600;
        int mins = (totalSeconds % 3600) / 60;
        if (hours > 0) return hours + "h " + mins + "m";
        if (mins > 0) return mins + "m";
        return totalSeconds + "s";
    }

    private List<String> extractTags(Object obj) {
        List<String> out = new ArrayList<>();
        if (obj instanceof List<?> list) {
            for (Object item : list) {
                if (item != null && !String.valueOf(item).trim().isEmpty()) {
                    out.add(String.valueOf(item).trim());
                }
            }
        }
        return out;
    }

    private Map<String, Object> songItemDto(PlaylistSong ps, String currentUserId) {
        Song song = ps.getSong();
        var owners = ownRepository.findBySongIdOrderByCreatedDateAsc(song.getId()).stream()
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
                ? "Unknown Artist"
                : artistCredits.stream()
                .map(c -> String.valueOf(c.get("name")))
                .reduce((a, b) -> a + ", " + b)
                .orElse("Unknown Artist");

        var genres = genreSongRepository.findBySongId(song.getId());
        Genre genre = genres.isEmpty() ? null : genres.get(0).getGenre();

        Map<String, Object> m = new HashMap<>();
        m.put("id", song.getId());
        m.put("title", song.getName());
        m.put("name", song.getName());
        m.put("artist", artistName);
        m.put("artistId", artistCredits.isEmpty() ? null : artistCredits.get(0).get("id"));
        m.put("artists", artistCredits);
        m.put("album", song.getAlbum() != null ? song.getAlbum().getName() : "Single");
        m.put("duration", song.getDuration() != null ? song.getDuration() : 0);
        m.put("audioUrl", song.getAudio());
        m.put("coverUrl", song.getAvatar());
        m.put("genre", genre != null ? genre.getName() : null);
        m.put("lyrics", song.getLyrics());
        m.put("releaseDate", song.getReleaseDate());
        m.put("addedAt", ps.getCreatedDate());
        m.put("isLiked", currentUserId != null && likedSongRepository.existsByUserIdAndSongId(currentUserId, song.getId()));
        return m;
    }

    private Map<String, Object> toDto(PlayList playlist, boolean includeSongs, String currentUserId) {
        List<PlaylistSong> links = playlistSongRepository.findByPlayListIdOrderByCreatedDateAsc(playlist.getId());
        int totalSec = links.stream()
                .map(PlaylistSong::getSong)
                .filter(Objects::nonNull)
                .mapToInt(s -> s.getDuration() != null ? s.getDuration() : 0)
                .sum();

        List<String> tags = tagPlayListRepository.findByPlayListId(playlist.getId()).stream()
                .map(TagPlayList::getName)
                .filter(Objects::nonNull)
                .toList();

        User owner = playlist.getUser();
        String ownerName = owner != null
                ? (owner.getStageName() != null && !owner.getStageName().isBlank()
                ? owner.getStageName()
                : (owner.getFirstName() + " " + owner.getLastName()).trim())
                : "Sublime User";

        Map<String, Object> dto = new HashMap<>();
        dto.put("id", playlist.getId());
        dto.put("name", playlist.getName());
        dto.put("description", playlist.getDescription() != null ? playlist.getDescription() : "");
        dto.put("coverImage", playlist.getAvatar());
        dto.put("avatar", playlist.getAvatar());
        dto.put("isPublic", Boolean.TRUE.equals(playlist.getMakePublic()));
        dto.put("isCollaborative", Boolean.TRUE.equals(playlist.getCollab()));
        dto.put("tags", tags);
        dto.put("songCount", links.size());
        dto.put("durationSeconds", totalSec);
        dto.put("duration", formatDurationHuman(totalSec));
        dto.put("ownerId", owner != null ? owner.getId() : null);
        dto.put("owner", ownerName);
        dto.put("isOwner", currentUserId != null && owner != null && currentUserId.equals(owner.getId()));
        dto.put("createdAt", playlist.getCreatedDate());
        dto.put("updatedAt", playlist.getUpdatedDate() != null ? playlist.getUpdatedDate() : playlist.getCreatedDate());

        if (includeSongs) {
            List<Map<String, Object>> songDtos = links.stream()
                    .filter(ps -> ps.getSong() != null)
                    .map(ps -> songItemDto(ps, currentUserId))
                    .toList();
            dto.put("songs", songDtos);
        }
        return dto;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getMyPlaylists(String userEmail, String q) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        User user = userOpt.get();
        List<Map<String, Object>> list = playListRepository.findByUserIdOrderByCreatedDateDesc(user.getId())
                .stream()
                .map(p -> toDto(p, false, user.getId()))
                .filter(dto -> TextSearchUtil.matchesAny(
                        q,
                        String.valueOf(dto.getOrDefault("name", "")),
                        String.valueOf(dto.getOrDefault("description", "")),
                        String.valueOf(dto.getOrDefault("tags", ""))
                ))
                .toList();

        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getPlaylistDetail(String playlistId, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<PlayList> plOpt = playListRepository.findById(playlistId);
        if (plOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Playlist not found."));
            return map;
        }

        PlayList playlist = plOpt.get();
        String currentUserId = userEmail != null
                ? userRepository.findByEmailIgnoreCase(userEmail).map(User::getId).orElse(null)
                : null;
        boolean isOwner = currentUserId != null && playlist.getUser() != null && currentUserId.equals(playlist.getUser().getId());

        if (!Boolean.TRUE.equals(playlist.getMakePublic()) && !isOwner) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "This playlist is private."));
            return map;
        }

        map.put(Constant.RESPONSE_KEY.DATA, toDto(playlist, true, currentUserId));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> createPlaylist(Map<String, Object> body, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        String name = body.get("name") != null ? String.valueOf(body.get("name")).trim() : "";
        if (name.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR400", "Playlist name is required."));
            return map;
        }

        User user = userOpt.get();
        Timestamp now = new Timestamp(System.currentTimeMillis());
        String cover = body.get("coverImage") != null ? String.valueOf(body.get("coverImage")).trim()
                : (body.get("avatar") != null ? String.valueOf(body.get("avatar")).trim() : null);
        if (cover != null && cover.isBlank()) cover = null;

        PlayList playlist = PlayList.builder()
                .name(name)
                .user(user)
                .avatar(cover)
                .description(body.get("description") != null ? String.valueOf(body.get("description")).trim() : "")
                .makePublic(body.containsKey("isPublic") ? Boolean.TRUE.equals(body.get("isPublic")) : true)
                .collab(Boolean.TRUE.equals(body.get("isCollaborative")))
                .status((byte) 1)
                .createdBy(user.getId())
                .createdDate(now)
                .updatedBy(user.getId())
                .updatedDate(now)
                .build();

        PlayList saved = playListRepository.save(playlist);
        for (String tag : extractTags(body.get("tags"))) {
            tagPlayListRepository.save(TagPlayList.builder()
                    .playList(saved)
                    .name(tag)
                    .status((byte) 1)
                    .createdBy(user.getId())
                    .createdDate(now)
                    .build());
        }

        cacheInvalidationService.evictPlaylistCaches(saved.getId(), user.getId());
        map.put(Constant.RESPONSE_KEY.DATA, toDto(saved, false, user.getId()));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> updatePlaylist(String playlistId, Map<String, Object> body, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<PlayList> plOpt = playListRepository.findById(playlistId);
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (plOpt.isEmpty() || userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Playlist not found."));
            return map;
        }

        PlayList playlist = plOpt.get();
        User user = userOpt.get();
        if (playlist.getUser() == null || !playlist.getUser().getId().equals(user.getId())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "You do not have permission to edit this playlist."));
            return map;
        }

        if (body.get("name") instanceof String n && !n.isBlank()) playlist.setName(n.trim());
        if (body.containsKey("description")) playlist.setDescription(body.get("description") != null ? String.valueOf(body.get("description")).trim() : "");
        if (body.containsKey("coverImage")) {
            String cov = body.get("coverImage") != null ? String.valueOf(body.get("coverImage")).trim() : "";
            playlist.setAvatar(cov.isEmpty() ? null : cov);
        }
        if (body.containsKey("isPublic")) playlist.setMakePublic(Boolean.TRUE.equals(body.get("isPublic")));
        if (body.containsKey("isCollaborative")) playlist.setCollab(Boolean.TRUE.equals(body.get("isCollaborative")));

        Timestamp now = new Timestamp(System.currentTimeMillis());
        playlist.setUpdatedBy(user.getId());
        playlist.setUpdatedDate(now);
        PlayList saved = playListRepository.save(playlist);

        if (body.containsKey("tags")) {
            tagPlayListRepository.deleteByPlayListId(saved.getId());
            for (String tag : extractTags(body.get("tags"))) {
                tagPlayListRepository.save(TagPlayList.builder()
                        .playList(saved)
                        .name(tag)
                        .status((byte) 1)
                        .createdBy(user.getId())
                        .createdDate(now)
                        .build());
            }
        }

        cacheInvalidationService.evictPlaylistCaches(saved.getId(), user.getId());
        map.put(Constant.RESPONSE_KEY.DATA, toDto(saved, true, user.getId()));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> deletePlaylist(String playlistId, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<PlayList> plOpt = playListRepository.findById(playlistId);
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (plOpt.isEmpty() || userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Playlist not found."));
            return map;
        }

        PlayList playlist = plOpt.get();
        if (playlist.getUser() == null || !playlist.getUser().getId().equals(userOpt.get().getId())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "You do not have permission to delete this playlist."));
            return map;
        }

        playlistSongRepository.deleteByPlayListId(playlistId);
        tagPlayListRepository.deleteByPlayListId(playlistId);
        playListRepository.deleteById(playlistId);
        cacheInvalidationService.evictPlaylistCaches(playlistId, userOpt.get().getId());

        map.put(Constant.RESPONSE_KEY.DATA, playlistId);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> addSongToPlaylist(String playlistId, String songId, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<PlayList> plOpt = playListRepository.findById(playlistId);
        Optional<Song> songOpt = songRepository.findById(songId);
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (plOpt.isEmpty() || songOpt.isEmpty() || userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Playlist or song not found."));
            return map;
        }

        PlayList playlist = plOpt.get();
        User user = userOpt.get();
        boolean isOwner = playlist.getUser() != null && playlist.getUser().getId().equals(user.getId());
        if (!isOwner && !Boolean.TRUE.equals(playlist.getCollab())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "You do not have permission to add songs to this playlist."));
            return map;
        }

        if (!playlistSongRepository.existsByPlayListIdAndSongId(playlistId, songId)) {
            Timestamp now = new Timestamp(System.currentTimeMillis());
            playlistSongRepository.save(PlaylistSong.builder()
                    .playList(playlist)
                    .song(songOpt.get())
                    .addedBy(user.getId())
                    .createdDate(now)
                    .build());
            playlist.setUpdatedDate(now);
            playListRepository.save(playlist);

            if (!isOwner && playlist.getUser() != null) {
                notificationService.notifyUser(
                        playlist.getUser(),
                        user,
                        "PLAYLIST_COLLAB_ADDED",
                        "Track Added to \"" + playlist.getName() + "\"",
                        NotificationService.displayName(user) + " added \"" + songOpt.get().getName() + "\" to your collaborative playlist.",
                        "/user/playlist/" + playlistId,
                        songOpt.get().getAvatar()
                );
            }
            cacheInvalidationService.evictPlaylistCaches(playlistId, playlist.getUser() != null ? playlist.getUser().getId() : user.getId());
        }

        map.put(Constant.RESPONSE_KEY.DATA, toDto(playlist, true, user.getId()));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> removeSongFromPlaylist(String playlistId, String songId, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<PlayList> plOpt = playListRepository.findById(playlistId);
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (plOpt.isEmpty() || userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Playlist not found."));
            return map;
        }

        PlayList playlist = plOpt.get();
        User user = userOpt.get();
        boolean isOwner = playlist.getUser() != null && playlist.getUser().getId().equals(user.getId());
        if (!isOwner && !Boolean.TRUE.equals(playlist.getCollab())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "You do not have permission to modify this playlist."));
            return map;
        }

        playlistSongRepository.findByPlayListIdAndSongId(playlistId, songId)
                .ifPresent(playlistSongRepository::delete);
        playlist.setUpdatedDate(new Timestamp(System.currentTimeMillis()));
        playListRepository.save(playlist);
        cacheInvalidationService.evictPlaylistCaches(playlistId, playlist.getUser() != null ? playlist.getUser().getId() : user.getId());

        if (!isOwner && playlist.getUser() != null) {
            notificationService.notifyUser(
                    playlist.getUser(),
                    user,
                    "PLAYLIST_COLLAB_REMOVED",
                    "Collaborative Playlist Updated",
                    NotificationService.displayName(user) + " removed a track from \"" + playlist.getName() + "\".",
                    "/user/playlist/" + playlistId,
                    playlist.getAvatar()
            );
        }

        map.put(Constant.RESPONSE_KEY.DATA, toDto(playlist, true, user.getId()));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

}
