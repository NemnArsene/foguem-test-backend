package com.orderly.api.user.service;

import com.orderly.api.common.error.ApiException;
import com.orderly.api.common.error.ErrorCode;
import com.orderly.api.common.persistence.PageResponse;
import com.orderly.api.user.dto.UpdateUserRequest;
import com.orderly.api.user.dto.UserDetailResponse;
import com.orderly.api.user.dto.UserSummaryResponse;
import com.orderly.api.user.entity.Client;
import com.orderly.api.user.entity.User;
import com.orderly.api.user.entity.UserRole;
import com.orderly.api.user.repository.UserRepository;
import com.orderly.api.user.repository.UserSpecifications;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("email", "firstName", "lastName", "createdAt");
    private static final int MAX_PAGE_SIZE = 100;

    private final UserRepository userRepository;
    private final UserAuthorizationService userAuthorizationService;

    @Transactional(readOnly = true)
    public PageResponse<UserSummaryResponse> listUsers(String search, UserRole role, int page, int size, String sort) {
        Pageable pageable = buildPageable(page, size, sort);
        Specification<User> spec = UserSpecifications.withFilters(search, role);
        Page<UserSummaryResponse> result = userRepository.findAll(spec, pageable).map(UserSummaryResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public List<User> findAllForExport(String search, UserRole role, String sort, int maxRows) {
        Specification<User> spec = UserSpecifications.withFilters(search, role);
        Page<User> page = userRepository.findAll(spec, PageRequest.of(0, maxRows + 1, parseSort(sort)));
        if (page.getNumberOfElements() > maxRows) {
            throw ApiException.badRequest(
                    ErrorCode.EXPORT_LIMIT_EXCEEDED,
                    "Export exceeds the maximum allowed rows (" + maxRows + "). Please narrow your filters."
            );
        }
        return page.getContent();
    }

    @Transactional(readOnly = true)
    public UserDetailResponse getUser(UUID id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("User account not found."));
        return UserDetailResponse.from(user, userAuthorizationService.getUserAuthorizations(user));
    }

    @Transactional
    public UserDetailResponse updateUser(UUID targetUserId, UpdateUserRequest request, UUID currentUserId) {
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> ApiException.notFound("User account not found."));

        if (targetUserId.equals(currentUserId) && Boolean.FALSE.equals(request.enabled())) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_ERROR, "You cannot disable your own account.");
        }

        user.setFirstName(request.firstName().trim());
        user.setLastName(request.lastName().trim());
        user.setEnabled(Boolean.TRUE.equals(request.enabled()));

        if (user instanceof Client client) {
            client.setPhone(normalizeOptional(request.phone()));
            if (request.region() != null) {
                client.setRegion(request.region());
            }
        }

        User saved = userRepository.save(user);
        if (request.authorizationCodes() != null) {
            userAuthorizationService.updateUserAuthorizations(saved, request.authorizationCodes());
        }

        log.info("User updated targetUserId={} byAdminId={}", targetUserId, currentUserId);
        return UserDetailResponse.from(saved, userAuthorizationService.getUserAuthorizations(saved));
    }

    private String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @Transactional
    public void deleteUser(UUID targetUserId, UUID currentUserId) {
        if (targetUserId.equals(currentUserId)) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_ERROR, "You cannot delete your own account.");
        }
        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> ApiException.notFound("User account not found."));
        user.setEnabled(false);
        userRepository.delete(user);
        log.info("User soft-deleted targetUserId={} byAdminId={}", targetUserId, currentUserId);
    }

    private Pageable buildPageable(int page, int size, String sort) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return PageRequest.of(safePage, safeSize, parseSort(sort));
    }

    private Sort parseSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "createdAt");
        }
        String[] parts = sort.split(",");
        String field = parts[0].trim();
        if (!ALLOWED_SORT_FIELDS.contains(field)) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_ERROR, "Unsupported sort field: " + field);
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length > 1 && "desc".equalsIgnoreCase(parts[1].trim())) {
            direction = Sort.Direction.DESC;
        }
        return Sort.by(direction, field);
    }
}
