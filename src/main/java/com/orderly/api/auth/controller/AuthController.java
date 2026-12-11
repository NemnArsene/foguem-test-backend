package com.orderly.api.auth.controller;

import com.orderly.api.auth.dto.AuthResponse;
import com.orderly.api.auth.dto.LoginRequest;
import com.orderly.api.auth.dto.RegisterRequest;
import com.orderly.api.auth.dto.UserProfileResponse;
import com.orderly.api.auth.service.AuthService;
import com.orderly.api.common.security.OrderlyUserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Registration, login and current user profile")
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    @Operation(summary = "Register a new client account")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate user and issue JWT")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('USER:VIEW')")
    @Operation(summary = "Get current authenticated user profile")
    public ResponseEntity<UserProfileResponse> me(@AuthenticationPrincipal OrderlyUserPrincipal principal) {
        return ResponseEntity.ok(authService.getProfile(principal.getId()));
    }
}
