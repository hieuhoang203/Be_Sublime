package com.example.be_sublime.repository;

import com.example.be_sublime.entity.Own;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OwnRepository extends JpaRepository<Own, String> {

    List<Own> findByUserId(String userId);

    List<Own> findByUserIdAndStatus(String userId, Byte status);

    List<Own> findBySongId(String songId);

    List<Own> findBySongIdOrderByCreatedDateAsc(String songId);

    List<Own> findBySongIdAndStatusOrderByCreatedDateAsc(String songId, Byte status);

    Optional<Own> findBySongIdAndUserId(String songId, String userId);

    void deleteBySongId(String songId);

}
