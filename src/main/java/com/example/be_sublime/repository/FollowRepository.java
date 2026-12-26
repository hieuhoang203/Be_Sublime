package com.example.be_sublime.repository;

import com.example.be_sublime.entity.Follow;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FollowRepository extends JpaRepository<Follow, String> {

    List<Follow> findByUserIdOrderByCreatedDateDesc(String userId);

    List<Follow> findByIdolId(String idolId);

    Optional<Follow> findByUserIdAndIdolId(String userId, String idolId);

    long countByIdolId(String idolId);

}
