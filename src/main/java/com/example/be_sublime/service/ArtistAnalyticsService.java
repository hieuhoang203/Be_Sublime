package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.config.redis.RedisService;
import com.example.be_sublime.entity.GenreSong;
import com.example.be_sublime.entity.Own;
import com.example.be_sublime.entity.RecentSong;
import com.example.be_sublime.entity.Song;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.AlbumRepository;
import com.example.be_sublime.repository.FollowRepository;
import com.example.be_sublime.repository.GenreSongRepository;
import com.example.be_sublime.repository.LikedSongRepository;
import com.example.be_sublime.repository.OwnRepository;
import com.example.be_sublime.repository.RecentSongRepository;
import com.example.be_sublime.repository.UserRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ArtistAnalyticsService {

    private static final Duration ANALYTICS_TTL = Duration.ofMinutes(5);

    private final UserRepository userRepository;
    private final OwnRepository ownRepository;
    private final AlbumRepository albumRepository;
    private final FollowRepository followRepository;
    private final LikedSongRepository likedSongRepository;
    private final RecentSongRepository recentSongRepository;
    private final GenreSongRepository genreSongRepository;
    private final RedisService redisService;

    @Transactional(readOnly = true)
    public Map<Object, Object> getArtistAnalytics(String artistEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> artistOpt = userRepository.findByEmailIgnoreCase(artistEmail);
        if (artistOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }

        User artist = artistOpt.get();
        Map<String, Object> data = redisService.getOrLoad(
                "artist:analytics:" + artist.getId(),
                ANALYTICS_TTL,
                new TypeReference<Map<String, Object>>() {},
                () -> computeArtistAnalytics(artist)
        );

        map.put(Constant.RESPONSE_KEY.DATA, data);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    private Map<String, Object> computeArtistAnalytics(User artist) {
        List<Song> songs = ownRepository.findByUserId(artist.getId()).stream()
                .filter(o -> o.getStatus() == null || Objects.equals(o.getStatus(), Constant.StatusOwn.ACCEPTED))
                .map(Own::getSong)
                .filter(Objects::nonNull)
                .toList();

        List<String> songIds = songs.stream().map(Song::getId).toList();
        List<RecentSong> allPlays = songIds.isEmpty()
                ? List.of()
                : recentSongRepository.findBySongIdIn(songIds);

        long totalPlays = allPlays.size();
        long totalLikes = songIds.isEmpty() ? 0 : likedSongRepository.countBySongIdIn(songIds);
        long followerCount = followRepository.countByIdolId(artist.getId());
        int totalAlbums = albumRepository.findByUserIdOrderByCreatedDateDesc(artist.getId()).size();

        long publishedSongs = songs.stream().filter(s -> Objects.equals(s.getStatus(), Constant.StatusSong.APPROVED)).count();
        long pendingSongs = songs.stream().filter(s -> Objects.equals(s.getStatus(), Constant.StatusSong.PENDING)).count();

        // Monthly plays for the last 6 months (real data from tbl_recent_song)
        YearMonth nowYm = YearMonth.now();
        Map<YearMonth, Long> monthBuckets = new LinkedHashMap<>();
        for (int i = 5; i >= 0; i--) {
            monthBuckets.put(nowYm.minusMonths(i), 0L);
        }

        // Listening hour buckets (real data from tbl_recent_song)
        long morning = 0;   // 06:00 - 11:59
        long afternoon = 0; // 12:00 - 17:59
        long evening = 0;   // 18:00 - 21:59
        long lateNight = 0; // 22:00 - 05:59

        Map<String, Long> playsBySong = new HashMap<>();

        for (RecentSong rs : allPlays) {
            if (rs.getSong() != null) {
                playsBySong.merge(rs.getSong().getId(), 1L, Long::sum);
            }
            if (rs.getCreatedDate() != null) {
                LocalDateTime dt = rs.getCreatedDate().toLocalDateTime();
                YearMonth ym = YearMonth.from(dt);
                if (monthBuckets.containsKey(ym)) {
                    monthBuckets.put(ym, monthBuckets.get(ym) + 1);
                }
                int h = dt.getHour();
                if (h >= 6 && h < 12) morning++;
                else if (h >= 12 && h < 18) afternoon++;
                else if (h >= 18 && h < 22) evening++;
                else lateNight++;
            }
        }

        List<Map<String, Object>> monthlyData = new ArrayList<>();
        for (var entry : monthBuckets.entrySet()) {
            Map<String, Object> m = new HashMap<>();
            m.put("month", entry.getKey().getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH));
            m.put("yearMonth", entry.getKey().toString());
            m.put("plays", entry.getValue());
            monthlyData.add(m);
        }

        // Top songs sorted by real play count, then like count
        List<Map<String, Object>> topSongs = songs.stream()
                .map(s -> {
                    long plays = playsBySong.getOrDefault(s.getId(), 0L);
                    long likes = likedSongRepository.countBySongId(s.getId());
                    Map<String, Object> sm = new HashMap<>();
                    sm.put("id", s.getId());
                    sm.put("title", s.getName());
                    sm.put("avatar", s.getAvatar());
                    sm.put("audioUrl", s.getAudio());
                    sm.put("duration", s.getDuration() != null ? s.getDuration() : 0);
                    sm.put("status", s.getStatus() != null ? s.getStatus() : 0);
                    sm.put("plays", plays);
                    sm.put("likes", likes);
                    return sm;
                })
                .sorted(Comparator.comparingLong((Map<String, Object> m) -> (Long) m.get("plays")).reversed()
                        .thenComparingLong(m -> -((Long) m.get("likes"))))
                .limit(10)
                .toList();

        // Genre breakdown across artist's catalog
        Map<String, Integer> genreCounts = new LinkedHashMap<>();
        for (Song s : songs) {
            for (GenreSong gs : genreSongRepository.findBySongId(s.getId())) {
                if (gs.getGenre() != null) {
                    genreCounts.merge(gs.getGenre().getName(), 1, Integer::sum);
                }
            }
        }

        List<Map<String, Object>> listeningHours = List.of(
                Map.of("label", "Morning (06:00 - 12:00)", "plays", morning, "percentage", totalPlays > 0 ? Math.round((morning * 100.0) / totalPlays) : 0),
                Map.of("label", "Afternoon (12:00 - 18:00)", "plays", afternoon, "percentage", totalPlays > 0 ? Math.round((afternoon * 100.0) / totalPlays) : 0),
                Map.of("label", "Evening (18:00 - 22:00)", "plays", evening, "percentage", totalPlays > 0 ? Math.round((evening * 100.0) / totalPlays) : 0),
                Map.of("label", "Late Night (22:00 - 06:00)", "plays", lateNight, "percentage", totalPlays > 0 ? Math.round((lateNight * 100.0) / totalPlays) : 0)
        );

        Map<String, Object> data = new HashMap<>();
        data.put("totalPlays", totalPlays);
        data.put("followers", followerCount);
        data.put("totalLikes", totalLikes);
        data.put("totalSongs", songs.size());
        data.put("publishedSongs", publishedSongs);
        data.put("pendingSongs", pendingSongs);
        data.put("totalAlbums", totalAlbums);
        data.put("monthlyData", monthlyData);
        data.put("topSongs", topSongs);
        data.put("listeningHours", listeningHours);
        data.put("genreBreakdown", genreCounts);
        return data;
    }

}
