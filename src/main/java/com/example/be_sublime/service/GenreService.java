package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.common.TextSearchUtil;
import com.example.be_sublime.config.redis.CacheInvalidationService;
import com.example.be_sublime.config.redis.RedisService;
import com.example.be_sublime.entity.Genre;
import com.example.be_sublime.repository.GenreAlbumRepository;
import com.example.be_sublime.repository.GenreRepository;
import com.example.be_sublime.repository.GenreSongRepository;
import com.example.be_sublime.request.GenreRequest;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class GenreService {

    private static final Duration GENRES_TTL = Duration.ofMinutes(10);

    private final GenreRepository genreRepository;
    private final GenreSongRepository genreSongRepository;
    private final GenreAlbumRepository genreAlbumRepository;
    private final RedisService redisService;
    private final CacheInvalidationService cacheInvalidationService;

    private Map<String, Object> toDto(Genre genre) {
        var links = genreSongRepository.findByGenreId(genre.getId());
        long approvedCount = links.stream()
                .filter(gs -> gs.getSong() != null && java.util.Objects.equals(gs.getSong().getStatus(), Constant.StatusSong.APPROVED))
                .count();
        Map<String, Object> dto = new HashMap<>();
        dto.put("id", genre.getId());
        dto.put("name", genre.getName());
        dto.put("color", genre.getColor() != null ? genre.getColor() : "#1db954");
        dto.put("description", genre.getDescription());
        dto.put("status", genre.getStatus());
        dto.put("songCount", approvedCount);
        dto.put("totalSongCount", links.size());
        dto.put("createdDate", genre.getCreatedDate());
        dto.put("updatedDate", genre.getUpdatedDate());
        return dto;
    }

    public Map<Object, Object> getAllGenres(String q) {
        Map<Object, Object> map = new HashMap<>();
        List<Map<String, Object>> allGenres = redisService.getOrLoad(
                "genres:all",
                GENRES_TTL,
                new TypeReference<List<Map<String, Object>>>() {},
                () -> genreRepository.findAllByOrderByCreatedDateDesc()
                        .stream()
                        .map(this::toDto)
                        .toList()
        );

        List<Map<String, Object>> list = allGenres.stream()
                .filter(g -> TextSearchUtil.matchesAny(
                        q,
                        String.valueOf(g.getOrDefault("name", "")),
                        String.valueOf(g.getOrDefault("description", ""))
                ))
                .toList();
        map.put(Constant.RESPONSE_KEY.DATA, list);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    public Map<Object, Object> getGenreById(String id) {
        Map<Object, Object> map = new HashMap<>();
        Optional<Genre> genreOpt = genreRepository.findById(id);
        if (genreOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.GENRES_DOES_NOT_EXIST.getCode(), Message.GENRES_DOES_NOT_EXIST.getMessage()));
            return map;
        }
        map.put(Constant.RESPONSE_KEY.DATA, toDto(genreOpt.get()));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    public Map<Object, Object> createGenre(GenreRequest request, String adminEmail) {
        Map<Object, Object> map = new HashMap<>();
        String name = request.getName().trim();
        if (genreRepository.existsByNameIgnoreCase(name)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_MUSIC_GENRES_NAME.getCode(), "Genre already exists!"));
            return map;
        }

        Timestamp now = new Timestamp(System.currentTimeMillis());
        Genre genre = Genre.builder()
                .name(name)
                .color(request.getColor() != null && !request.getColor().isBlank() ? request.getColor().trim() : "#1db954")
                .description(request.getDescription() != null ? request.getDescription().trim() : "")
                .status((byte) 1)
                .createdBy(adminEmail)
                .createdDate(now)
                .updatedBy(adminEmail)
                .updatedDate(now)
                .build();

        Genre saved = genreRepository.save(genre);
        cacheInvalidationService.evictGenreCaches();
        map.put(Constant.RESPONSE_KEY.DATA, toDto(saved));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    public Map<Object, Object> updateGenre(String id, GenreRequest request, String adminEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<Genre> genreOpt = genreRepository.findById(id);
        if (genreOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.GENRES_DOES_NOT_EXIST.getCode(), Message.GENRES_DOES_NOT_EXIST.getMessage()));
            return map;
        }

        Genre genre = genreOpt.get();
        String newName = request.getName().trim();
        if (!genre.getName().equalsIgnoreCase(newName) && genreRepository.existsByNameIgnoreCase(newName)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_MUSIC_GENRES_NAME.getCode(), "Genre name already exists!"));
            return map;
        }

        genre.setName(newName);
        if (request.getColor() != null && !request.getColor().isBlank()) {
            genre.setColor(request.getColor().trim());
        }
        genre.setDescription(request.getDescription() != null ? request.getDescription().trim() : "");
        genre.setUpdatedBy(adminEmail);
        genre.setUpdatedDate(new Timestamp(System.currentTimeMillis()));

        Genre saved = genreRepository.save(genre);
        cacheInvalidationService.evictGenreCaches();
        map.put(Constant.RESPONSE_KEY.DATA, toDto(saved));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    @Transactional
    public Map<Object, Object> deleteGenre(String id) {
        Map<Object, Object> map = new HashMap<>();
        if (!genreRepository.existsById(id)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.GENRES_DOES_NOT_EXIST.getCode(), Message.GENRES_DOES_NOT_EXIST.getMessage()));
            return map;
        }
        genreSongRepository.deleteByGenreId(id);
        genreAlbumRepository.deleteByGenreId(id);
        genreRepository.deleteById(id);
        cacheInvalidationService.evictGenreCaches();
        map.put(Constant.RESPONSE_KEY.DATA, id);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

}
