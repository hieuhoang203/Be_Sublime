package com.example.be_sublime.repository;

import com.example.be_sublime.entity.RecentSearch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RecentSearchRepository extends JpaRepository<RecentSearch, String> {

    List<RecentSearch> findTop10ByUserIdOrderByCreatedDateDesc(String userId);

    void deleteByUserId(String userId);

}
