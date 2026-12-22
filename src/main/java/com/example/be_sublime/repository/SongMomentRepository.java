package com.example.be_sublime.repository;

import com.example.be_sublime.entity.SongMoment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SongMomentRepository extends JpaRepository<SongMoment, String> {

    List<SongMoment> findBySongIdOrderByTimestampSecondsAsc(String songId);

    void deleteBySongId(String songId);

}
