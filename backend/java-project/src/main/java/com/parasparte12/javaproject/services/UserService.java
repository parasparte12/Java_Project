package com.parasparte12.javaproject.services;

import java.util.UUID;

import org.springframework.security.crypto.encrypt.TextEncryptor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.parasparte12.javaproject.entity.User;
import com.parasparte12.javaproject.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service 
@RequiredArgsConstructor
public class UserService {
    public final UserRepository userRepository;
    public final TextEncryptor tokenEncryptor;
    @Transactional(readOnly=true)   
    public User requiredUser(UUID id){
        return userRepository.findById(id).orElseThrow(()->new RuntimeException("User not found"));
    }
    public String decryptAccessToken(User user){
        return tokenEncryptor.decrypt(user.getAccessToken());

    }
    private static Long toLong(Object value){
        if(value instanceof Number number){
            return number.longValue();

        }
        return Long.parseLong(value.toString());
    }
    
    
}
