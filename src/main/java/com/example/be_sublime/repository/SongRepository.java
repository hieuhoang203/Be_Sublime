package com.example.be_sublime.repository;

import com.example.be_sublime.entity.Song;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SongRepository extends JpaRepository<Song, String> {

    List<Song> findAllByOrderByCreatedDateDesc();

    List<Song> findByStatusOrderByCreatedDateDesc(Byte status);

    List<Song> findByAlbumIdOrderByCreatedDateDesc(String albumId);

}
