package com.parasparte12.javaproject.controllers;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.parasparte12.javaproject.dto.UserResponse;
import com.parasparte12.javaproject.entity.User;
import com.parasparte12.javaproject.security.AppUserPrincipal;
import com.parasparte12.javaproject.security.CurrentUser;
import com.parasparte12.javaproject.services.UserService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final CurrentUser currentUser;
    private final UserService userService;

    @GetMapping("/login-url")
    public Map<String, String> loginUrl() {
        return Map.of("url", "/oauth2/authorization/github");
    }

    /** Reads the user from the database, so a login session whose user no longer exists gets a 401. */
    @GetMapping("/me")
    public ResponseEntity<UserResponse> me() {
        AppUserPrincipal principal = currentUser.require();
        User user = userService.requiredUser(principal.getUser().getId());
        return ResponseEntity.ok(new UserResponse(
                user.getId(),
                user.getGithubId(),
                user.getGithubUsername(),
                user.getDisplayName(),
                user.getAvatarUrl()));
    }
}