package com.example.be_sublime.repository;

import com.example.be_sublime.entity.GenreAlbum;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface GenreAlbumRepository extends JpaRepository<GenreAlbum, String> {

    List<GenreAlbum> findByAlbumId(String albumId);

    void deleteByAlbumId(String albumId);

    void deleteByGenreId(String genreId);

}
