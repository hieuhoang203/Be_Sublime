package com.example.be_sublime.repository;

import com.example.be_sublime.entity.LikedSong;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface LikedSongRepository extends JpaRepository<LikedSong, String> {
}
