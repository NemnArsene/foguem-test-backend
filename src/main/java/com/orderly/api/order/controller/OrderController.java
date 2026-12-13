package com.orderly.api.order.controller;

import com.orderly.api.common.persistence.PageResponse;
import com.orderly.api.common.security.OrderlyUserPrincipal;
import com.orderly.api.order.dto.CancelOrderRequest;
import com.orderly.api.order.dto.OrderDetailResponse;
import com.orderly.api.order.dto.OrderFilter;
import com.orderly.api.order.dto.OrderSummaryResponse;
import com.orderly.api.order.dto.PlaceOrderRequest;
import com.orderly.api.order.entity.OrderStatus;
import com.orderly.api.order.service.OrderService;
import com.orderly.api.user.entity.Region;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/orders")
@RequiredArgsConstructor
@Tag(name = "Orders", description = "Order placement, status transitions and tracking")
public class OrderController {

    private final OrderService orderService;

    @PostMapping
    @PreAuthorize("hasAuthority('ORDER:CREATE')")
    @Operation(summary = "Place a new order (CLIENT)")
    public ResponseEntity<OrderDetailResponse> placeOrder(
            @AuthenticationPrincipal OrderlyUserPrincipal principal,
            @Valid @RequestBody PlaceOrderRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.placeOrder(principal.getId(), request));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORDER:VIEW')")
    @Operation(summary = "List orders (CLIENT sees own orders; ADMIN sees all)")
    public ResponseEntity<PageResponse<OrderSummaryResponse>> listOrders(
            @AuthenticationPrincipal OrderlyUserPrincipal principal,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Region region,
            @RequestParam(required = false) Instant dateFrom,
            @RequestParam(required = false) Instant dateTo,
            @RequestParam(required = false) @DecimalMin("0.00") BigDecimal minAmount,
            @RequestParam(required = false) @DecimalMin("0.00") BigDecimal maxAmount,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        OrderStatus parsedStatus = status != null ? OrderStatus.fromCode(status) : null;
        OrderFilter filter = new OrderFilter(null, parsedStatus, region, dateFrom, dateTo, minAmount, maxAmount, search);
        return ResponseEntity.ok(orderService.listOrders(principal, filter, page, size, sort));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('ORDER:VIEW')")
    @Operation(summary = "Get order details (owner or ADMIN)")
    public ResponseEntity<OrderDetailResponse> getOrder(
            @AuthenticationPrincipal OrderlyUserPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(orderService.getOrder(principal, id));
    }

    @PatchMapping("/{id}/validate")
    @PreAuthorize("hasRole('ADMIN') and hasAuthority('ORDER:UPDATE')")
    @Operation(summary = "Validate a PENDING order and mark it as PAID (ADMIN)")
    public ResponseEntity<OrderDetailResponse> validateOrder(
            @AuthenticationPrincipal OrderlyUserPrincipal principal,
            @PathVariable UUID id
    ) {
        return ResponseEntity.ok(orderService.validateOrder(id, principal));
    }

    @PatchMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('ORDER:UPDATE')")
    @Operation(summary = "Cancel an order and restore product stock")
    public ResponseEntity<OrderDetailResponse> cancelOrder(
            @AuthenticationPrincipal OrderlyUserPrincipal principal,
            @PathVariable UUID id,
            @Valid @RequestBody CancelOrderRequest request
    ) {
        return ResponseEntity.ok(orderService.cancelOrder(id, request, principal));
    }
}
