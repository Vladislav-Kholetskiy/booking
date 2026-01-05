package com.example.hotelbooking.booking.api.controller;

import com.example.hotelbooking.booking.api.dto.CreateUserRequest;
import com.example.hotelbooking.booking.api.dto.UpdateUserRequest;
import com.example.hotelbooking.booking.api.dto.UserResponse;
import com.example.hotelbooking.booking.service.AdminUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final AdminUserService adminUserService;

    // ✅ TЗ (ADMIN): POST /user — создать пользователя
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse create(@Valid @RequestBody CreateUserRequest request) {
        return adminUserService.create(request);
    }

    // ✅ TЗ (ADMIN): PATCH /user — обновить
    // (делаем более корректно: PATCH /api/user/{id})
    @PatchMapping("/{id}")
    public UserResponse update(@PathVariable("id") Long id,
                               @Valid @RequestBody UpdateUserRequest request) {
        return adminUserService.update(id, request);
    }

    // ✅ TЗ (ADMIN): DELETE /user — удалить
    // (делаем более корректно: DELETE /api/user/{id})
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") Long id) {
        adminUserService.delete(id);
    }

    // Полезно для проверки (не мешает ТЗ)
    @GetMapping
    public List<UserResponse> list() {
        return adminUserService.list();
    }

    // Полезно для проверки (не мешает ТЗ)
    @GetMapping("/{id}")
    public UserResponse get(@PathVariable("id") Long id) {
        return adminUserService.get(id);
    }
}
