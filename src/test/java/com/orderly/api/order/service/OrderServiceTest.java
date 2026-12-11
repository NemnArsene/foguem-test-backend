package com.orderly.api.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.orderly.api.common.error.ApiException;
import com.orderly.api.common.error.ErrorCode;
import com.orderly.api.common.security.OrderlyUserPrincipal;
import com.orderly.api.order.dto.CancelOrderRequest;
import com.orderly.api.order.dto.OrderDetailResponse;
import com.orderly.api.order.dto.PlaceOrderItemRequest;
import com.orderly.api.order.dto.PlaceOrderRequest;
import com.orderly.api.order.entity.CancellationReason;
import com.orderly.api.order.entity.Order;
import com.orderly.api.order.entity.OrderItem;
import com.orderly.api.order.entity.OrderStatus;
import com.orderly.api.order.repository.OrderRepository;
import com.orderly.api.product.entity.Product;
import com.orderly.api.product.repository.ProductRepository;
import com.orderly.api.user.entity.Admin;
import com.orderly.api.user.entity.Client;
import com.orderly.api.user.entity.Region;
import com.orderly.api.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private UserRepository userRepository;

    private OrderAccessPolicy accessPolicy;
    private OrderService orderService;

    private Client client;
    private Client otherClient;
    private Admin admin;

    @BeforeEach
    void setUp() {
        accessPolicy = new OrderAccessPolicy();
        orderService = new OrderService(orderRepository, productRepository, userRepository, accessPolicy);

        client = new Client();
        client.setId(UUID.randomUUID());
        client.setEmail("client@orderly.local");
        client.setFirstName("Jane");
        client.setLastName("Doe");
        client.setPasswordHash("hashed");
        client.setRegion(Region.LITTORAL);
        client.setEnabled(true);

        otherClient = new Client();
        otherClient.setId(UUID.randomUUID());
        otherClient.setEmail("other@orderly.local");
        otherClient.setFirstName("John");
        otherClient.setLastName("Smith");
        otherClient.setPasswordHash("hashed");
        otherClient.setRegion(Region.CENTRE);
        otherClient.setEnabled(true);

        admin = new Admin();
        admin.setId(UUID.randomUUID());
        admin.setEmail("admin@orderly.local");
        admin.setFirstName("System");
        admin.setLastName("Admin");
        admin.setPasswordHash("hashed");
        admin.setEnabled(true);
    }

    @Test
    void placeOrderDecrementsStockAndCalculatesServerTotal() {
        Product laptop = product("Laptop X", "150000.00", 5);
        Product mouse = product("Mouse Pro", "12500.00", 10);

        when(userRepository.findById(client.getId())).thenReturn(Optional.of(client));
        when(productRepository.findAllByIdInForUpdate(anyList())).thenReturn(List.of(laptop, mouse));
        when(orderRepository.nextOrderSequence()).thenReturn(42L);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(UUID.randomUUID());
            return o;
        });

        PlaceOrderRequest request = new PlaceOrderRequest(List.of(
                new PlaceOrderItemRequest(laptop.getId(), 2),
                new PlaceOrderItemRequest(mouse.getId(), 3)
        ));

        OrderDetailResponse response = orderService.placeOrder(client.getId(), request);

        assertThat(laptop.getStock()).isEqualTo(3);
        assertThat(mouse.getStock()).isEqualTo(7);
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.statusLabel()).isEqualTo("PENDING");
        assertThat(response.totalAmount()).isEqualByComparingTo("337500.00");
        assertThat(response.region()).isEqualTo(Region.LITTORAL);
        assertThat(response.orderNumber()).endsWith("-000042");
        assertThat(response.items()).hasSize(2);
    }

    @Test
    void placeOrderFailsWhenStockIsInsufficientWithoutModifyingAnyStock() {
        Product laptop = product("Laptop X", "150000.00", 2);
        Product keyboard = product("Keyboard K", "25000.00", 1);

        when(userRepository.findById(client.getId())).thenReturn(Optional.of(client));
        when(productRepository.findAllByIdInForUpdate(anyList())).thenReturn(List.of(laptop, keyboard));

        PlaceOrderRequest request = new PlaceOrderRequest(List.of(
                new PlaceOrderItemRequest(laptop.getId(), 5),
                new PlaceOrderItemRequest(keyboard.getId(), 3)
        ));

        assertThatThrownBy(() -> orderService.placeOrder(client.getId(), request))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getCode()).isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
                    assertThat(apiEx.getMessage())
                            .contains("Insufficient stock for \"Laptop X\": requested 5, available 2")
                            .contains("Insufficient stock for \"Keyboard K\": requested 3, available 1");
                });

        assertThat(laptop.getStock()).isEqualTo(2);
        assertThat(keyboard.getStock()).isEqualTo(1);
        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrderRejectsDuplicateProducts() {
        UUID productId = UUID.randomUUID();
        when(userRepository.findById(client.getId())).thenReturn(Optional.of(client));

        PlaceOrderRequest request = new PlaceOrderRequest(List.of(
                new PlaceOrderItemRequest(productId, 1),
                new PlaceOrderItemRequest(productId, 2)
        ));

        assertThatThrownBy(() -> orderService.placeOrder(client.getId(), request))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    }

    @Test
    void cancelOrderRestoresStockAndRecordsReason() {
        Product laptop = product("Laptop X", "150000.00", 3);
        Order order = pendingOrderFor(client, laptop, 2);

        when(orderRepository.findByIdWithItemsForUpdate(order.getId())).thenReturn(Optional.of(order));
        when(productRepository.findAllByIdInForUpdate(List.of(laptop.getId()))).thenReturn(List.of(laptop));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderDetailResponse response = orderService.cancelOrder(
                order.getId(),
                new CancelOrderRequest(CancellationReason.CUSTOMER_REQUEST, "Changed my mind"),
                new OrderlyUserPrincipal(client)
        );

        assertThat(laptop.getStock()).isEqualTo(5);
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.statusLabel()).isEqualTo("CANCELLED");
        assertThat(response.cancellationReason()).isEqualTo(CancellationReason.CUSTOMER_REQUEST);
        assertThat(response.cancellationComment()).isEqualTo("Changed my mind");
        assertThat(response.cancelledBy()).isEqualTo(client.getEmail());
        assertThat(response.cancelledAt()).isNotNull();
    }

    @Test
    void doubleCancellationIsRejectedWithoutDoubleStockRestore() {
        Product laptop = product("Laptop X", "150000.00", 5);
        Order order = pendingOrderFor(client, laptop, 2);
        order.setStatus(OrderStatus.CANCELLED);

        when(orderRepository.findByIdWithItemsForUpdate(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(
                order.getId(),
                new CancelOrderRequest(CancellationReason.CUSTOMER_REQUEST, null),
                new OrderlyUserPrincipal(client)
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION));

        assertThat(laptop.getStock()).isEqualTo(5);
    }

    @Test
    void clientCannotCancelPaidOrderWhileAdminCan() {
        Product laptop = product("Laptop X", "150000.00", 3);
        Order order = pendingOrderFor(client, laptop, 2);
        order.setStatus(OrderStatus.PAID);

        when(orderRepository.findByIdWithItemsForUpdate(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(
                order.getId(),
                new CancelOrderRequest(CancellationReason.CUSTOMER_REQUEST, null),
                new OrderlyUserPrincipal(client)
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION));

        when(productRepository.findAllByIdInForUpdate(List.of(laptop.getId()))).thenReturn(List.of(laptop));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderDetailResponse adminCancelled = orderService.cancelOrder(
                order.getId(),
                new CancelOrderRequest(CancellationReason.PAYMENT_ISSUE, "Refunded"),
                new OrderlyUserPrincipal(admin)
        );
        assertThat(adminCancelled.status()).isEqualTo(400);
        assertThat(laptop.getStock()).isEqualTo(5);
    }

    @Test
    void cancellationWithOtherReasonRequiresComment() {
        Product laptop = product("Laptop X", "150000.00", 3);
        Order order = pendingOrderFor(client, laptop, 2);

        when(orderRepository.findByIdWithItemsForUpdate(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(
                order.getId(),
                new CancelOrderRequest(CancellationReason.OTHER, "   "),
                new OrderlyUserPrincipal(client)
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    }

    @Test
    void validateOrderTransitionsPendingToPaidAndRejectsCancelled() {
        Product laptop = product("Laptop X", "150000.00", 3);
        Order order = pendingOrderFor(client, laptop, 2);

        when(orderRepository.findByIdWithItemsForUpdate(order.getId())).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderDetailResponse validated = orderService.validateOrder(order.getId(), new OrderlyUserPrincipal(admin));
        assertThat(validated.status()).isEqualTo(300);
        assertThat(validated.validatedBy()).isEqualTo(admin.getEmail());

        order.setStatus(OrderStatus.CANCELLED);
        assertThatThrownBy(() -> orderService.validateOrder(order.getId(), new OrderlyUserPrincipal(admin)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION));
    }

    @Test
    void clientCannotViewOrCancelAnotherClientsOrder() {
        Product laptop = product("Laptop X", "150000.00", 3);
        Order order = pendingOrderFor(client, laptop, 2);
        OrderlyUserPrincipal otherPrincipal = new OrderlyUserPrincipal(otherClient);

        when(orderRepository.findByIdWithDetails(order.getId())).thenReturn(Optional.of(order));
        assertThatThrownBy(() -> orderService.getOrder(otherPrincipal, order.getId()))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN));

        when(orderRepository.findByIdWithItemsForUpdate(order.getId())).thenReturn(Optional.of(order));
        assertThatThrownBy(() -> orderService.cancelOrder(
                order.getId(),
                new CancelOrderRequest(CancellationReason.CUSTOMER_REQUEST, null),
                otherPrincipal
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.FORBIDDEN));
    }

    private Product product(String name, String price, int stock) {
        Product p = new Product();
        p.setId(UUID.randomUUID());
        p.setName(name);
        p.setPrice(new BigDecimal(price));
        p.setStock(stock);
        return p;
    }

    private Order pendingOrderFor(Client owner, Product product, int qty) {
        Order order = new Order();
        order.setId(UUID.randomUUID());
        order.setOrderNumber("ORD-2026-000001");
        order.setClient(owner);
        order.setClientId(owner.getId());
        order.setRegion(owner.getRegion());
        order.setStatus(OrderStatus.PENDING);

        OrderItem item = new OrderItem();
        item.setId(UUID.randomUUID());
        item.setProduct(product);
        item.setProductId(product.getId());
        item.setProductName(product.getName());
        item.setUnitPrice(product.getPrice());
        item.setQuantity(qty);
        item.setLineTotal(product.getPrice().multiply(BigDecimal.valueOf(qty)));
        order.addItem(item);
        order.setTotalAmount(item.getLineTotal());
        return order;
    }
}
