package com.example.be_sublime.controller;

import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.service.InteractionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class InteractionController {

    private final InteractionService interactionService;

    @PostMapping("/songs/{songId}/like")
    public ResponseEntity<ResponseData<Object>> toggleLike(
            @PathVariable String songId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                interactionService.toggleLike(songId, authentication.getName())
        ));
    }

    @GetMapping("/user/liked-songs")
    public ResponseEntity<ResponseData<Object>> getLikedSongs(
            @RequestParam(required = false) String q,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                interactionService.getLikedSongs(authentication.getName(), q)
        ));
    }

    @PostMapping("/artists/{artistId}/follow")
    public ResponseEntity<ResponseData<Object>> toggleFollow(
            @PathVariable String artistId,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                interactionService.toggleFollow(artistId, authentication.getName())
        ));
    }

    @GetMapping("/songs/{songId}/moments")
    public ResponseEntity<ResponseData<Object>> getSongMoments(@PathVariable String songId) {
        return ResponseEntity.ok(ResponseData.createResponse(interactionService.getSongMoments(songId)));
    }

    @PostMapping("/songs/{songId}/moments")
    public ResponseEntity<ResponseData<Object>> addSongMoment(
            @PathVariable String songId,
            @RequestBody Map<String, Object> body,
            Authentication authentication
    ) {
        Integer ts = body.get("timestampSeconds") instanceof Number n ? n.intValue() : 0;
        String content = body.get("content") != null ? String.valueOf(body.get("content")) : "";
        String emoji = body.get("emoji") != null ? String.valueOf(body.get("emoji")) : "🔥";
        return ResponseEntity.ok(ResponseData.createResponse(
                interactionService.addSongMoment(songId, ts, content, emoji, authentication.getName())
        ));
    }

    @PostMapping("/songs/{songId}/play")
    public ResponseEntity<ResponseData<Object>> recordPlay(
            @PathVariable String songId,
            Authentication authentication
    ) {
        String email = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(ResponseData.createResponse(interactionService.recordPlay(songId, email)));
    }

    @GetMapping("/search")
    public ResponseEntity<ResponseData<Object>> search(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "false") boolean saveHistory,
            Authentication authentication
    ) {
        String email = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(ResponseData.createResponse(interactionService.searchAll(q, email, saveHistory)));
    }

    @GetMapping("/search/recent")
    public ResponseEntity<ResponseData<Object>> getRecentSearches(Authentication authentication) {
        return ResponseEntity.ok(ResponseData.createResponse(
                interactionService.getRecentSearches(authentication.getName())
        ));
    }

    @DeleteMapping("/search/recent")
    public ResponseEntity<ResponseData<Object>> clearRecentSearches(Authentication authentication) {
        return ResponseEntity.ok(ResponseData.createResponse(
                interactionService.clearRecentSearches(authentication.getName())
        ));
    }

    @GetMapping("/songs/mood")
    public ResponseEntity<ResponseData<Object>> moodPlaylist(
            @RequestParam(defaultValue = "") String prompt,
            Authentication authentication
    ) {
        String email = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(ResponseData.createResponse(interactionService.generateMoodPlaylist(prompt, email)));
    }

    @GetMapping("/user/sound-dna")
    public ResponseEntity<ResponseData<Object>> getSoundDna(Authentication authentication) {
        return ResponseEntity.ok(ResponseData.createResponse(
                interactionService.getSoundDna(authentication.getName())
        ));
    }

    @GetMapping("/user/library")
    public ResponseEntity<ResponseData<Object>> getUserLibrary(Authentication authentication) {
        return ResponseEntity.ok(ResponseData.createResponse(
                interactionService.getUserLibrary(authentication.getName())
        ));
    }

}
