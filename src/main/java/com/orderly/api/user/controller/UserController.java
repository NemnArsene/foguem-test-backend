package com.orderly.api.user.controller;

import com.orderly.api.common.persistence.PageResponse;
import com.orderly.api.common.security.OrderlyUserPrincipal;
import com.orderly.api.user.dto.AuthorizationResponse;
import com.orderly.api.user.dto.UpdateUserRequest;
import com.orderly.api.user.dto.UserDetailResponse;
import com.orderly.api.user.dto.UserSummaryResponse;
import com.orderly.api.user.entity.UserRole;
import com.orderly.api.user.service.UserAuthorizationService;
import com.orderly.api.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "Users", description = "Admin user and authorization management")
public class UserController {

    private final UserService userService;
    private final UserAuthorizationService userAuthorizationService;

    @GetMapping
    @PreAuthorize("hasRole('ADMIN') and hasAuthority('USER:VIEW')")
    @Operation(summary = "List users with pagination and search (ADMIN)")
    public ResponseEntity<PageResponse<UserSummaryResponse>> listUsers(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UserRole role,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        return ResponseEntity.ok(userService.listUsers(search, role, page, size, sort));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') and hasAuthority('USER:VIEW')")
    @Operation(summary = "Get user details and assigned authorizations (ADMIN)")
    public ResponseEntity<UserDetailResponse> getUser(@PathVariable UUID id) {
        return ResponseEntity.ok(userService.getUser(id));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') and hasAuthority('USER:UPDATE')")
    @Operation(summary = "Update user profile, status and authorizations (ADMIN)")
    public ResponseEntity<UserDetailResponse> updateUser(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserRequest request,
            @AuthenticationPrincipal OrderlyUserPrincipal principal
    ) {
        return ResponseEntity.ok(userService.updateUser(id, request, principal.getId()));
    }

    @GetMapping("/authorizations")
    @PreAuthorize("hasRole('ADMIN') and hasAuthority('USER:VIEW')")
    @Operation(summary = "List all available authorizations (ADMIN)")
    public ResponseEntity<List<AuthorizationResponse>> listAuthorizations() {
        return ResponseEntity.ok(userAuthorizationService.listCatalogAuthorizations());
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('USER:DELETE')")
    @Operation(summary = "Soft-delete a user account (ADMIN)")
    public ResponseEntity<Void> deleteUser(
            @PathVariable UUID id,
            @AuthenticationPrincipal OrderlyUserPrincipal principal
    ) {
        userService.deleteUser(id, principal.getId());
        return ResponseEntity.noContent().build();
    }
}
