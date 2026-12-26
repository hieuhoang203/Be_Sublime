package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.entity.Album;
import com.example.be_sublime.entity.Follow;
import com.example.be_sublime.entity.Genre;
import com.example.be_sublime.entity.GenreSong;
import com.example.be_sublime.entity.LikedSong;
import com.example.be_sublime.entity.Own;
import com.example.be_sublime.entity.PlayList;
import com.example.be_sublime.entity.RecentSearch;
import com.example.be_sublime.entity.RecentSong;
import com.example.be_sublime.entity.Song;
import com.example.be_sublime.entity.SongMoment;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.AlbumRepository;
import com.example.be_sublime.repository.FollowRepository;
import com.example.be_sublime.repository.GenreRepository;
import com.example.be_sublime.repository.GenreSongRepository;
import com.example.be_sublime.repository.LikedSongRepository;
import com.example.be_sublime.repository.OwnRepository;
import com.example.be_sublime.repository.PlayListRepository;
import com.example.be_sublime.repository.PlaylistSongRepository;
import com.example.be_sublime.repository.RecentSearchRepository;
import com.example.be_sublime.repository.RecentSongRepository;
import com.example.be_sublime.repository.SongMomentRepository;
import com.example.be_sublime.repository.SongRepository;
import com.example.be_sublime.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class InteractionService {

    private final UserRepository userRepository;
    private final SongRepository songRepository;
    private final LikedSongRepository likedSongRepository;
    private final FollowRepository followRepository;
    private final SongMomentRepository songMomentRepository;
    private final RecentSongRepository recentSongRepository;
    private final RecentSearchRepository recentSearchRepository;
    private final GenreRepository genreRepository;
    private final GenreSongRepository genreSongRepository;
    private final OwnRepository ownRepository;
    private final PlayListRepository playListRepository;
    private final PlaylistSongRepository playlistSongRepository;
    private final AlbumRepository albumRepository;
    private final NotificationService notificationService;

    private List<Own> getAcceptedOwners(String songId) {
        return ownRepository.findBySongIdOrderByCreatedDateAsc(songId).stream()
                .filter(o -> o.getUser() != null)
                .filter(o -> o.getStatus() == null || Objects.equals(o.getStatus(), Constant.StatusOwn.ACCEPTED))
                .sorted(java.util.Comparator.comparingInt(o ->
                        (o.getArtistRole() == null || Constant.ArtistRole.MAIN.equalsIgnoreCase(o.getArtistRole())) ? 0 : 1))
                .toList();
    }

    private Map<String, Object> songToMap(Song song, String currentUserId) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", song.getId());
        m.put("name", song.getName());
        m.put("audio", song.getAudio());
        m.put("avatar", song.getAvatar());
        m.put("duration", song.getDuration() != null ? song.getDuration() : 0);
        m.put("description", song.getDescription());
        m.put("lyrics", song.getLyrics());
        m.put("releaseDate", song.getReleaseDate());
        m.put("status", song.getStatus());

        List<Own> owners = getAcceptedOwners(song.getId());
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

        m.put("artistId", artistCredits.isEmpty() ? null : artistCredits.get(0).get("id"));
        m.put("artistName", artistName);
        m.put("artists", artistCredits);

        var genres = genreSongRepository.findBySongId(song.getId());
        Genre genre = genres.isEmpty() ? null : genres.get(0).getGenre();
        m.put("genreName", genre != null ? genre.getName() : null);
        m.put("albumName", song.getAlbum() != null ? song.getAlbum().getName() : "Single");
        m.put("isLiked", currentUserId != null && likedSongRepository.existsByUserIdAndSongId(currentUserId, song.getId()));
        return m;
    }

    @Transactional
    public Map<Object, Object> toggleLike(String songId, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        Optional<Song> songOpt = songRepository.findById(songId);
        if (userOpt.isEmpty() || songOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.SONG_DOES_NOT_EXIST.getCode(), Message.SONG_DOES_NOT_EXIST.getMessage()));
            return map;
        }

        User user = userOpt.get();
        Optional<LikedSong> existing = likedSongRepository.findByUserIdAndSongId(user.getId(), songId);
        boolean liked;
        if (existing.isPresent()) {
            likedSongRepository.delete(existing.get());
            liked = false;
        } else {
            LikedSong ls = LikedSong.builder()
                    .user(user)
                    .song(songOpt.get())
                    .status((byte) 1)
                    .createdBy(user.getId())
                    .createdDate(new Timestamp(System.currentTimeMillis()))
                    .build();
            likedSongRepository.save(ls);
            liked = true;

            Song song = songOpt.get();
            for (Own own : getAcceptedOwners(songId)) {
                notificationService.notifyUser(
                        own.getUser(),
                        user,
                        "SONG_LIKED",
                        "New Like on Your Track",
                        NotificationService.displayName(user) + " liked your track \"" + song.getName() + "\".",
                        "/artist/analytics",
                        song.getAvatar()
                );
            }
        }

        Map<String, Object> data = new HashMap<>();
        data.put("songId", songId);
        data.put("liked", liked);
        map.put(Constant.RESPONSE_KEY.DATA, data);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getLikedSongs(String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        User user = userOpt.get();
        List<Map<String, Object>> songs = likedSongRepository.findByUserIdOrderByCreatedDateDesc(user.getId())
                .stream()
                .map(LikedSong::getSong)
                .filter(Objects::nonNull)
                .map(s -> songToMap(s, user.getId()))
                .toList();

        map.put(Constant.RESPONSE_KEY.DATA, songs);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> toggleFollow(String artistId, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        Optional<User> artistOpt = userRepository.findById(artistId);
        if (userOpt.isEmpty() || artistOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.AUTHOR_DOES_NOT_EXIST.getCode(), Message.AUTHOR_DOES_NOT_EXIST.getMessage()));
            return map;
        }

        User user = userOpt.get();
        Optional<Follow> existing = followRepository.findByUserIdAndIdolId(user.getId(), artistId);
        boolean following;
        if (existing.isPresent()) {
            followRepository.delete(existing.get());
            following = false;
        } else {
            Follow f = Follow.builder()
                    .user(user)
                    .idol(artistOpt.get())
                    .status((byte) 1)
                    .createdBy(user.getId())
                    .createdDate(new Timestamp(System.currentTimeMillis()))
                    .build();
            followRepository.save(f);
            following = true;

            notificationService.notifyUser(
                    artistOpt.get(),
                    user,
                    "ARTIST_FOLLOWED",
                    "New Follower",
                    NotificationService.displayName(user) + " started following you on Sublime.",
                    "/artist/analytics",
                    user.getAvatar()
            );
        }

        Map<String, Object> data = new HashMap<>();
        data.put("artistId", artistId);
        data.put("following", following);
        data.put("followerCount", followRepository.countByIdolId(artistId));
        map.put(Constant.RESPONSE_KEY.DATA, data);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getSongMoments(String songId) {
        Map<Object, Object> map = new HashMap<>();
        List<Map<String, Object>> moments = songMomentRepository.findBySongIdOrderByTimestampSecondsAsc(songId)
                .stream()
                .map(m -> {
                    Map<String, Object> dto = new HashMap<>();
                    dto.put("id", m.getId());
                    dto.put("timestampSeconds", m.getTimestampSeconds());
                    dto.put("content", m.getContent());
                    dto.put("emoji", m.getEmoji());
                    dto.put("createdDate", m.getCreatedDate());
                    User u = m.getUser();
                    dto.put("userName", u != null
                            ? (u.getStageName() != null && !u.getStageName().isBlank()
                            ? u.getStageName()
                            : (u.getFirstName() + " " + u.getLastName()).trim())
                            : "Listener");
                    return dto;
                })
                .toList();

        map.put(Constant.RESPONSE_KEY.DATA, moments);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> addSongMoment(String songId, Integer timestampSeconds, String content, String emoji, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        Optional<Song> songOpt = songRepository.findById(songId);
        if (userOpt.isEmpty() || songOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.SONG_DOES_NOT_EXIST.getCode(), Message.SONG_DOES_NOT_EXIST.getMessage()));
            return map;
        }
        if (content == null || content.trim().isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR400", "Moment comment cannot be blank."));
            return map;
        }

        User user = userOpt.get();
        Song song = songOpt.get();
        int safeTs = timestampSeconds != null && timestampSeconds >= 0 ? timestampSeconds : 0;
        String safeEmoji = emoji != null && !emoji.isBlank() ? emoji.trim() : "🔥";
        SongMoment saved = songMomentRepository.save(SongMoment.builder()
                .song(song)
                .user(user)
                .timestampSeconds(safeTs)
                .content(content.trim())
                .emoji(safeEmoji)
                .createdDate(new Timestamp(System.currentTimeMillis()))
                .build());

        String actorName = NotificationService.displayName(user);
        String tsLabel = String.format("%d:%02d", safeTs / 60, safeTs % 60);

        // Notify all participating accepted artists
        java.util.Set<String> notifiedIds = new java.util.HashSet<>();
        notifiedIds.add(user.getId());
        for (Own own : getAcceptedOwners(songId)) {
            User artist = own.getUser();
            if (artist != null && notifiedIds.add(artist.getId())) {
                notificationService.notifyUser(
                        artist,
                        user,
                        "SONG_MOMENT",
                        "New Moment on \"" + song.getName() + "\"",
                        actorName + " pinned " + safeEmoji + " \"" + content.trim() + "\" at " + tsLabel + ".",
                        "/artist/songs",
                        song.getAvatar()
                );
            }
        }

        // Notify other users who previously pinned moments on this track (User <-> User)
        for (SongMoment existing : songMomentRepository.findBySongIdOrderByTimestampSecondsAsc(songId)) {
            User other = existing.getUser();
            if (other != null && notifiedIds.add(other.getId())) {
                notificationService.notifyUser(
                        other,
                        user,
                        "SONG_MOMENT_REPLY",
                        "New Moment on \"" + song.getName() + "\"",
                        actorName + " pinned " + safeEmoji + " \"" + content.trim() + "\" at " + tsLabel + ".",
                        "/",
                        song.getAvatar()
                );
            }
        }

        Map<String, Object> dto = new HashMap<>();
        dto.put("id", saved.getId());
        dto.put("timestampSeconds", saved.getTimestampSeconds());
        dto.put("content", saved.getContent());
        dto.put("emoji", saved.getEmoji());
        dto.put("createdDate", saved.getCreatedDate());
        dto.put("userName", user.getStageName() != null && !user.getStageName().isBlank()
                ? user.getStageName()
                : (user.getFirstName() + " " + user.getLastName()).trim());

        map.put(Constant.RESPONSE_KEY.DATA, dto);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> recordPlay(String songId, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<Song> songOpt = songRepository.findById(songId);
        if (songOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.SONG_DOES_NOT_EXIST.getCode(), Message.SONG_DOES_NOT_EXIST.getMessage()));
            return map;
        }

        if (userEmail != null) {
            userRepository.findByEmailIgnoreCase(userEmail).ifPresent(user -> {
                recentSongRepository.save(RecentSong.builder()
                        .user(user)
                        .song(songOpt.get())
                        .status((byte) 1)
                        .createdBy(user.getId())
                        .createdDate(new Timestamp(System.currentTimeMillis()))
                        .build());
            });
        }

        map.put(Constant.RESPONSE_KEY.DATA, Map.of("songId", songId, "recorded", true));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> searchAll(String query, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        String q = query != null ? query.trim().toLowerCase() : "";

        String currentUserId = userEmail != null
                ? userRepository.findByEmailIgnoreCase(userEmail).map(User::getId).orElse(null)
                : null;

        if (!q.isEmpty() && currentUserId != null) {
            userRepository.findById(currentUserId).ifPresent(u -> recentSearchRepository.save(
                    RecentSearch.builder()
                            .user(u)
                            .value(query.trim())
                            .status((byte) 1)
                            .createdBy(u.getId())
                            .createdDate(new Timestamp(System.currentTimeMillis()))
                            .build()
            ));
        }

        List<Map<String, Object>> matchedSongs = songRepository
                .findByStatusOrderByCreatedDateDesc(Constant.StatusSong.APPROVED)
                .stream()
                .map(s -> songToMap(s, currentUserId))
                .filter(s -> q.isEmpty()
                        || String.valueOf(s.get("name")).toLowerCase().contains(q)
                        || String.valueOf(s.get("artistName")).toLowerCase().contains(q)
                        || String.valueOf(s.getOrDefault("genreName", "")).toLowerCase().contains(q))
                .toList();

        List<Map<String, Object>> matchedArtists = userRepository
                .findByRoleIgnoreCaseOrderByCreatedDateDesc(Constant.Role.ARTIST.name())
                .stream()
                .filter(a -> Objects.equals(a.getStatus(), Constant.StatusUser.ACTIVE))
                .filter(a -> {
                    String label = ((a.getStageName() != null ? a.getStageName() : "") + " " + a.getFirstName() + " " + a.getLastName()).toLowerCase();
                    return q.isEmpty() || label.contains(q);
                })
                .map(a -> {
                    Map<String, Object> dto = new HashMap<>();
                    dto.put("id", a.getId());
                    dto.put("name", a.getStageName() != null && !a.getStageName().isBlank() ? a.getStageName() : (a.getFirstName() + " " + a.getLastName()).trim());
                    dto.put("avatar", a.getAvatar());
                    dto.put("followers", followRepository.countByIdolId(a.getId()));
                    return dto;
                })
                .toList();

        Map<String, Object> data = new HashMap<>();
        data.put("songs", matchedSongs);
        data.put("artists", matchedArtists);
        data.put("genres", genreRepository.findAllByOrderByCreatedDateDesc());
        map.put(Constant.RESPONSE_KEY.DATA, data);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> generateMoodPlaylist(String prompt, String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        String p = prompt != null ? prompt.trim().toLowerCase() : "";
        String currentUserId = userEmail != null
                ? userRepository.findByEmailIgnoreCase(userEmail).map(User::getId).orElse(null)
                : null;

        List<Map<String, Object>> allApproved = songRepository
                .findByStatusOrderByCreatedDateDesc(Constant.StatusSong.APPROVED)
                .stream()
                .map(s -> songToMap(s, currentUserId))
                .toList();

        // Simple smart keyword matching across title, description, lyrics, genre
        List<String> keywords = new ArrayList<>();
        for (String token : p.split("\\s+")) {
            if (token.length() >= 2) keywords.add(token);
        }

        List<Map<String, Object>> matched = allApproved.stream()
                .filter(s -> {
                    if (keywords.isEmpty()) return true;
                    String haystack = (s.get("name") + " " + s.getOrDefault("description", "") + " "
                            + s.getOrDefault("lyrics", "") + " " + s.getOrDefault("genreName", "")).toLowerCase();
                    return keywords.stream().anyMatch(haystack::contains);
                })
                .toList();

        // Fallback to all approved songs if no direct keyword match so user always gets a playable vibe mix
        List<Map<String, Object>> finalTracks = matched.isEmpty() ? allApproved : matched;

        Map<String, Object> data = new HashMap<>();
        data.put("prompt", prompt);
        data.put("title", p.isEmpty() ? "Sublime Instant Mix" : "Mood Mix: " + prompt.trim());
        data.put("tracks", finalTracks);
        map.put(Constant.RESPONSE_KEY.DATA, data);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getSoundDna(String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        User user = userOpt.get();
        List<LikedSong> liked = likedSongRepository.findByUserIdOrderByCreatedDateDesc(user.getId());
        List<RecentSong> recent = recentSongRepository.findByUserIdOrderByCreatedDateDesc(user.getId());

        Map<String, Integer> genreCounts = new LinkedHashMap<>();
        Map<Integer, Integer> hourCounts = new HashMap<>();
        long totalListeningSeconds = 0;

        for (RecentSong rs : recent) {
            if (rs.getCreatedDate() != null) {
                int hour = rs.getCreatedDate().toLocalDateTime().getHour();
                hourCounts.merge(hour, 1, Integer::sum);
            }
            if (rs.getSong() == null) continue;
            if (rs.getSong().getDuration() != null) {
                totalListeningSeconds += rs.getSong().getDuration();
            }
            for (GenreSong gs : genreSongRepository.findBySongId(rs.getSong().getId())) {
                if (gs.getGenre() != null) {
                    genreCounts.merge(gs.getGenre().getName(), 1, Integer::sum);
                }
            }
        }
        for (LikedSong ls : liked) {
            if (ls.getSong() == null) continue;
            for (GenreSong gs : genreSongRepository.findBySongId(ls.getSong().getId())) {
                if (gs.getGenre() != null) {
                    genreCounts.merge(gs.getGenre().getName(), 2, Integer::sum);
                }
            }
        }

        String peakHour = null;
        if (!hourCounts.isEmpty()) {
            int bestHour = hourCounts.entrySet().stream()
                    .max(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey)
                    .orElse(0);
            peakHour = String.format("%02d:00", bestHour);
        }

        Map<String, Object> dna = new HashMap<>();
        dna.put("userName", user.getStageName() != null && !user.getStageName().isBlank()
                ? user.getStageName()
                : (user.getFirstName() + " " + user.getLastName()).trim());
        dna.put("likedCount", liked.size());
        dna.put("recentPlaysCount", recent.size());
        dna.put("followingCount", followRepository.findByUserIdOrderByCreatedDateDesc(user.getId()).size());
        dna.put("peakListeningHour", peakHour);
        dna.put("totalListeningMinutes", Math.round(totalListeningSeconds / 60.0));
        dna.put("topGenres", genreCounts);
        map.put(Constant.RESPONSE_KEY.DATA, dna);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getUserLibrary(String userEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(userEmail);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        User user = userOpt.get();

        List<Map<String, Object>> playlists = playListRepository.findByUserIdOrderByCreatedDateDesc(user.getId())
                .stream()
                .map(p -> {
                    Map<String, Object> pm = new HashMap<>();
                    pm.put("id", p.getId());
                    pm.put("name", p.getName());
                    pm.put("description", p.getDescription() != null ? p.getDescription() : "");
                    pm.put("coverImage", p.getAvatar());
                    pm.put("isPublic", Boolean.TRUE.equals(p.getMakePublic()));
                    pm.put("songCount", playlistSongRepository.countByPlayListId(p.getId()));
                    pm.put("createdAt", p.getCreatedDate());
                    return pm;
                })
                .toList();

        List<Map<String, Object>> followedArtists = followRepository.findByUserIdOrderByCreatedDateDesc(user.getId())
                .stream()
                .map(Follow::getIdol)
                .filter(Objects::nonNull)
                .map(a -> {
                    Map<String, Object> am = new HashMap<>();
                    am.put("id", a.getId());
                    am.put("name", a.getStageName() != null && !a.getStageName().isBlank()
                            ? a.getStageName()
                            : (a.getFirstName() + " " + a.getLastName()).trim());
                    am.put("avatar", a.getAvatar());
                    am.put("followers", followRepository.countByIdolId(a.getId()));
                    return am;
                })
                .toList();

        List<Map<String, Object>> albums = albumRepository
                .findByStatusOrderByCreatedDateDesc(Constant.StatusAlbum.PUBLISHED)
                .stream()
                .map(alb -> {
                    User owner = alb.getUser();
                    String artistName = owner != null
                            ? (owner.getStageName() != null && !owner.getStageName().isBlank()
                            ? owner.getStageName()
                            : (owner.getFirstName() + " " + owner.getLastName()).trim())
                            : "Unknown Artist";
                    long realTracks = songRepository.findByAlbumIdOrderByCreatedDateDesc(alb.getId()).stream()
                            .filter(s -> Objects.equals(s.getStatus(), Constant.StatusSong.APPROVED))
                            .count();
                    Map<String, Object> am = new HashMap<>();
                    am.put("id", alb.getId());
                    am.put("name", alb.getName());
                    am.put("artistId", owner != null ? owner.getId() : null);
                    am.put("artist", artistName);
                    am.put("coverImage", alb.getAvatar());
                    am.put("releaseDate", alb.getReleaseDate() != null ? alb.getReleaseDate().toString() : null);
                    am.put("totalTracks", realTracks);
                    return am;
                })
                .toList();

        List<Map<String, Object>> likedSongs = likedSongRepository.findByUserIdOrderByCreatedDateDesc(user.getId())
                .stream()
                .map(LikedSong::getSong)
                .filter(Objects::nonNull)
                .map(s -> songToMap(s, user.getId()))
                .toList();

        Map<String, Object> data = new HashMap<>();
        data.put("playlists", playlists);
        data.put("artists", followedArtists);
        data.put("albums", albums);
        data.put("songs", likedSongs);
        map.put(Constant.RESPONSE_KEY.DATA, data);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

}
