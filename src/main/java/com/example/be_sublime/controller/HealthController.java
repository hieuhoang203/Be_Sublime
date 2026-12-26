package com.example.be_sublime.controller;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.ResponseData;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.config.redis.RedisService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class HealthController {

    private final RedisService redisService;

    @GetMapping("/api/health")
    public ResponseEntity<Map<String, Object>> health() {
        Map<String, Object> body = new HashMap<>();
        body.put("status", "UP");
        body.put("service", "Be_Sublime");
        body.put("timestamp", Instant.now().toString());
        body.put("redis", redisService.getHealthAndStats());
        return ResponseEntity.ok(body);
    }

    @GetMapping("/api/admin/cache/stats")
    public ResponseEntity<ResponseData<Object>> cacheStats() {
        Map<Object, Object> map = new HashMap<>();
        map.put(Constant.RESPONSE_KEY.DATA, redisService.getHealthAndStats());
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return ResponseEntity.ok(ResponseData.createResponse(map));
    }

    @PostMapping("/api/admin/cache/clear")
    public ResponseEntity<ResponseData<Object>> clearCache() {
        long cleared = redisService.clearAllCaches();
        Map<Object, Object> map = new HashMap<>();
        map.put(Constant.RESPONSE_KEY.DATA, Map.of("clearedKeys", cleared));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return ResponseEntity.ok(ResponseData.createResponse(map));
    }

}
