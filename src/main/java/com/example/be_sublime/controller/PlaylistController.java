package com.example.be_sublime.controller;

import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.service.PlaylistService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PlaylistController {

    private final PlaylistService playlistService;

    @GetMapping("/user/playlists")
    public ResponseEntity<ResponseData<Object>> getMyPlaylists(
            @RequestParam(required = false) String q,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(playlistService.getMyPlaylists(authentication.getName(), q)));
    }

    @GetMapping("/playlists/{id}")
    public ResponseEntity<ResponseData<Object>> getPlaylistDetail(
            @PathVariable String id,
            Authentication authentication
    ) {
        String email = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(ResponseData.createResponse(playlistService.getPlaylistDetail(id, email)));
    }

    @PostMapping("/user/playlists")
    public ResponseEntity<ResponseData<Object>> createPlaylist(
            @RequestBody Map<String, Object> body,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(playlistService.createPlaylist(body, authentication.getName())));
    }

    @PutMapping("/user/playlists/{id}")
    public ResponseEntity<ResponseData<Object>> updatePlaylist(
            @PathVariable String id,
            @RequestBody Map<String, Object> body,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(playlistService.updatePlaylist(id, body, authentication.getName())));
    }

    @DeleteMapping("/user/playlists/{id}")
    public ResponseEntity<ResponseData<Object>> deletePlaylist(
            @PathVariable String id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(playlistService.deletePlaylist(id, authentication.getName())));
    }

    @PostMapping("/user/playlists/{id}/songs")
    public ResponseEntity<ResponseData<Object>> addSongToPlaylist(
            @PathVariable String id,
            @RequestBody Map<String, String> body,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                playlistService.addSongToPlaylist(id, body.get("songId"), authentication.getName())
        ));
    }

    @DeleteMapping("/user/playlists/{id}/songs/{songId}")
    public ResponseEntity<ResponseData<Object>> removeSongFromPlaylist(
            @PathVariable String id,
            @PathVariable String songId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                playlistService.removeSongFromPlaylist(id, songId, authentication.getName())
        ));
    }

}
