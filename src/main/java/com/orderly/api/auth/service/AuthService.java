package com.orderly.api.auth.service;

import com.orderly.api.auth.dto.AuthResponse;
import com.orderly.api.auth.dto.LoginRequest;
import com.orderly.api.auth.dto.RegisterRequest;
import com.orderly.api.auth.dto.UserProfileResponse;
import com.orderly.api.common.error.ApiException;
import com.orderly.api.common.error.ErrorCode;
import com.orderly.api.user.entity.Client;
import com.orderly.api.user.entity.User;
import com.orderly.api.user.repository.UserRepository;
import com.orderly.api.user.service.UserAuthorizationService;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final UserAuthorizationService userAuthorizationService;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw ApiException.conflict(ErrorCode.EMAIL_ALREADY_USED, "This email address is already registered.");
        }

        Client client = new Client();
        client.setEmail(normalizedEmail);
        client.setPasswordHash(passwordEncoder.encode(request.password()));
        client.setFirstName(request.firstName().trim());
        client.setLastName(request.lastName().trim());
        client.setPhone(normalizeOptional(request.phone()));
        client.setRegion(request.region());
        client.setEnabled(true);

        User saved = userRepository.save(client);
        log.info("Client registered userId={} region={}", saved.getId(), client.getRegion());

        JwtService.TokenResult tokenResult = jwtService.generateToken(saved);
        List<String> permissions = userAuthorizationService.resolveEffectiveCodeList(saved);
        return new AuthResponse(tokenResult.token(), tokenResult.expiresAt(), UserProfileResponse.from(saved, permissions));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password."));

        if (!user.isEnabled() || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw ApiException.unauthorized("Invalid email or password.");
        }

        JwtService.TokenResult tokenResult = jwtService.generateToken(user);
        log.info("User logged in userId={} role={}", user.getId(), user.getRole());
        List<String> permissions = userAuthorizationService.resolveEffectiveCodeList(user);
        return new AuthResponse(tokenResult.token(), tokenResult.expiresAt(), UserProfileResponse.from(user, permissions));
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User account not found."));
        List<String> permissions = userAuthorizationService.resolveEffectiveCodeList(user);
        return UserProfileResponse.from(user, permissions);
    }

    private String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
