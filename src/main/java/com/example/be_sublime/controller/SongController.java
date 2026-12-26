package com.example.be_sublime.controller;

import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.request.SongRequest;
import com.example.be_sublime.service.SongService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
public class SongController {

    private final SongService songService;

    // Public: Approved songs for listeners
    @GetMapping("/songs")
    public ResponseEntity<ResponseData<Object>> getPublicSongs(
            @RequestParam(required = false) String q
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(songService.getPublicApprovedSongs(q)));
    }

    // Public: Active artists directory (for multi-artist picker & discovery)
    @GetMapping("/artists")
    public ResponseEntity<ResponseData<Object>> getActiveArtists(
            @RequestParam(required = false) String q
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(songService.getActiveArtists(q)));
    }

    // Public: Artist profile detail & discography
    @GetMapping("/artists/{id}")
    public ResponseEntity<ResponseData<Object>> getArtistDetail(
            @PathVariable String id,
            Authentication authentication
    ) {
        String email = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(ResponseData.createResponse(songService.getArtistDetail(id, email)));
    }

    // Artist: Collaboration invitations (pending invites, accept/decline, leave)
    @GetMapping("/artist/collaborations/pending")
    public ResponseEntity<ResponseData<Object>> getPendingCollaborations(Authentication authentication) {
        return ResponseEntity.ok(ResponseData.createResponse(
                songService.getPendingCollaborations(authentication.getName())
        ));
    }

    @PostMapping("/artist/collaborations/{songId}/respond")
    public ResponseEntity<ResponseData<Object>> respondCollaboration(
            @PathVariable String songId,
            @RequestBody Map<String, Boolean> body,
            Authentication authentication
    ) {
        boolean accept = Boolean.TRUE.equals(body.get("accept"));
        return ResponseEntity.ok(ResponseData.createResponse(
                songService.respondCollaboration(songId, accept, authentication.getName())
        ));
    }

    @DeleteMapping("/artist/collaborations/{songId}/leave")
    public ResponseEntity<ResponseData<Object>> leaveCollaboration(
            @PathVariable String songId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                songService.leaveCollaboration(songId, authentication.getName())
        ));
    }

    // Artist: Upload song & manage own catalog
    @PostMapping("/artist/songs")
    public ResponseEntity<ResponseData<Object>> createSong(
            @Valid @RequestBody SongRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(songService.createSong(request, authentication.getName())));
    }

    @GetMapping("/artist/songs/my")
    public ResponseEntity<ResponseData<Object>> getMySongs(
            @RequestParam(required = false) String q,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(songService.getMySongs(authentication.getName(), q)));
    }

    @PutMapping("/artist/songs/{id}")
    public ResponseEntity<ResponseData<Object>> updateMyPendingSong(
            @PathVariable String id,
            @RequestBody SongRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                songService.updateSongByArtist(id, request, authentication.getName())
        ));
    }

    @DeleteMapping("/artist/songs/{id}")
    public ResponseEntity<ResponseData<Object>> deleteMySong(
            @PathVariable String id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(songService.deleteSong(id, authentication.getName(), false)));
    }

    // Admin: Moderate & manage all songs
    @GetMapping("/admin/songs")
    public ResponseEntity<ResponseData<Object>> getAllSongsForAdmin(
            @RequestParam(required = false) Byte status,
            @RequestParam(required = false) String q
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(songService.getAllSongsForAdmin(status, q)));
    }

    @PatchMapping("/admin/songs/{id}/status")
    public ResponseEntity<ResponseData<Object>> updateSongStatus(
            @PathVariable String id,
            @RequestParam Byte status,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(songService.updateSongStatus(id, status, authentication.getName())));
    }

    @DeleteMapping("/admin/songs/{id}")
    public ResponseEntity<ResponseData<Object>> deleteSongAsAdmin(
            @PathVariable String id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(songService.deleteSong(id, authentication.getName(), true)));
    }

}
