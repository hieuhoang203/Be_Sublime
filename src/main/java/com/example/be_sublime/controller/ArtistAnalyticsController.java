package com.example.be_sublime.controller;

import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.service.ArtistAnalyticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/artist/analytics")
@RequiredArgsConstructor
public class ArtistAnalyticsController {

    private final ArtistAnalyticsService artistAnalyticsService;

    @GetMapping
    public ResponseEntity<ResponseData<Object>> getAnalytics(Authentication authentication) {
        return ResponseEntity.ok(ResponseData.createResponse(
                artistAnalyticsService.getArtistAnalytics(authentication.getName())
        ));
    }

}
