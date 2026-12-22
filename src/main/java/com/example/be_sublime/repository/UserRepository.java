package com.example.be_sublime.repository;

import com.example.be_sublime.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, String> {

    @Query(value = "SELECT email FROM tbl_user", nativeQuery = true)
    List<String> findAllEmail();

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<User> findAllByOrderByCreatedDateDesc();

    List<User> findByRoleIgnoreCaseOrderByCreatedDateDesc(String role);

}
