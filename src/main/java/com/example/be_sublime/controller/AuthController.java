package com.example.be_sublime.controller;

import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.request.LoginRequest;
import com.example.be_sublime.request.RegisterRequest;
import com.example.be_sublime.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value = "/api")
@RequiredArgsConstructor
public class AuthController {

    private final UserService userService;

    @PostMapping(value = {"/auth/register", "/register"})
    public ResponseEntity<ResponseData<Object>> register(@Valid @RequestBody RegisterRequest registerRequest) {
        return ResponseEntity.ok(ResponseData.createResponse(userService.registerUser(registerRequest)));
    }

    @PostMapping(value = {"/auth/login", "/login"})
    public ResponseEntity<ResponseData<Object>> login(@Valid @RequestBody LoginRequest loginRequest) {
        return ResponseEntity.ok(ResponseData.createResponse(userService.loginUser(loginRequest, false)));
    }

    @PostMapping(value = "/auth/admin/login")
    public ResponseEntity<ResponseData<Object>> adminLogin(@Valid @RequestBody LoginRequest loginRequest) {
        return ResponseEntity.ok(ResponseData.createResponse(userService.loginUser(loginRequest, true)));
    }

    @GetMapping(value = "/auth/me")
    public ResponseEntity<ResponseData<Object>> me(Authentication authentication) {
        return ResponseEntity.ok(ResponseData.createResponse(userService.getCurrentUser(authentication.getName())));
    }

    @PostMapping(value = "/auth/refresh")
    public ResponseEntity<ResponseData<Object>> refresh(@RequestBody java.util.Map<String, String> body) {
        return ResponseEntity.ok(ResponseData.createResponse(userService.refreshAccessToken(body.get("refreshToken"))));
    }

    @PostMapping(value = "/auth/logout")
    public ResponseEntity<ResponseData<Object>> logout(Authentication authentication) {
        String email = authentication != null ? authentication.getName() : null;
        return ResponseEntity.ok(ResponseData.createResponse(userService.logoutUser(email)));
    }

    @PostMapping(value = "/auth/forgot-password")
    public ResponseEntity<ResponseData<Object>> forgotPassword(@RequestBody java.util.Map<String, String> body) {
        return ResponseEntity.ok(ResponseData.createResponse(userService.sendForgotPasswordOtp(body.get("email"))));
    }

    @PostMapping(value = "/auth/reset-password")
    public ResponseEntity<ResponseData<Object>> resetPassword(@RequestBody java.util.Map<String, String> body) {
        return ResponseEntity.ok(ResponseData.createResponse(
                userService.resetPasswordWithOtp(body.get("email"), body.get("otp"), body.get("newPassword"))
        ));
    }

}
