package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.config.email.ResendMailService;
import com.example.be_sublime.entity.Album;
import com.example.be_sublime.entity.Genre;
import com.example.be_sublime.entity.GenreSong;
import com.example.be_sublime.entity.Own;
import com.example.be_sublime.entity.Song;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.AlbumRepository;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class SongService {

    private final SongRepository songRepository;
    private final UserRepository userRepository;
    private final OwnRepository ownRepository;
    private final GenreRepository genreRepository;
    private final GenreSongRepository genreSongRepository;
    private final AlbumRepository albumRepository;
    private final LikedSongRepository likedSongRepository;
    private final RecentSongRepository recentSongRepository;
    private final SongMomentRepository songMomentRepository;
    private final PlaylistSongRepository playlistSongRepository;
    private final ResendMailService resendMailService;
    private final NotificationService notificationService;

    private SongResponse toResponse(Song song) {
        List<Own> owners = ownRepository.findBySongId(song.getId());
        User artist = owners.isEmpty() ? null : owners.get(0).getUser();
        String artistName = artist != null
                ? (artist.getStageName() != null && !artist.getStageName().isBlank()
                ? artist.getStageName()
                : (artist.getFirstName() + " " + artist.getLastName()).trim())
                : "Unknown Artist";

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
                .artistId(artist != null ? artist.getId() : null)
                .artistName(artistName)
                .genreId(genre != null ? genre.getId() : null)
                .genreName(genre != null ? genre.getName() : null)
                .albumId(album != null ? album.getId() : null)
                .albumName(album != null ? album.getName() : null)
                .createdDate(song.getCreatedDate())
                .build();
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

        Own own = Own.builder()
                .song(saved)
                .user(actor)
                .status((byte) 1)
                .createdBy(actor.getId())
                .createdDate(now)
                .build();
        ownRepository.save(own);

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

        map.put(Constant.RESPONSE_KEY.DATA, toResponse(saved));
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
        boolean ownsSong = ownRepository.findBySongId(songId).stream()
                .anyMatch(o -> o.getUser() != null && o.getUser().getId().equals(actor.getId()));
        if (!ownsSong && !Constant.Role.ADMIN.name().equalsIgnoreCase(actor.getRole())) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "You do not have permission to edit this track."));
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

        map.put(Constant.RESPONSE_KEY.DATA, toResponse(saved));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getMySongs(String artistEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> artistOpt = userRepository.findByEmailIgnoreCase(artistEmail);
        if (artistOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        List<SongResponse> list = ownRepository.findByUserId(artistOpt.get().getId())
                .stream()
                .map(Own::getSong)
                .filter(Objects::nonNull)
                .map(this::toResponse)
                .toList();

        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getAllSongsForAdmin(Byte status) {
        Map<Object, Object> map = new HashMap<>();
        List<Song> songs = (status != null)
                ? songRepository.findByStatusOrderByCreatedDateDesc(status)
                : songRepository.findAllByOrderByCreatedDateDesc();

        List<SongResponse> list = songs.stream().map(this::toResponse).toList();
        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional(readOnly = true)
    public Map<Object, Object> getPublicApprovedSongs() {
        Map<Object, Object> map = new HashMap<>();
        List<SongResponse> list = songRepository.findByStatusOrderByCreatedDateDesc(Constant.StatusSong.APPROVED)
                .stream()
                .map(this::toResponse)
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
            List<Own> owners = ownRepository.findBySongId(saved.getId());
            if (!owners.isEmpty() && owners.get(0).getUser() != null) {
                User artist = owners.get(0).getUser();
                User adminActor = userRepository.findByEmailIgnoreCase(adminEmail).orElse(null);
                String artistName = artist.getStageName() != null && !artist.getStageName().isBlank()
                        ? artist.getStageName()
                        : (artist.getFirstName() + " " + artist.getLastName()).trim();
                boolean approved = Objects.equals(status, Constant.StatusSong.APPROVED);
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
                if (approved) {
                    notificationService.notifyArtistFollowers(
                            artist,
                            "NEW_RELEASE",
                            "New Track from " + artistName,
                            artistName + " just released \"" + saved.getName() + "\". Listen now!",
                            "/",
                            saved.getAvatar()
                    );
                }
            }
        }

        map.put(Constant.RESPONSE_KEY.DATA, toResponse(saved));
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
            boolean ownsSong = actorOpt.isPresent() && ownRepository.findBySongId(songId).stream()
                    .anyMatch(o -> o.getUser() != null && o.getUser().getId().equals(actorOpt.get().getId()));
            if (!ownsSong) {
                map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "You do not have permission to delete this song."));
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

        map.put(Constant.RESPONSE_KEY.DATA, songId);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

}
