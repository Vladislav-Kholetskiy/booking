package com.example.hotelbooking.booking.service;

import com.example.hotelbooking.booking.api.dto.CreateUserRequest;
import com.example.hotelbooking.booking.api.dto.UpdateUserRequest;
import com.example.hotelbooking.booking.api.dto.UserResponse;

import java.util.List;

public interface AdminUserService {
    UserResponse create(CreateUserRequest request);
    UserResponse update(Long id, UpdateUserRequest request);
    void delete(Long id);
    UserResponse get(Long id);
    List<UserResponse> list();
}
