package com.example.be_sublime.repository;

import com.example.be_sublime.entity.LikedSong;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LikedSongRepository extends JpaRepository<LikedSong, String> {

    List<LikedSong> findByUserIdOrderByCreatedDateDesc(String userId);

    Optional<LikedSong> findByUserIdAndSongId(String userId, String songId);

    boolean existsByUserIdAndSongId(String userId, String songId);

    long countBySongId(String songId);

    long countBySongIdIn(List<String> songIds);

    void deleteBySongId(String songId);

}
