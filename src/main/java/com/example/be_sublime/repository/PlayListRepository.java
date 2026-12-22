package com.example.be_sublime.repository;

import com.example.be_sublime.entity.PlayList;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PlayListRepository extends JpaRepository<PlayList, String> {

    List<PlayList> findByUserIdOrderByCreatedDateDesc(String userId);

    List<PlayList> findByMakePublicTrueOrderByCreatedDateDesc();

}
