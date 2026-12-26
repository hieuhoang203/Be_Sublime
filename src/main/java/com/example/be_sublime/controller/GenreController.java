package com.example.be_sublime.controller;

import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.request.GenreRequest;
import com.example.be_sublime.service.GenreService;
import jakarta.validation.Valid;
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

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class GenreController {

    private final GenreService genreService;

    @GetMapping("/genres")
    public ResponseEntity<ResponseData<Object>> getAllGenres(
            @RequestParam(required = false) String q
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(genreService.getAllGenres(q)));
    }

    @GetMapping("/genres/{id}")
    public ResponseEntity<ResponseData<Object>> getGenreById(@PathVariable String id) {
        return ResponseEntity.ok(ResponseData.createResponse(genreService.getGenreById(id)));
    }

    @PostMapping("/admin/genres")
    public ResponseEntity<ResponseData<Object>> createGenre(
            @Valid @RequestBody GenreRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(genreService.createGenre(request, authentication.getName())));
    }

    @PutMapping("/admin/genres/{id}")
    public ResponseEntity<ResponseData<Object>> updateGenre(
            @PathVariable String id,
            @Valid @RequestBody GenreRequest request,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(genreService.updateGenre(id, request, authentication.getName())));
    }

    @DeleteMapping("/admin/genres/{id}")
    public ResponseEntity<ResponseData<Object>> deleteGenre(@PathVariable String id) {
        return ResponseEntity.ok(ResponseData.createResponse(genreService.deleteGenre(id)));
    }

}
