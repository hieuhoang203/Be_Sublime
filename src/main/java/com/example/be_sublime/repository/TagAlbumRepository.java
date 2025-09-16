package com.example.be_sublime.repository;

import com.example.be_sublime.entity.TagAlbum;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TagAlbumRepository extends JpaRepository<TagAlbum, String> {
}
