package com.example.be_sublime.repository;

import com.example.be_sublime.entity.Album;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface AlbumRepository extends JpaRepository<Album, String> {

    List<Album> findByUserIdOrderByCreatedDateDesc(String userId);

    List<Album> findAllByOrderByCreatedDateDesc();

    List<Album> findByStatusOrderByCreatedDateDesc(Byte status);

}
