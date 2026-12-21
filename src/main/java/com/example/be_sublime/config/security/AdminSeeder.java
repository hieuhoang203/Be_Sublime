package com.example.be_sublime.config.security;

import com.example.be_sublime.common.Constant;
import com.example.be_sublime.entity.User;
import com.example.be_sublime.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;

@Slf4j
@Component
@RequiredArgsConstructor
public class AdminSeeder implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        String adminEmail = "admin@sublime.com";
        if (!userRepository.existsByEmailIgnoreCase(adminEmail)) {
            User admin = User.builder()
                    .firstName("System")
                    .lastName("Admin")
                    .email(adminEmail)
                    .password(passwordEncoder.encode("Admin@123"))
                    .role(Constant.Role.ADMIN.name())
                    .status(Constant.StatusUser.ACTIVE)
                    .createdBy("SYSTEM")
                    .createdDate(new Timestamp(System.currentTimeMillis()))
                    .build();
            userRepository.save(admin);
            log.info("Seeded default admin account: {} (password: Admin@123)", adminEmail);
        }
    }
}
