package com.example.be_sublime.controller;

import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping
    public ResponseEntity<ResponseData<Object>> getMyNotifications(Authentication authentication) {
        return ResponseEntity.ok(ResponseData.createResponse(
                notificationService.getMyNotifications(authentication.getName())
        ));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<ResponseData<Object>> markAsRead(
            @PathVariable String id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                notificationService.markAsRead(id, authentication.getName())
        ));
    }

    @PatchMapping("/read-all")
    public ResponseEntity<ResponseData<Object>> markAllAsRead(Authentication authentication) {
        return ResponseEntity.ok(ResponseData.createResponse(
                notificationService.markAllAsRead(authentication.getName())
        ));
    }

    @PatchMapping("/read-by-route")
    public ResponseEntity<ResponseData<Object>> markRouteAsRead(
            @RequestParam String route,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                notificationService.markRouteAsRead(route, authentication.getName())
        ));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ResponseData<Object>> deleteNotification(
            @PathVariable String id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                notificationService.deleteNotification(id, authentication.getName())
        ));
    }

    @PostMapping("/fcm-token")
    public ResponseEntity<ResponseData<Object>> registerFcmToken(
            @RequestBody Map<String, String> body,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                notificationService.registerFcmToken(
                        body.get("token"),
                        body.get("deviceInfo"),
                        authentication.getName()
                )
        ));
    }

    @DeleteMapping("/fcm-token")
    public ResponseEntity<ResponseData<Object>> unregisterFcmToken(@RequestBody Map<String, String> body) {
        return ResponseEntity.ok(ResponseData.createResponse(
                notificationService.unregisterFcmToken(body.get("token"))
        ));
    }

}
