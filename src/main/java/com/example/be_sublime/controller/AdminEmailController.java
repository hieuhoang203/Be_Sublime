package com.example.be_sublime.controller;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.config.email.ResendMailService;
import com.example.be_sublime.repository.UserRepository;
import com.example.be_sublime.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/emails")
@RequiredArgsConstructor
public class AdminEmailController {

    private final ResendMailService resendMailService;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    @PostMapping("/send")
    public ResponseEntity<ResponseData<Object>> sendCustomEmail(
            @RequestBody Map<String, String> body,
            Authentication authentication
    ) {
        Map<Object, Object> map = new HashMap<>();
        String to = body.get("to");
        String subject = body.get("subject");
        String badge = body.get("badge");
        String headline = body.get("headline");
        String message = body.get("message");
        String ctaLabel = body.get("ctaLabel");
        String ctaUrl = body.get("ctaUrl");

        if (to == null || to.isBlank() || subject == null || subject.isBlank() || message == null || message.isBlank()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR400", "Recipient email, subject, and message are required."));
            return ResponseEntity.ok(ResponseData.createResponse(map));
        }

        Map<String, Object> sendResult = resendMailService.sendCustomCampaign(
                to.trim(),
                subject.trim(),
                badge,
                headline,
                message,
                ctaLabel,
                ctaUrl
        );

        if (Boolean.TRUE.equals(sendResult.get("sent"))) {
            userRepository.findByEmailIgnoreCase(to.trim()).ifPresent(recipient -> {
                var adminActor = authentication != null
                        ? userRepository.findByEmailIgnoreCase(authentication.getName()).orElse(null)
                        : null;
                notificationService.notifyUser(
                        recipient,
                        adminActor,
                        "ADMIN_ANNOUNCEMENT",
                        (headline != null && !headline.isBlank()) ? headline.trim() : subject.trim(),
                        message.trim(),
                        (ctaUrl != null && !ctaUrl.isBlank()) ? ctaUrl.trim() : "/",
                        null
                );
            });
            map.put(Constant.RESPONSE_KEY.DATA, sendResult);
            map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        } else {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError("ERR500", String.valueOf(sendResult.getOrDefault("error", "Failed to send email via Resend."))));
        }
        return ResponseEntity.ok(ResponseData.createResponse(map));
    }

}
