package com.example.be_sublime.controller;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.service.CloudinaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/media")
@RequiredArgsConstructor
public class MediaController {

    private final CloudinaryService cloudinaryService;

    /**
     * Issues a signed Cloudinary upload signature:
     * - "song" / "audio"            -> folder "songs"     (ARTIST / ADMIN only)
     * - "song-avatar" / "avt-songs" -> folder "avt-songs" (ARTIST / ADMIN only)
     * - "user-avatar" / "avt-users" -> folder "avt-users" (any authenticated USER / ARTIST / ADMIN)
     */
    @PostMapping("/upload-signature")
    public ResponseEntity<ResponseData<Object>> getUploadSignature(
            @RequestParam(defaultValue = "user-avatar") String mediaType,
            Authentication authentication
    ) {
        String normalized = mediaType.trim().toLowerCase();
        boolean requiresCreatorRole = normalized.equals("song")
                || normalized.equals("audio")
                || normalized.equals("song-avatar")
                || normalized.equals("avt-songs")
                || normalized.equals("album-avatar")
                || normalized.equals("avt-albums");

        if (requiresCreatorRole) {
            boolean canUploadSongMedia = authentication.getAuthorities().stream()
                    .map(GrantedAuthority::getAuthority)
                    .anyMatch(auth -> auth.equals("ROLE_ARTIST") || auth.equals("ROLE_ADMIN"));

            if (!canUploadSongMedia) {
                Map<Object, Object> denied = new HashMap<>();
                denied.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR403", "Only artists and admins can upload song files or song covers."));
                return ResponseEntity.status(403).body(ResponseData.createResponse(denied));
            }
        }

        return ResponseEntity.ok(ResponseData.createResponse(cloudinaryService.generateUploadSignature(mediaType)));
    }

    @DeleteMapping
    public ResponseEntity<ResponseData<Object>> deleteMedia(
            @RequestParam String publicId,
            @RequestParam(defaultValue = "user-avatar") String mediaType
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(cloudinaryService.deleteAsset(publicId, mediaType)));
    }

}
