package com.example.be_sublime.repository;

import com.example.be_sublime.entity.PlaylistSong;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PlaylistSongRepository extends JpaRepository<PlaylistSong, String> {

    List<PlaylistSong> findByPlayListIdOrderByCreatedDateAsc(String playListId);

    Optional<PlaylistSong> findByPlayListIdAndSongId(String playListId, String songId);

    boolean existsByPlayListIdAndSongId(String playListId, String songId);

    long countByPlayListId(String playListId);

    void deleteByPlayListId(String playListId);

    void deleteBySongId(String songId);

}
