package com.example.be_sublime.controller;

import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.service.AlbumService;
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
public class AlbumController {

    private final AlbumService albumService;

    @GetMapping("/albums")
    public ResponseEntity<ResponseData<Object>> getPublicAlbums() {
        return ResponseEntity.ok(ResponseData.createResponse(albumService.getPublicAlbums()));
    }

    @GetMapping("/albums/{id}")
    public ResponseEntity<ResponseData<Object>> getAlbumDetail(
            @PathVariable String id,
            Authentication authentication
    ) {
        String viewerEmail = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(ResponseData.createResponse(albumService.getAlbumDetail(id, viewerEmail)));
    }

    // Artist endpoints
    @GetMapping("/artist/albums/my")
    public ResponseEntity<ResponseData<Object>> getMyAlbums(
            @RequestParam(required = false) String q,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(albumService.getMyAlbums(authentication.getName(), q)));
    }

    @PostMapping("/artist/albums")
    public ResponseEntity<ResponseData<Object>> createArtistAlbum(
            @RequestBody Map<String, Object> body,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(albumService.createAlbum(body, authentication.getName(), false)));
    }

    @PutMapping("/artist/albums/{id}")
    public ResponseEntity<ResponseData<Object>> updateArtistAlbum(
            @PathVariable String id,
            @RequestBody Map<String, Object> body,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(albumService.updateAlbum(id, body, authentication.getName(), false)));
    }

    @DeleteMapping("/artist/albums/{id}")
    public ResponseEntity<ResponseData<Object>> deleteArtistAlbum(
            @PathVariable String id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(albumService.deleteAlbum(id, authentication.getName(), false)));
    }

    // Admin endpoints
    @GetMapping("/admin/albums")
    public ResponseEntity<ResponseData<Object>> getAllAlbumsForAdmin(
            @RequestParam(required = false) String q
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(albumService.getAllAlbumsForAdmin(q)));
    }

    @PostMapping("/admin/albums")
    public ResponseEntity<ResponseData<Object>> createAdminAlbum(
            @RequestBody Map<String, Object> body,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(albumService.createAlbum(body, authentication.getName(), true)));
    }

    @PutMapping("/admin/albums/{id}")
    public ResponseEntity<ResponseData<Object>> updateAdminAlbum(
            @PathVariable String id,
            @RequestBody Map<String, Object> body,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(albumService.updateAlbum(id, body, authentication.getName(), true)));
    }

    @PatchMapping("/admin/albums/{id}/status")
    public ResponseEntity<ResponseData<Object>> updateAlbumStatus(
            @PathVariable String id,
            @RequestParam String status,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(albumService.updateAlbumStatus(id, status, authentication.getName())));
    }

    @DeleteMapping("/admin/albums/{id}")
    public ResponseEntity<ResponseData<Object>> deleteAdminAlbum(
            @PathVariable String id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(albumService.deleteAlbum(id, authentication.getName(), true)));
    }

}
