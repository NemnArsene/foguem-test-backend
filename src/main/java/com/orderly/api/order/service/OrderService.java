package com.orderly.api.order.service;

import com.orderly.api.common.error.ApiException;
import com.orderly.api.common.error.ErrorCode;
import com.orderly.api.common.persistence.PageResponse;
import com.orderly.api.common.security.OrderlyUserPrincipal;
import com.orderly.api.order.dto.CancelOrderRequest;
import com.orderly.api.order.dto.OrderDetailResponse;
import com.orderly.api.order.dto.OrderFilter;
import com.orderly.api.order.dto.OrderSummaryResponse;
import com.orderly.api.order.dto.PlaceOrderItemRequest;
import com.orderly.api.order.dto.PlaceOrderRequest;
import com.orderly.api.order.entity.CancellationReason;
import com.orderly.api.order.entity.Order;
import com.orderly.api.order.entity.OrderItem;
import com.orderly.api.order.entity.OrderStatus;
import com.orderly.api.order.repository.OrderRepository;
import com.orderly.api.order.repository.OrderSpecifications;
import com.orderly.api.product.entity.Product;
import com.orderly.api.product.entity.ProductCategory;
import com.orderly.api.product.repository.ProductRepository;
import com.orderly.api.user.entity.Client;
import com.orderly.api.user.entity.User;
import com.orderly.api.user.entity.UserRole;
import com.orderly.api.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
public class OrderService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("createdAt", "totalAmount", "status", "orderNumber");
    private static final int MAX_PAGE_SIZE = 100;

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final OrderAccessPolicy accessPolicy;

    @Transactional
    public OrderDetailResponse placeOrder(UUID userId, PlaceOrderRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User account not found."));
        if (!(user instanceof Client client)) {
            throw ApiException.forbidden("Only client accounts can place orders.");
        }

        List<PlaceOrderItemRequest> items = request.items();
        ensureNoDuplicateProducts(items);

        List<UUID> sortedProductIds = items.stream()
                .map(PlaceOrderItemRequest::productId)
                .sorted(Comparator.naturalOrder())
                .toList();

        List<Product> lockedProducts = productRepository.findAllByIdInForUpdate(sortedProductIds);
        Map<UUID, Product> productsById = new HashMap<>();
        for (Product product : lockedProducts) {
            productsById.put(product.getId(), product);
        }

        List<String> stockErrors = new ArrayList<>();
        for (PlaceOrderItemRequest itemReq : items) {
            Product product = productsById.get(itemReq.productId());
            if (product == null) {
                throw ApiException.notFound("Product not found: " + itemReq.productId());
            }
            if (product.getStock() < itemReq.quantity()) {
                stockErrors.add(
                        "Insufficient stock for \"%s\": requested %d, available %d"
                                .formatted(product.getName(), itemReq.quantity(), product.getStock()));
            }
        }

        if (!stockErrors.isEmpty()) {
            throw ApiException.conflict(ErrorCode.INSUFFICIENT_STOCK, String.join("; ", stockErrors));
        }

        Order order = new Order();
        order.setOrderNumber(generateOrderNumber());
        order.setClient(client);
        order.setRegion(client.getRegion());
        order.setStatus(OrderStatus.PENDING);

        BigDecimal totalAmount = BigDecimal.ZERO;
        for (PlaceOrderItemRequest itemReq : items) {
            Product product = productsById.get(itemReq.productId());
            product.setStock(product.getStock() - itemReq.quantity());

            BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(itemReq.quantity()));
            OrderItem orderItem = new OrderItem();
            orderItem.setProduct(product);
            orderItem.setProductName(product.getName());
            orderItem.setProductImageUrl(product.getImageUrl());
            orderItem.setProductCategory(
                    product.getCategory() != null ? product.getCategory() : ProductCategory.OTHER);
            orderItem.setUnitPrice(product.getPrice());
            orderItem.setQuantity(itemReq.quantity());
            orderItem.setLineTotal(lineTotal);
            order.addItem(orderItem);

            totalAmount = totalAmount.add(lineTotal);
        }

        order.setTotalAmount(totalAmount);
        Order saved = orderRepository.save(order);
        log.info("Order placed orderNumber={} clientId={} total={}",
                saved.getOrderNumber(), client.getId(), saved.getTotalAmount());
        return OrderDetailResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> listOrders(
            OrderlyUserPrincipal principal,
            OrderFilter rawFilter,
            int page,
            int size,
            String sort) {
        OrderFilter effectiveFilter = enforceOwnership(principal, rawFilter);
        validateFilterRanges(effectiveFilter);
        Pageable pageable = buildPageable(page, size, sort);
        Specification<Order> spec = OrderSpecifications.withFilter(effectiveFilter);
        Page<OrderSummaryResponse> result = orderRepository.findAll(spec, pageable).map(OrderSummaryResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public List<Order> findAllForExport(OrderFilter filter, String sort, int maxRows) {
        validateFilterRanges(filter);
        Specification<Order> spec = OrderSpecifications.withFilter(filter);
        Sort resolvedSort = parseSort(sort);
        Page<Order> page = orderRepository.findAll(spec, PageRequest.of(0, maxRows + 1, resolvedSort));
        if (page.getNumberOfElements() > maxRows) {
            throw ApiException.badRequest(
                    ErrorCode.EXPORT_LIMIT_EXCEEDED,
                    "Export exceeds the maximum allowed rows (" + maxRows + "). Please narrow your filters.");
        }
        return page.getContent();
    }

    @Transactional(readOnly = true)
    public OrderDetailResponse getOrder(OrderlyUserPrincipal principal, UUID orderId) {
        Order order = orderRepository.findByIdWithDetails(orderId)
                .orElseThrow(() -> ApiException.notFound("Order not found."));
        accessPolicy.assertCanView(principal, order);
        return OrderDetailResponse.from(order);
    }

    @Transactional
    public OrderDetailResponse validateOrder(UUID orderId, OrderlyUserPrincipal principal) {
        Order order = orderRepository.findByIdWithItemsForUpdate(orderId)
                .orElseThrow(() -> ApiException.notFound("Order not found."));

        if (order.getStatus() != OrderStatus.PENDING) {
            throw ApiException.conflict(
                    ErrorCode.INVALID_STATUS_TRANSITION,
                    "Only PENDING orders can be validated.");
        }

        order.setStatus(OrderStatus.PAID);
        order.setValidatedAt(Instant.now());
        order.setValidatedBy(principal.getEmail());

        Order saved = orderRepository.save(order);
        log.info("Order validated orderNumber={} by={}", saved.getOrderNumber(), principal.getEmail());
        return OrderDetailResponse.from(saved);
    }

    @Transactional
    public OrderDetailResponse cancelOrder(UUID orderId, CancelOrderRequest request, OrderlyUserPrincipal principal) {
        Order order = orderRepository.findByIdWithItemsForUpdate(orderId)
                .orElseThrow(() -> ApiException.notFound("Order not found."));

        accessPolicy.assertCanCancel(principal, order);

        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw ApiException.conflict(
                    ErrorCode.INVALID_STATUS_TRANSITION,
                    "Order is already cancelled.");
        }

        if (principal.getRole() == UserRole.CLIENT && order.getStatus() != OrderStatus.PENDING) {
            throw ApiException.conflict(
                    ErrorCode.INVALID_STATUS_TRANSITION,
                    "Clients can only cancel orders that are still PENDING.");
        }

        String comment = normalizeOptional(request.comment());
        if (request.reason() == CancellationReason.OTHER && comment == null) {
            throw ApiException.badRequest(
                    ErrorCode.VALIDATION_ERROR,
                    "A comment is required when cancellation reason is OTHER.");
        }

        restoreStock(order);

        order.setStatus(OrderStatus.CANCELLED);
        order.setCancellationReason(request.reason());
        order.setCancellationComment(comment);
        order.setCancelledAt(Instant.now());
        order.setCancelledBy(principal.getEmail());

        Order saved = orderRepository.save(order);
        log.info("Order cancelled orderNumber={} reason={} by={}",
                saved.getOrderNumber(), request.reason(), principal.getEmail());
        return OrderDetailResponse.from(saved);
    }

    private void restoreStock(Order order) {
        List<UUID> sortedProductIds = order.getItems().stream()
                .map(this::resolveProductId)
                .filter(id -> id != null)
                .distinct()
                .sorted(Comparator.naturalOrder())
                .toList();

        if (sortedProductIds.isEmpty()) {
            return;
        }

        List<Product> activeProducts = productRepository.findAllByIdInForUpdate(sortedProductIds);
        Map<UUID, Product> activeById = new HashMap<>();
        for (Product product : activeProducts) {
            activeById.put(product.getId(), product);
        }

        for (OrderItem item : order.getItems()) {
            UUID productId = resolveProductId(item);
            if (productId == null) {
                continue;
            }
            Product activeProduct = activeById.get(productId);
            if (activeProduct != null) {
                activeProduct.setStock(activeProduct.getStock() + item.getQuantity());
            } else {
                productRepository.restoreStockEvenIfDeleted(productId, item.getQuantity());
            }
        }
    }

    private UUID resolveProductId(OrderItem item) {
        if (item.getProductId() != null) {
            return item.getProductId();
        }
        return item.getProduct() != null ? item.getProduct().getId() : null;
    }

    private void ensureNoDuplicateProducts(List<PlaceOrderItemRequest> items) {
        Set<UUID> seen = new HashSet<>();
        for (PlaceOrderItemRequest item : items) {
            if (!seen.add(item.productId())) {
                throw ApiException.badRequest(
                        ErrorCode.VALIDATION_ERROR,
                        "Duplicate product in order items. Please combine quantities for product: " + item.productId());
            }
        }
    }

    private String generateOrderNumber() {
        long seq = orderRepository.nextOrderSequence();
        int year = Year.now(ZoneOffset.UTC).getValue();
        return "ORD-%d-%06d".formatted(year, seq);
    }

    private OrderFilter enforceOwnership(OrderlyUserPrincipal principal, OrderFilter filter) {
        UUID effectiveClientId = principal.getRole() == UserRole.CLIENT ? principal.getId() : filter.clientId();
        return new OrderFilter(
                effectiveClientId,
                filter.status(),
                filter.region(),
                filter.dateFrom(),
                filter.dateTo(),
                filter.minAmount(),
                filter.maxAmount(),
                filter.search());
    }

    private void validateFilterRanges(OrderFilter filter) {
        if (filter.dateFrom() != null && filter.dateTo() != null && filter.dateFrom().isAfter(filter.dateTo())) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_ERROR, "dateFrom cannot be after dateTo.");
        }
        if (filter.minAmount() != null && filter.maxAmount() != null
                && filter.minAmount().compareTo(filter.maxAmount()) > 0) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_ERROR, "minAmount cannot be greater than maxAmount.");
        }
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

    private String normalizeOptional(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
