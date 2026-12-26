package com.example.be_sublime.repository;

import com.example.be_sublime.entity.GenreSong;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface GenreSongRepository extends JpaRepository<GenreSong, String> {

    List<GenreSong> findBySongId(String songId);

    List<GenreSong> findByGenreId(String genreId);

    long countByGenreId(String genreId);

    void deleteBySongId(String songId);

    void deleteByGenreId(String genreId);

}
