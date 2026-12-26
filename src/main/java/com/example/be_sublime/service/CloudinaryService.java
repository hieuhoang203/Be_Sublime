package com.example.be_sublime.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class CloudinaryService {

    private final Cloudinary cloudinary;

    @Value("${cloudinary.cloud-name}")
    private String cloudName;

    @Value("${cloudinary.api-key}")
    private String apiKey;

    @Value("${cloudinary.api-secret}")
    private String apiSecret;

    /**
     * Generates a short-lived signed upload payload mapped to exact Cloudinary folders:
     * - "song" / "audio"           -> folder "songs"     (resource_type = "video")
     * - "song-avatar" / "avt-songs"-> folder "avt-songs" (resource_type = "image")
     * - "user-avatar" / "avt-users"-> folder "avt-users" (resource_type = "image")
     */
    public Map<Object, Object> generateUploadSignature(String mediaType) {
        Map<Object, Object> responseMap = new HashMap<>();

        String type = mediaType != null ? mediaType.trim().toLowerCase() : "";
        String resourceType;
        String folder;

        switch (type) {
            case "song", "audio" -> {
                resourceType = "video"; // Cloudinary stores MP3/WAV under "video"
                folder = "songs";
            }
            case "song-avatar", "avt-songs" -> {
                resourceType = "image";
                folder = "avt-songs";
            }
            case "album-avatar", "avt-albums" -> {
                resourceType = "image";
                folder = "avt-albums";
            }
            case "playlist-avatar", "avt-playlists" -> {
                resourceType = "image";
                folder = "avt-playlists";
            }
            case "user-avatar", "avt-users", "image" -> {
                resourceType = "image";
                folder = "avt-users";
            }
            default -> {
                responseMap.put(
                        Constant.RESPONSE_KEY.RESULT,
                        Result.formError("ERR400", "Invalid mediaType. Supported values: 'song', 'song-avatar', 'album-avatar', 'playlist-avatar', 'user-avatar'.")
                );
                return responseMap;
            }
        }

        long timestamp = System.currentTimeMillis() / 1000L;

        Map<String, Object> paramsToSign = new HashMap<>();
        paramsToSign.put("folder", folder);
        paramsToSign.put("timestamp", timestamp);

        String signature = cloudinary.apiSignRequest(paramsToSign, apiSecret);

        Map<String, Object> data = new HashMap<>();
        data.put("cloudName", cloudName);
        data.put("apiKey", apiKey);
        data.put("timestamp", timestamp);
        data.put("signature", signature);
        data.put("folder", folder);
        data.put("resourceType", resourceType);
        data.put("uploadUrl", "https://api.cloudinary.com/v1_1/" + cloudName + "/" + resourceType + "/upload");

        responseMap.put(Constant.RESPONSE_KEY.DATA, data);
        responseMap.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return responseMap;
    }

    /**
     * Deletes an uploaded asset from Cloudinary by its publicId.
     */
    public Map<Object, Object> deleteAsset(String publicId, String mediaType) {
        Map<Object, Object> responseMap = new HashMap<>();
        if (publicId == null || publicId.trim().isEmpty()) {
            responseMap.put(
                    Constant.RESPONSE_KEY.RESULT,
                    Result.formError("ERR400", "publicId cannot be blank.")
            );
            return responseMap;
        }

        try {
            String type = mediaType != null ? mediaType.trim().toLowerCase() : "";
            String resourceType = ("audio".equals(type) || "song".equals(type)) ? "video" : "image";
            Map<?, ?> destroyResult = cloudinary.uploader().destroy(
                    publicId.trim(),
                    ObjectUtils.asMap("resource_type", resourceType)
            );
            responseMap.put(Constant.RESPONSE_KEY.DATA, destroyResult);
            responseMap.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        } catch (Exception e) {
            log.error("Failed to delete Cloudinary asset {}: {}", publicId, e.getMessage(), e);
            responseMap.put(
                    Constant.RESPONSE_KEY.RESULT,
                    Result.formError("ERR500", "Failed to delete media asset.")
            );
        }
        return responseMap;
    }

}
