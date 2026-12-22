package com.parasparte12.javaproject.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.encrypt.TextEncryptor;

import com.parasparte12.javaproject.entity.User;
import com.parasparte12.javaproject.exceptions.UnauthorizedException;
import com.parasparte12.javaproject.repository.UserRepository;

class UserServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final UserService service = new UserService(users, mock(TextEncryptor.class));

    @Test
    void existingUserIsReturned() {
        UUID id = UUID.randomUUID();
        User user = new User();
        when(users.findById(id)).thenReturn(Optional.of(user));

        assertSame(user, service.requiredUser(id));
    }

    @Test
    void userMissingFromTheDatabaseIsUnauthorizedNotAServerError() {
        UUID id = UUID.randomUUID();
        when(users.findById(id)).thenReturn(Optional.empty());

        UnauthorizedException error = assertThrows(UnauthorizedException.class, () -> service.requiredUser(id));

        assertEquals("Your account was not found. Please sign in again.", error.getMessage());
    }
}
