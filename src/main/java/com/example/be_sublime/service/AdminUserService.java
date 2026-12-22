package com.example.be_sublime.service;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.common.Message;
import com.example.be_sublime.common.Result;
import com.example.be_sublime.config.email.ResendMailService;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.OwnRepository;
import com.example.be_sublime.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final UserRepository userRepository;
    private final OwnRepository ownRepository;
    private final ResendMailService resendMailService;

    private Map<String, Object> toSafeDto(User user) {
        Map<String, Object> dto = new HashMap<>();
        dto.put("id", user.getId());
        dto.put("firstName", user.getFirstName());
        dto.put("lastName", user.getLastName());
        dto.put("stageName", user.getStageName());
        dto.put("bio", user.getBio());
        dto.put("location", user.getLocation());
        dto.put("email", user.getEmail());
        dto.put("role", user.getRole());
        dto.put("status", user.getStatus());
        dto.put("createdDate", user.getCreatedDate());
        dto.put("updatedDate", user.getUpdatedDate());
        if (Constant.Role.ARTIST.name().equalsIgnoreCase(user.getRole())) {
            dto.put("totalSongs", ownRepository.findByUserId(user.getId()).size());
        }
        return dto;
    }

    public Map<Object, Object> getUsers(String role, Byte status) {
        Map<Object, Object> map = new HashMap<>();
        List<User> users = (role != null && !role.isBlank())
                ? userRepository.findByRoleIgnoreCaseOrderByCreatedDateDesc(role.trim())
                : userRepository.findAllByOrderByCreatedDateDesc();

        if (status != null) {
            users = users.stream()
                    .filter(u -> Objects.equals(u.getStatus(), status))
                    .toList();
        }

        List<Map<String, Object>> result = users.stream().map(this::toSafeDto).toList();
        map.put(Constant.RESPONSE_KEY.DATA, result);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    public Map<Object, Object> updateUserStatus(String id, Byte status, String adminEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findById(id);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }

        User user = userOpt.get();
        if (user.getEmail().equalsIgnoreCase(adminEmail)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.UNABLE_TO_UPDATE_USER_STATUS.getCode(), "You cannot change your own account status."));
            return map;
        }

        if (!Objects.equals(status, Constant.StatusUser.PENDING)
                && !Objects.equals(status, Constant.StatusUser.ACTIVE)
                && !Objects.equals(status, Constant.StatusUser.INACTIVE)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.UNABLE_TO_UPDATE_USER_STATUS.getCode(), "Invalid status value (0=Pending, 1=Active, 2=Inactive)."));
            return map;
        }

        user.setStatus(status);
        user.setUpdatedBy(adminEmail);
        user.setUpdatedDate(new Timestamp(System.currentTimeMillis()));
        User saved = userRepository.save(user);

        if (Constant.Role.ARTIST.name().equalsIgnoreCase(saved.getRole())
                && (Objects.equals(status, Constant.StatusUser.ACTIVE) || Objects.equals(status, Constant.StatusUser.INACTIVE))) {
            String artistName = saved.getStageName() != null && !saved.getStageName().isBlank()
                    ? saved.getStageName()
                    : (saved.getFirstName() + " " + saved.getLastName()).trim();
            resendMailService.sendArtistStatus(saved.getEmail(), artistName, Objects.equals(status, Constant.StatusUser.ACTIVE));
        }

        map.put(Constant.RESPONSE_KEY.DATA, toSafeDto(saved));
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

    public Map<Object, Object> deleteUser(String id, String adminEmail) {
        Map<Object, Object> map = new HashMap<>();
        Optional<User> userOpt = userRepository.findById(id);
        if (userOpt.isEmpty()) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.ACCOUNT_NOT_EXISTS.getCode(), Message.ACCOUNT_NOT_EXISTS.getMessage()));
            return map;
        }
        if (userOpt.get().getEmail().equalsIgnoreCase(adminEmail)) {
            map.put(Constant.RESPONSE_KEY.RESULT, Result.formError(Message.INVALID_PERMISSION.getCode(), "You cannot delete your own admin account."));
            return map;
        }

        userRepository.deleteById(id);
        map.put(Constant.RESPONSE_KEY.DATA, id);
        map.put(Constant.RESPONSE_KEY.RESULT, Result.OK());
        return map;
    }

}
