package com.example.be_sublime.repository;

import com.example.be_sublime.entity.TagAlbum;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface TagAlbumRepository extends JpaRepository<TagAlbum, String> {

    List<TagAlbum> findByAlbumId(String albumId);

    void deleteByAlbumId(String albumId);

}
