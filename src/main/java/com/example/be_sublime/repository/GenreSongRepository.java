package com.example.be_sublime.repository;

import com.example.be_sublime.entity.GenreSong;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface GenreSongRepository extends JpaRepository<GenreSong, String> {
}
