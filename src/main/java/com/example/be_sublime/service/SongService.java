package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.common.TextSearchUtil;
import com.example.be_sublime.config.email.ResendMailService;
import com.example.be_sublime.config.redis.CacheInvalidationService;
import com.example.be_sublime.config.redis.RedisService;
import com.example.be_sublime.entity.Album;
import com.example.be_sublime.entity.Follow;
import com.example.be_sublime.entity.Genre;
import com.example.be_sublime.entity.GenreSong;
import com.example.be_sublime.entity.Own;
import com.example.be_sublime.entity.Song;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.AlbumRepository;
import com.example.be_sublime.repository.FollowRepository;
import com.example.be_sublime.repository.GenreRepository;
import com.example.be_sublime.repository.GenreSongRepository;
import com.example.be_sublime.repository.LikedSongRepository;
import com.example.be_sublime.repository.OwnRepository;
import com.example.be_sublime.repository.PlaylistSongRepository;
import com.example.be_sublime.repository.RecentSongRepository;
import com.example.be_sublime.repository.SongMomentRepository;
import com.example.be_sublime.repository.SongRepository;
import com.example.be_sublime.repository.UserRepository;
import com.example.be_sublime.request.SongRequest;
import com.example.be_sublime.response.SongResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SongService {

    private static final Duration PUBLIC_TTL = Duration.ofMinutes(5);

    private final SongRepository songRepository;
    private final UserRepository userRepository;
    private final OwnRepository ownRepository;
    private final GenreRepository genreRepository;
    private final GenreSongRepository genreSongRepository;
    private final AlbumRepository albumRepository;
    private final FollowRepository followRepository;
    private final LikedSongRepository likedSongRepository;
    private final RecentSongRepository recentSongRepository;
    private final SongMomentRepository songMomentRepository;
    private final PlaylistSongRepository playlistSongRepository;
    private final ResendMailService resendMailService;
    private final NotificationService notificationService;
    private final RedisService redisService;
    private final CacheInvalidationService cacheInvalidationService;

    private boolean isMainOwner(Own own) {
        return own.getArtistRole() == null || Constant.ArtistRole.MAIN.equalsIgnoreCase(own.getArtistRole());
    }

    private boolean isAcceptedOwner(Own own) {
        return own.getStatus() == null || Objects.equals(own.getStatus(), Constant.StatusOwn.ACCEPTED);
    }

    private List<Own> getSortedOwners(String songId) {
        return ownRepository.findBySongIdOrderByCreatedDateAsc(songId).stream()
                .filter(o -> o.getUser() != null)
                .sorted(Comparator.comparingInt(o -> isMainOwner(o) ? 0 : 1))
                .toList();
    }

    private SongResponse.ArtistCredit toCredit(Own own) {
        User u = own.getUser();
        return SongResponse.ArtistCredit.builder()
                .id(u.getId())
                .name(NotificationService.displayName(u))
                .avatar(u.getAvatar())
                .artistRole(isMainOwner(own) ? Constant.ArtistRole.MAIN : Constant.ArtistRole.FEAT)
                .inviteStatus(own.getStatus() != null ? own.getStatus() : Constant.StatusOwn.ACCEPTED)
                .build();
    }

    private SongResponse toResponse(Song song, String viewerUserId) {
        List<Own> allOwners = getSortedOwners(song.getId());

        List<SongResponse.ArtistCredit> acceptedCredits = allOwners.stream()
                .filter(this::isAcceptedOwner)
                .map(this::toCredit)
                .toList();

        List<SongResponse.ArtistCredit> pendingCredits = allOwners.stream()
                .filter(o -> Objects.equals(o.getStatus(), Constant.StatusOwn.PENDING))
                .map(this::toCredit)
                .toList();

        String primaryArtistId = acceptedCredits.isEmpty() ? null : acceptedCredits.get(0).getId();
        // Authentic Spotify format: comma-separated participating artists (Main first, then Co-Artists)
        String spotifyArtistName = acceptedCredits.isEmpty()
                ? "Unknown Artist"
                : acceptedCredits.stream()
                .map(SongResponse.ArtistCredit::getName)
                .reduce((a, b) -> a + ", " + b)
                .orElse("Unknown Artist");

        Boolean isMain = viewerUserId == null ? null : allOwners.stream()
                .anyMatch(o -> o.getUser().getId().equals(viewerUserId) && isMainOwner(o));

        List<GenreSong> genreLinks = genreSongRepository.findBySongId(song.getId());
        Genre genre = genreLinks.isEmpty() ? null : genreLinks.get(0).getGenre();

        Album album = song.getAlbum();

        return SongResponse.builder()
                .id(song.getId())
                .name(song.getName())
                .audio(song.getAudio())
                .avatar(song.getAvatar())
                .duration(song.getDuration())
                .description(song.getDescription())
                .lyrics(song.getLyrics())
                .releaseDate(song.getReleaseDate())
                .status(song.getStatus())
                .artistId(primaryArtistId)
                .artistName(spotifyArtistName)
                .artists(acceptedCredits)
                .pendingCollaborators(pendingCredits)
                .isMainArtist(isMain)
                .genreId(genre != null ? genre.getId() : null)
                .genreName(genre != null ? genre.getName() : null)
                .albumId(album != null ? album.getId() : null)
                .albumName(album != null ? album.getName() : null)
                .createdDate(song.getCreatedDate())
                .build();
    }

    private void inviteCollaborators(Song song, User mainArtist, List<String> collaboratorIds, Timestamp now) {
        if (collaboratorIds == null || collaboratorIds.isEmpty()) return;

        Set<String> uniqueIds = new LinkedHashSet<>();
        for (String cid : collaboratorIds) {
            if (cid != null && !cid.isBlank() && !cid.equals(mainArtist.getId())) {
                uniqueIds.add(cid.trim());
            }
        }

        String mainName = NotificationService.displayName(mainArtist);
        for (String cid : uniqueIds) {
            if (ownRepository.findBySongIdAndUserId(song.getId(), cid).isPresent()) {
                continue;
            }
            userRepository.findById(cid).ifPresent(collabUser -> {
                boolean isActiveArtist = Constant.Role.ARTIST.name().equalsIgnoreCase(collabUser.getRole())
                        && Objects.equals(collabUser.getStatus(), Constant.StatusUser.ACTIVE);
                if (!isActiveArtist) return;

                ownRepository.save(Own.builder()
                        .song(song)
                        .user(collabUser)
                        .artistRole(Constant.ArtistRole.FEAT)
                        .status(Constant.StatusOwn.PENDING)
                        .createdBy(mainArtist.getId())
                        .createdDate(now)
                        .build());

                notificationService.notifyUser(
                        collabUser,
                        mainArtist,
                        "COLLAB_INVITED",
                        "Collaboration Invitation",
                        mainName + " invited you to collaborate on \"" + song.getName() + "\". Open My Songs to accept or decline.",
                        "/artist/songs",
                        song.getAvatar()
                );
            });
        }
    }

    private Set<String> getLikedSongIdsForViewer(String viewerId) {
        if (viewerId == null) return Set.of();
        List<String> ids = redisService.getOrLoad(
                "user:liked-ids:" + viewerId,
                PUBLIC_TTL,
                new TypeReference<List<String>>() {},
                () -> likedSongRepository.findByUserIdOrderByCreatedDateDesc(viewerId).stream()
                        .map(ls -> ls.getSong() != null ? ls.getSong().getId() : null)
                        .filter(Objects::nonNull)
                        .toList()
        );
        return new HashSet<>(ids);
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getActiveArtists(String query) {
        Map<Object, Object> map = new HashMap<>();
        String q = query != null ? query.trim() : "";

        List<Map<String, Object>> allActive = redisService.getOrLoad(
                "artists:active",
                PUBLIC_TTL,
                new TypeReference<List<Map<String, Object>>>() {},
                () -> userRepository
                        .findByRoleIgnoreCaseOrderByCreatedDateDesc(Constant.Role.ARTIST.name())
                        .stream()
                        .filter(u -> Objects.equals(u.getStatus(), Constant.StatusUser.ACTIVE))
                        .map(u -> {
                            Map<String, Object> dto = new HashMap<>();
                            dto.put("id", u.getId());
                            dto.put("name", NotificationService.displayName(u));
                            dto.put("stageName", u.getStageName());
                            dto.put("firstName", u.getFirstName());
                            dto.put("lastName", u.getLastName());
                            dto.put("avatar", u.getAvatar());
                            dto.put("followers", followRepository.countByIdolId(u.getId()));
                            return dto;
                        })
                        .toList()
        );

        List<Map<String, Object>> artists = allActive.stream()
                .filter(u -> TextSearchUtil.matchesAny(
                        q,
                        String.valueOf(u.getOrDefault("name", "")),
                        String.valueOf(u.getOrDefault("stageName", "")),
                        String.valueOf(u.getOrDefault("firstName", "")),
                        String.valueOf(u.getOrDefault("lastName", ""))
                ))
                .toList();

        map.put(Constant.RESPONSE_KEY.DATA, artists);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    private Map<String, Object> buildArtistDetailBase(User artist) {
        List<Song> approvedSongs = ownRepository.findByUserId(artist.getId()).stream()
                .filter(this::isAcceptedOwner)
                .map(Own::getSong)
                .filter(Objects::nonNull)
                .filter(s -> Objects.equals(s.getStatus(), Constant.StatusSong.APPROVED))
                .sorted(Comparator.comparing(Song::getCreatedDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        long totalPlays = 0;
        Map<String, Map<String, Object>> collabMap = new java.util.LinkedHashMap<>();
        List<Map<String, Object>> songDtos = new ArrayList<>();

        for (Song song : approvedSongs) {
            SongResponse resp = toResponse(song, null);
            long playCount = recentSongRepository.countBySongId(song.getId());
            totalPlays += playCount;

            if (resp.getArtists() != null) {
                for (SongResponse.ArtistCredit c : resp.getArtists()) {
                    if (!artist.getId().equals(c.getId()) && !collabMap.containsKey(c.getId())) {
                        Map<String, Object> cm = new HashMap<>();
                        cm.put("id", c.getId());
                        cm.put("name", c.getName());
                        cm.put("avatar", c.getAvatar());
                        cm.put("followers", followRepository.countByIdolId(c.getId()));
                        collabMap.put(c.getId(), cm);
                    }
                }
            }

            Map<String, Object> sm = new HashMap<>();
            sm.put("id", resp.getId());
            sm.put("name", resp.getName());
            sm.put("audio", resp.getAudio());
            sm.put("avatar", resp.getAvatar());
            sm.put("duration", resp.getDuration() != null ? resp.getDuration() : 0);
            sm.put("description", resp.getDescription());
            sm.put("lyrics", resp.getLyrics());
            sm.put("releaseDate", resp.getReleaseDate());
            sm.put("artistId", resp.getArtistId());
            sm.put("artistName", resp.getArtistName());
            sm.put("artists", resp.getArtists());
            sm.put("genreName", resp.getGenreName());
            sm.put("albumId", resp.getAlbumId());
            sm.put("albumName", resp.getAlbumName());
            sm.put("playCount", playCount);
            sm.put("isLiked", false);
            songDtos.add(sm);
        }

        List<Map<String, Object>> albumDtos = albumRepository.findByUserIdOrderByCreatedDateDesc(artist.getId()).stream()
                .filter(a -> Objects.equals(a.getStatus(), Constant.StatusAlbum.PUBLISHED))
                .map(alb -> {
                    List<Song> albSongs = songRepository.findByAlbumIdOrderByCreatedDateDesc(alb.getId()).stream()
                            .filter(s -> Objects.equals(s.getStatus(), Constant.StatusSong.APPROVED))
                            .toList();
                    int totalDur = albSongs.stream().mapToInt(s -> s.getDuration() != null ? s.getDuration() : 0).sum();
                    Map<String, Object> am = new HashMap<>();
                    am.put("id", alb.getId());
                    am.put("title", alb.getName());
                    am.put("coverImage", alb.getAvatar());
                    am.put("releaseDate", alb.getReleaseDate() != null ? alb.getReleaseDate().toString() : null);
                    am.put("totalTracks", albSongs.size());
                    am.put("durationSeconds", totalDur);
                    am.put("description", alb.getDescription());
                    return am;
                })
                .toList();

        long followerCount = followRepository.countByIdolId(artist.getId());

        Map<String, Object> profile = new HashMap<>();
        profile.put("id", artist.getId());
        profile.put("name", NotificationService.displayName(artist));
        profile.put("stageName", artist.getStageName());
        profile.put("firstName", artist.getFirstName());
        profile.put("lastName", artist.getLastName());
        profile.put("avatar", artist.getAvatar());
        profile.put("bio", artist.getBio());
        profile.put("location", artist.getLocation());
        profile.put("followerCount", followerCount);
        profile.put("isFollowing", false);
        profile.put("totalPlays", totalPlays);
        profile.put("totalSongs", approvedSongs.size());
        profile.put("totalAlbums", albumDtos.size());
        profile.put("songs", songDtos);
        profile.put("albums", albumDtos);
        profile.put("collaborators", new ArrayList<>(collabMap.values()));
        return profile;
    }

    @SuppressWarnings("unchecked")
    @Transactional(readOnly = true)
    public Map<Object, Object> getArtistDetail(String artistId, String viewerEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> artistOpt = userRepository.findById(artistId);
        if (artistOpt.isEmpty() || !Constant.Role.ARTIST.name().equalsIgnoreCase(artistOpt.get().getRole())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.AUTHOR_DOES_NOT_EXIST.getCode(), "Artist not found."));
            return map;
        }

        User artist = artistOpt.get();
        String viewerId = viewerEmail != null
                ? userRepository.findByEmailIgnoreCase(viewerEmail).map(User::getId).orElse(null)
                : null;

        Map<String, Object> profile = redisService.getOrLoad(
                "artist:detail:" + artistId,
                PUBLIC_TTL,
                new TypeReference<Map<String, Object>>() {},
                () -> buildArtistDetailBase(artist)
        );

        if (viewerId != null) {
            profile.put("isFollowing", followRepository.findByUserIdAndIdolId(viewerId, artist.getId()).isPresent());
            if (profile.get("songs") instanceof List<?> rawSongs) {
                Set<String> likedIds = getLikedSongIdsForViewer(viewerId);
                for (Object item : rawSongs) {
                    if (item instanceof Map<?, ?> rawMap) {
                        Map<String, Object> sm = (Map<String, Object>) rawMap;
                        String sid = sm.get("id") != null ? String.valueOf(sm.get("id")) : null;
                        sm.put("isLiked", sid != null && likedIds.contains(sid));
                    }
                }
            }
        }

        map.put(Constant.RESPONSE_KEY.DATA, profile);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> createSong(SongRequest request, String actorEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> actorOpt = userRepository.findByEmailIgnoreCase(actorEmail);
        if (actorOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.AUTHOR_DOES_NOT_EXIST.getCode(), Message.AUTHOR_DOES_NOT_EXIST.getMessage()));
            return map;
        }

        User actor = actorOpt.get();
        Album album = null;
        if (request.getAlbumId() != null && !request.getAlbumId().isBlank()) {
            album = albumRepository.findById(request.getAlbumId()).orElse(null);
        }

        Timestamp now = new Timestamp(System.currentTimeMillis());
        Byte initialStatus = Constant.Role.ADMIN.name().equalsIgnoreCase(actor.getRole())
                ? Constant.StatusSong.APPROVED
                : Constant.StatusSong.PENDING;

        Song song = Song.builder()
                .name(request.getName().trim())
                .audio(request.getAudio().trim())
                .avatar(request.getAvatar() != null ? request.getAvatar().trim() : null)
                .duration(request.getDuration() != null ? request.getDuration() : 0)
                .album(album)
                .description(request.getDescription() != null ? request.getDescription().trim() : "")
                .lyrics(request.getLyrics())
                .releaseDate(request.getReleaseDate() != null ? request.getReleaseDate() : new Date(System.currentTimeMillis()))
                .status(initialStatus)
                .createdBy(actor.getId())
                .createdDate(now)
                .updatedBy(actor.getId())
                .updatedDate(now)
                .build();

        Song saved = songRepository.save(song);

        Own mainOwn = Own.builder()
                .song(saved)
                .user(actor)
                .artistRole(Constant.ArtistRole.MAIN)
                .status(Constant.StatusOwn.ACCEPTED)
                .createdBy(actor.getId())
                .createdDate(now)
                .build();
        ownRepository.save(mainOwn);

        inviteCollaborators(saved, actor, request.getCollaboratorIds(), now);

        if (request.getGenreId() != null && !request.getGenreId().isBlank()) {
            genreRepository.findById(request.getGenreId()).ifPresent(genre -> {
                GenreSong gs = GenreSong.builder()
                        .genre(genre)
                        .song(saved)
                        .status((byte) 1)
                        .createdBy(actor.getId())
                        .createdDate(now)
                        .build();
                genreSongRepository.save(gs);
            });
        }

        if (Objects.equals(initialStatus, Constant.StatusSong.PENDING)) {
            String artistLabel = NotificationService.displayName(actor);
            notificationService.notifyAdmins(
                    actor,
                    "SONG_SUBMITTED",
                    "New Track Pending Review",
                    artistLabel + " uploaded \"" + saved.getName() + "\" and is awaiting moderation.",
                    "/admin/songs",
                    saved.getAvatar()
            );
        }

        cacheInvalidationService.evictSongCaches();
        map.put(Constant.RESPONSE_KEY.DATA, toResponse(saved, actor.getId()));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> updateSongByArtist(String songId, SongRequest request, String actorEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<Song> songOpt = songRepository.findById(songId);
        if (songOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.SONG_DOES_NOT_EXIST.getCode(), Message.SONG_DOES_NOT_EXIST.getMessage()));
            return map;
        }

        Optional<User> actorOpt = userRepository.findByEmailIgnoreCase(actorEmail);
        if (actorOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }

        User actor = actorOpt.get();
        boolean isMain = ownRepository.findBySongId(songId).stream()
                .anyMatch(o -> o.getUser() != null && o.getUser().getId().equals(actor.getId()) && isMainOwner(o));
        if (!isMain && !Constant.Role.ADMIN.name().equalsIgnoreCase(actor.getRole())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "Only the primary artist can edit this track."));
            return map;
        }

        Song song = songOpt.get();
        if (!Objects.equals(song.getStatus(), Constant.StatusSong.PENDING)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR400", "Only pending tracks (before admin approval) can be edited."));
            return map;
        }

        if (request.getName() != null && !request.getName().trim().isEmpty()) {
            song.setName(request.getName().trim());
        }
        if (request.getAudio() != null && !request.getAudio().trim().isEmpty()) {
            song.setAudio(request.getAudio().trim());
        }
        if (request.getAvatar() != null) {
            song.setAvatar(request.getAvatar().trim().isEmpty() ? null : request.getAvatar().trim());
        }
        if (request.getDuration() != null && request.getDuration() >= 0) {
            song.setDuration(request.getDuration());
        }
        if (request.getDescription() != null) {
            song.setDescription(request.getDescription().trim());
        }
        if (request.getLyrics() != null) {
            song.setLyrics(request.getLyrics());
        }
        if (request.getReleaseDate() != null) {
            song.setReleaseDate(request.getReleaseDate());
        }
        if (request.getAlbumId() != null) {
            if (request.getAlbumId().isBlank()) {
                song.setAlbum(null);
            } else {
                albumRepository.findById(request.getAlbumId()).ifPresent(song::setAlbum);
            }
        }

        Timestamp now = new Timestamp(System.currentTimeMillis());
        song.setUpdatedBy(actor.getId());
        song.setUpdatedDate(now);
        Song saved = songRepository.save(song);

        if (request.getGenreId() != null) {
            genreSongRepository.deleteBySongId(songId);
            if (!request.getGenreId().isBlank()) {
                genreRepository.findById(request.getGenreId()).ifPresent(genre -> {
                    GenreSong gs = GenreSong.builder()
                            .genre(genre)
                            .song(saved)
                            .status((byte) 1)
                            .createdBy(actor.getId())
                            .createdDate(now)
                            .build();
                    genreSongRepository.save(gs);
                });
            }
        }

        if (request.getCollaboratorIds() != null) {
            Set<String> desired = new HashSet<>(request.getCollaboratorIds());
            desired.remove(actor.getId());

            List<Own> existingFeats = ownRepository.findBySongId(songId).stream()
                    .filter(o -> !isMainOwner(o))
                    .toList();
            for (Own feat : existingFeats) {
                if (feat.getUser() == null || !desired.contains(feat.getUser().getId())) {
                    ownRepository.delete(feat);
                }
            }
            inviteCollaborators(saved, actor, new ArrayList<>(desired), now);
        }

        cacheInvalidationService.evictSongCaches();
        map.put(Constant.RESPONSE_KEY.DATA, toResponse(saved, actor.getId()));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getPendingCollaborations(String artistEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> artistOpt = userRepository.findByEmailIgnoreCase(artistEmail);
        if (artistOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }

        List<Map<String, Object>> invites = ownRepository
                .findByUserIdAndStatus(artistOpt.get().getId(), Constant.StatusOwn.PENDING)
                .stream()
                .filter(o -> o.getSong() != null)
                .map(o -> {
                    Song s = o.getSong();
                    List<Own> songOwners = getSortedOwners(s.getId());
                    User mainArtist = songOwners.stream()
                            .filter(this::isMainOwner)
                            .map(Own::getUser)
                            .findFirst()
                            .orElse(null);

                    Map<String, Object> dto = new HashMap<>();
                    dto.put("ownId", o.getId());
                    dto.put("songId", s.getId());
                    dto.put("songName", s.getName());
                    dto.put("songAvatar", s.getAvatar());
                    dto.put("audio", s.getAudio());
                    dto.put("duration", s.getDuration() != null ? s.getDuration() : 0);
                    dto.put("songStatus", s.getStatus());
                    dto.put("invitedById", mainArtist != null ? mainArtist.getId() : null);
                    dto.put("invitedByName", mainArtist != null ? NotificationService.displayName(mainArtist) : "Artist");
                    dto.put("invitedByAvatar", mainArtist != null ? mainArtist.getAvatar() : null);
                    dto.put("createdDate", o.getCreatedDate());
                    return dto;
                })
                .toList();

        map.put(Constant.RESPONSE_KEY.DATA, invites);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> respondCollaboration(String songId, boolean accept, String artistEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> artistOpt = userRepository.findByEmailIgnoreCase(artistEmail);
        if (artistOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        User responder = artistOpt.get();
        Optional<Own> ownOpt = ownRepository.findBySongIdAndUserId(songId, responder.getId());
        if (ownOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR404", "Collaboration invitation not found."));
            return map;
        }

        Own own = ownOpt.get();
        if (isMainOwner(own)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR400", "Primary artist cannot respond to their own track invite."));
            return map;
        }

        Song song = own.getSong();
        own.setStatus(accept ? Constant.StatusOwn.ACCEPTED : Constant.StatusOwn.DECLINED);
        own.setUpdatedBy(responder.getId());
        own.setUpdatedDate(new Timestamp(System.currentTimeMillis()));
        ownRepository.save(own);

        // Notify Main Artist about the response
        getSortedOwners(songId).stream()
                .filter(this::isMainOwner)
                .map(Own::getUser)
                .findFirst()
                .ifPresent(mainArtist -> notificationService.notifyUser(
                        mainArtist,
                        responder,
                        accept ? "COLLAB_ACCEPTED" : "COLLAB_DECLINED",
                        accept ? "Collaboration Accepted!" : "Collaboration Declined",
                        NotificationService.displayName(responder) + (accept
                                ? " accepted your collaboration invite on \"" + song.getName() + "\"."
                                : " declined your collaboration invite on \"" + song.getName() + "\"."),
                        "/artist/songs",
                        song.getAvatar()
                ));

        // If the song is already APPROVED and collaborator just accepted, notify collaborator's followers too!
        if (accept && Objects.equals(song.getStatus(), Constant.StatusSong.APPROVED)) {
            String responderName = NotificationService.displayName(responder);
            notificationService.notifyArtistFollowers(
                    responder,
                    "NEW_RELEASE",
                    "New Collaboration from " + responderName,
                    responderName + " is featured on \"" + song.getName() + "\". Listen now!",
                    "/",
                    song.getAvatar()
            );
        }

        cacheInvalidationService.evictSongCaches();
        map.put(Constant.RESPONSE_KEY.DATA, Map.of("songId", songId, "accepted", accept));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> leaveCollaboration(String songId, String artistEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> artistOpt = userRepository.findByEmailIgnoreCase(artistEmail);
        if (artistOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        Optional<Own> ownOpt = ownRepository.findBySongIdAndUserId(songId, artistOpt.get().getId());
        if (ownOpt.isEmpty() || isMainOwner(ownOpt.get())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR400", "Only a collaborating artist can leave credits."));
            return map;
        }
        ownRepository.delete(ownOpt.get());
        cacheInvalidationService.evictSongCaches();
        map.put(Constant.RESPONSE_KEY.DATA, Map.of("songId", songId, "left", true));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    private boolean matchesSongQuery(SongResponse s, String q) {
        return TextSearchUtil.matchesAny(
                q,
                s.getName(),
                s.getArtistName(),
                s.getGenreName(),
                s.getAlbumName(),
                s.getDescription()
        );
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getMySongs(String artistEmail, String q) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> artistOpt = userRepository.findByEmailIgnoreCase(artistEmail);
        if (artistOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        String artistId = artistOpt.get().getId();
        List<SongResponse> list = ownRepository.findByUserId(artistId)
                .stream()
                .filter(this::isAcceptedOwner)
                .map(Own::getSong)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(Song::getCreatedDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(s -> toResponse(s, artistId))
                .filter(s -> matchesSongQuery(s, q))
                .toList();

        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getAllSongsForAdmin(Byte status, String q) {
        Map<Object, Object> map = new HashMap<>();
        List<Song> songs = (status != null)
                ? songRepository.findByStatusOrderByCreatedDateDesc(status)
                : songRepository.findAllByOrderByCreatedDateDesc();

        List<SongResponse> list = songs.stream()
                .map(s -> toResponse(s, null))
                .filter(s -> matchesSongQuery(s, q))
                .toList();
        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getPublicApprovedSongs(String q) {
        Map<Object, Object> map = new HashMap<>();
        List<SongResponse> allApproved = redisService.getOrLoad(
                "songs:public",
                PUBLIC_TTL,
                new TypeReference<List<SongResponse>>() {},
                () -> songRepository.findByStatusOrderByCreatedDateDesc(Constant.StatusSong.APPROVED)
                        .stream()
                        .map(s -> toResponse(s, null))
                        .toList()
        );
        List<SongResponse> list = allApproved.stream()
                .filter(s -> matchesSongQuery(s, q))
                .toList();
        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> updateSongStatus(String songId, Byte status, String adminEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<Song> songOpt = songRepository.findById(songId);
        if (songOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.SONG_DOES_NOT_EXIST.getCode(), Message.SONG_DOES_NOT_EXIST.getMessage()));
            return map;
        }
        if (!Objects.equals(status, Constant.StatusSong.PENDING)
                && !Objects.equals(status, Constant.StatusSong.APPROVED)
                && !Objects.equals(status, Constant.StatusSong.REJECTED)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.CANNOT_UPDATE_STATUS.getCode(), "Invalid song status (0=Pending, 1=Approved, 2=Rejected)."));
            return map;
        }

        Song song = songOpt.get();
        song.setStatus(status);
        song.setUpdatedBy(adminEmail);
        song.setUpdatedDate(new Timestamp(System.currentTimeMillis()));
        Song saved = songRepository.save(song);

        if (Objects.equals(status, Constant.StatusSong.APPROVED) || Objects.equals(status, Constant.StatusSong.REJECTED)) {
            List<User> acceptedArtists = getSortedOwners(saved.getId()).stream()
                    .filter(this::isAcceptedOwner)
                    .map(Own::getUser)
                    .toList();

            User adminActor = userRepository.findByEmailIgnoreCase(adminEmail).orElse(null);
            boolean approved = Objects.equals(status, Constant.StatusSong.APPROVED);
            String allArtistLabel = acceptedArtists.stream()
                    .map(NotificationService::displayName)
                    .reduce((a, b) -> a + ", " + b)
                    .orElse("Artist");

            for (User artist : acceptedArtists) {
                String artistName = NotificationService.displayName(artist);
                resendMailService.sendSongModeration(
                        artist.getEmail(),
                        artistName,
                        saved.getName(),
                        saved.getAvatar(),
                        approved
                );
                notificationService.notifyUser(
                        artist,
                        adminActor,
                        approved ? "SONG_APPROVED" : "SONG_REJECTED",
                        approved ? "Track Approved!" : "Track Not Approved",
                        approved
                                ? "Your track \"" + saved.getName() + "\" has been approved and is now live on Sublime."
                                : "Your track \"" + saved.getName() + "\" was rejected during moderation.",
                        "/artist/songs",
                        saved.getAvatar()
                );
            }

            if (approved && !acceptedArtists.isEmpty()) {
                // Deduplicate followers across all participating artists so no listener gets duplicate pushes
                Set<String> notifiedFollowerIds = new HashSet<>();
                for (User a : acceptedArtists) {
                    notifiedFollowerIds.add(a.getId());
                }
                User primaryArtist = acceptedArtists.get(0);
                for (User artist : acceptedArtists) {
                    for (Follow f : followRepository.findByIdolId(artist.getId())) {
                        User follower = f.getUser();
                        if (follower != null && notifiedFollowerIds.add(follower.getId())) {
                            notificationService.notifyUser(
                                    follower,
                                    primaryArtist,
                                    "NEW_RELEASE",
                                    "New Release: " + allArtistLabel,
                                    allArtistLabel + " just released \"" + saved.getName() + "\". Listen now!",
                                    "/",
                                    saved.getAvatar()
                            );
                        }
                    }
                }
            }
        }

        cacheInvalidationService.evictSongCaches();
        map.put(Constant.RESPONSE_KEY.DATA, toResponse(saved, null));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> deleteSong(String songId, String actorEmail, boolean isAdmin) {
        Map<Object, Object> map = new HashMap<>();
        Optional<Song> songOpt = songRepository.findById(songId);
        if (songOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.SONG_DOES_NOT_EXIST.getCode(), Message.SONG_DOES_NOT_EXIST.getMessage()));
            return map;
        }

        if (!isAdmin) {
            Optional<User> actorOpt = userRepository.findByEmailIgnoreCase(actorEmail);
            boolean isMain = actorOpt.isPresent() && ownRepository.findBySongId(songId).stream()
                    .anyMatch(o -> o.getUser() != null && o.getUser().getId().equals(actorOpt.get().getId()) && isMainOwner(o));
            if (!isMain) {
                map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "Only the primary artist can delete this song."));
                return map;
            }
        }

        ownRepository.deleteBySongId(songId);
        genreSongRepository.deleteBySongId(songId);
        playlistSongRepository.deleteBySongId(songId);
        likedSongRepository.deleteBySongId(songId);
        recentSongRepository.deleteBySongId(songId);
        songMomentRepository.deleteBySongId(songId);
        songRepository.deleteById(songId);
        cacheInvalidationService.evictSongCaches();
        map.put(Constant.RESPONSE_KEY.DATA, songId);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

}
