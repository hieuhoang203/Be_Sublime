package com.example.be_sublime.controller;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.config.redis.CacheInvalidationService;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserController {

    private final UserRepository userRepository;
    private final CacheInvalidationService cacheInvalidationService;

    @PutMapping("/profile")
    public ResponseEntity<ResponseData<Object>> updateProfile(
            @RequestBody Map<String, Object> body,
            Authentication authentication
    ) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(authentication.getName());
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return ResponseEntity.ok(ResponseData.createResponse(map));
        }

        User user = userOpt.get();
        if (body.get("firstName") instanceof String fn && !fn.isBlank()) user.setFirstName(fn.trim());
        if (body.get("lastName") instanceof String ln && !ln.isBlank()) user.setLastName(ln.trim());
        if (body.get("stageName") instanceof String sn) user.setStageName(sn.trim());
        if (body.get("bio") instanceof String bio) user.setBio(bio.trim());
        if (body.get("location") instanceof String loc) user.setLocation(loc.trim());
        if (body.get("avatar") instanceof String avt) user.setAvatar(avt.trim());

        user.setUpdatedBy(user.getId());
        user.setUpdatedDate(new Timestamp(System.currentTimeMillis()));
        User saved = userRepository.save(user);
        cacheInvalidationService.evictArtistCaches(saved.getId());

        Map<String, Object> profile = new HashMap<>();
        profile.put("id", saved.getId());
        profile.put("firstName", saved.getFirstName());
        profile.put("lastName", saved.getLastName());
        profile.put("stageName", saved.getStageName());
        profile.put("avatar", saved.getAvatar());
        profile.put("bio", saved.getBio());
        profile.put("location", saved.getLocation());
        profile.put("email", saved.getEmail());
        profile.put("role", saved.getRole());
        profile.put("status", saved.getStatus());

        map.put(Constant.RESPONSE_KEY.DATA, profile);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return ResponseEntity.ok(ResponseData.createResponse(map));
    }

}
