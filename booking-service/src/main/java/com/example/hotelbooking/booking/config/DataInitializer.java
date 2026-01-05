package com.example.hotelbooking.booking.config;

import com.example.hotelbooking.booking.entity.Role;
import com.example.hotelbooking.booking.entity.User;
import com.example.hotelbooking.booking.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        ensureAdmin("admin", "admin");
    }

    private void ensureAdmin(String username, String rawPassword) {
        boolean exists = userRepository.findByUsername(username).isPresent();
        if (exists) {
            log.info("init: admin user already exists: {}", username);
            return;
        }

        User admin = User.builder()
                .username(username)
                .password(passwordEncoder.encode(rawPassword))
                .role(Role.ADMIN)
                .build();

        userRepository.save(admin);
        log.info("init: admin user created: username='{}' password='{}' role=ADMIN", username, rawPassword);
    }
}
