package com.parasparte12.javaproject.dto;

public record UserResponse(
    java.util.UUID id,
    Long githubId,
    String githubUsername,
    String displayName,
    String avatarUrl
) {
}