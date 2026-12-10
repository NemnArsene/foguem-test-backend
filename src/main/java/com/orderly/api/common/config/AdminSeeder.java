package com.orderly.api.common.config;

import com.orderly.api.user.entity.Admin;
import com.orderly.api.user.repository.UserRepository;
import java.util.Locale;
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
public class AdminSeeder implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties appProperties;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String adminEmail = appProperties.admin().email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(adminEmail)) {
            return;
        }

        Admin admin = new Admin();
        admin.setEmail(adminEmail);
        admin.setPasswordHash(passwordEncoder.encode(appProperties.admin().password()));
        admin.setFirstName("System");
        admin.setLastName("Administrator");
        admin.setEnabled(true);

        userRepository.save(admin);
        log.info("Default admin account seeded email={}", adminEmail);
    }
}
