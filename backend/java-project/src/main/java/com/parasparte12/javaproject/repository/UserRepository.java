package com.parasparte12.javaproject.repository;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.parasparte12.javaproject.entity.User;



public interface UserRepository extends JpaRepository<User,UUID> {
    Optional<User> findByGithubId(Long githubId);

}
