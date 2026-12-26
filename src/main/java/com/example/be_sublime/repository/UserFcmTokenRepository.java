package com.example.be_sublime.repository;

import com.example.be_sublime.entity.UserFcmToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserFcmTokenRepository extends JpaRepository<UserFcmToken, String> {

    List<UserFcmToken> findByUserId(String userId);

    Optional<UserFcmToken> findByToken(String token);

    void deleteByToken(String token);

    void deleteByUserId(String userId);

}
