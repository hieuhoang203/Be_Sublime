package com.example.be_sublime.controller;

import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.request.RegisterRequest;
import com.example.be_sublime.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value = "/api")
@RequiredArgsConstructor
@CrossOrigin("*")
public class AuthController {

    private final UserService userService;

    @SuppressWarnings("rawtypes")
    @PostMapping(value = "/register")
    public ResponseEntity<ResponseData> register(@Valid @RequestBody RegisterRequest registerRequest) {
        return ResponseEntity.ok((ResponseData) userService.registerUser(registerRequest));
    }

}
