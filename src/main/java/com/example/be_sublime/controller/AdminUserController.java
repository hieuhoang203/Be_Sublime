package com.example.be_sublime.controller;

import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.service.AdminUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    @GetMapping
    public ResponseEntity<ResponseData<Object>> getUsers(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) Byte status,
            @RequestParam(required = false) String q
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(adminUserService.getUsers(role, status, q)));
    }

    @GetMapping("/{id}/detail")
    public ResponseEntity<ResponseData<Object>> getUserDetail(@PathVariable String id) {
        return ResponseEntity.ok(ResponseData.createResponse(adminUserService.getUserDetail(id)));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<ResponseData<Object>> updateStatus(
            @PathVariable String id,
            @RequestParam Byte status,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                adminUserService.updateUserStatus(id, status, authentication.getName())
        ));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ResponseData<Object>> deleteUser(
            @PathVariable String id,
            Authentication authentication
    ) {
        return ResponseEntity.ok(ResponseData.createResponse(
                adminUserService.deleteUser(id, authentication.getName())
        ));
    }

}
