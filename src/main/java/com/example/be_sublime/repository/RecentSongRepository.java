package com.example.be_sublime.repository;

import com.example.be_sublime.entity.RecentSong;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RecentSongRepository extends JpaRepository<RecentSong, String> {

    List<RecentSong> findTop20ByUserIdOrderByCreatedDateDesc(String userId);

    List<RecentSong> findByUserIdOrderByCreatedDateDesc(String userId);

    List<RecentSong> findBySongIdIn(List<String> songIds);

    long countBySongId(String songId);

    void deleteBySongId(String songId);

}
