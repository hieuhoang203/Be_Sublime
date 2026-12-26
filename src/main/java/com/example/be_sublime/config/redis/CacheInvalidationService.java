package com.example.be_sublime.config.redis;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Centralized domain-aware cache invalidation.
 * Guarantees zero stale data across Songs, Albums, Genres, Artists,
 * Playlists, Search, Library, Sound DNA, Analytics, and Notifications.
 */
@Service
@RequiredArgsConstructor
public class CacheInvalidationService {

    private final RedisService redisService;

    public void evictSongCaches() {
        redisService.evict("songs:public", "genres:all", "albums:public");
        redisService.evictByPrefix("album:detail:");
        redisService.evictByPrefix("artist:detail:");
        redisService.evictByPrefix("artist:analytics:");
        redisService.evictByPrefix("search:public:");
        redisService.evictByPrefix("user:library:");
    }

    public void evictAlbumCaches(String albumId) {
        redisService.evict("albums:public");
        if (albumId != null && !albumId.isBlank()) {
            redisService.evict("album:detail:" + albumId);
        } else {
            redisService.evictByPrefix("album:detail:");
        }
        redisService.evictByPrefix("artist:detail:");
        redisService.evictByPrefix("artist:analytics:");
        redisService.evictByPrefix("search:public:");
        redisService.evictByPrefix("user:library:");
    }

    public void evictGenreCaches() {
        redisService.evict("genres:all", "songs:public");
        redisService.evictByPrefix("search:public:");
    }

    public void evictArtistCaches(String artistId) {
        redisService.evict("artists:active");
        if (artistId != null && !artistId.isBlank()) {
            redisService.evict("artist:detail:" + artistId);
            redisService.evict("artist:analytics:" + artistId);
        } else {
            redisService.evictByPrefix("artist:detail:");
            redisService.evictByPrefix("artist:analytics:");
        }
        redisService.evictByPrefix("search:public:");
        redisService.evictByPrefix("user:library:");
    }

    public void evictUserLikeCaches(String userId) {
        if (userId != null && !userId.isBlank()) {
            redisService.evict(
                    "user:liked-ids:" + userId,
                    "user:sound-dna:" + userId,
                    "user:library:" + userId
            );
        }
        redisService.evictByPrefix("artist:analytics:");
    }

    public void evictUserFollowCaches(String userId, String artistId) {
        if (userId != null && !userId.isBlank()) {
            redisService.evict(
                    "user:sound-dna:" + userId,
                    "user:library:" + userId
            );
        }
        evictArtistCaches(artistId);
    }

    public void evictPlayCaches(String userId, String songId) {
        if (userId != null && !userId.isBlank()) {
            redisService.evict("user:sound-dna:" + userId);
        }
        redisService.evict("albums:public");
        redisService.evictByPrefix("album:detail:");
        redisService.evictByPrefix("artist:detail:");
        redisService.evictByPrefix("artist:analytics:");
    }

    public void evictPlaylistCaches(String playlistId, String ownerId) {
        if (ownerId != null && !ownerId.isBlank()) {
            redisService.evict("user:library:" + ownerId);
        }
        redisService.evictByPrefix("search:public:");
    }

    public void evictNotificationUnread(String userId) {
        if (userId != null && !userId.isBlank()) {
            redisService.evict("notif:unread:" + userId, "notif:inbox:" + userId);
        }
    }

}
