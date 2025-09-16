package com.example.be_sublime.repository;

import com.example.be_sublime.entity.TagPlayList;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TagPlayListRepository extends JpaRepository<TagPlayList, String> {
}
