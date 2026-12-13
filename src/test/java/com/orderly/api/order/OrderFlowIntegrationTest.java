package com.orderly.api.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class OrderFlowIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @DynamicPropertySource
    static void overrideProps(DynamicPropertyRegistry registry) {
        registry.add("app.jwt.secret", () -> "test-jwt-secret-key-with-more-than-32-bytes-for-hs256");
        registry.add("app.admin.email", () -> "admin@orderly.local");
        registry.add("app.admin.password", () -> "AdminPass123!");
        registry.add("app.cors.allowed-origins", () -> "http://localhost:3000");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void fullOrderLifecycleRestoresStockOnCancellation() throws Exception {
        String adminToken = login("admin@orderly.local", "AdminPass123!");
        String clientToken = registerClient("buyer@orderly.local", "BuyerPass123!", "LITTORAL");

        String createProductJson = """
                {
                  "name": "Monitor 27 UHD",
                  "description": "4K IPS monitor",
                  "price": 250000.00,
                  "stock": 5,
                  "category": "ELECTRONICS",
                  "imageUrl": "https://res.cloudinary.com/demo/image/upload/monitor.jpg"
                }
                """;

        MvcResult productResult = mockMvc.perform(post("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createProductJson))
                .andExpect(status().isCreated())
                .andReturn();
        String productId = objectMapper.readTree(productResult.getResponse().getContentAsString()).get("id").asText();

        String orderJson = """
                {
                  "items": [
                    { "productId": "%s", "quantity": 3 }
                  ]
                }
                """.formatted(productId);

        MvcResult orderResult = mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(orderJson))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.statusLabel").value("PENDING"))
                .andExpect(jsonPath("$.totalAmount").value(750000.00))
                .andExpect(jsonPath("$.items[0].productCategory").value("ELECTRONICS"))
                .andExpect(jsonPath("$.items[0].productImageUrl").value("https://res.cloudinary.com/demo/image/upload/monitor.jpg"))
                .andReturn();
        String orderId = objectMapper.readTree(orderResult.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(get("/api/v1/products/{id}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(2));

        mockMvc.perform(patch("/api/v1/orders/{id}/cancel", orderId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"CUSTOMER_REQUEST\",\"comment\":\"Ordered by mistake\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.statusLabel").value("CANCELLED"));

        mockMvc.perform(get("/api/v1/products/{id}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(5));
    }

    @Test
    void concurrentOrdersNeverProduceNegativeStock() throws Exception {
        String adminToken = login("admin@orderly.local", "AdminPass123!");
        String client1Token = registerClient("concurrent1@orderly.local", "BuyerPass123!", "CENTRE");
        String client2Token = registerClient("concurrent2@orderly.local", "BuyerPass123!", "WEST");

        MvcResult productResult = mockMvc.perform(post("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Limited SSD\",\"price\":45000.00,\"stock\":3}"))
                .andExpect(status().isCreated())
                .andReturn();
        String productId = objectMapper.readTree(productResult.getResponse().getContentAsString()).get("id").asText();

        String orderPayload = """
                {
                  "items": [
                    { "productId": "%s", "quantity": 2 }
                  ]
                }
                """.formatted(productId);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        List<Callable<Integer>> tasks = List.of(
                () -> {
                    ready.countDown();
                    start.await();
                    return mockMvc.perform(post("/api/v1/orders")
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + client1Token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(orderPayload))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                },
                () -> {
                    ready.countDown();
                    start.await();
                    return mockMvc.perform(post("/api/v1/orders")
                                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + client2Token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(orderPayload))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }
        );

        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<Integer> task : tasks) {
            futures.add(executor.submit(task));
        }
        ready.await();
        start.countDown();

        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : futures) {
            statuses.add(f.get());
        }
        executor.shutdown();

        assertThat(statuses).containsExactlyInAnyOrder(201, 409);

        MvcResult updatedProduct = mockMvc.perform(get("/api/v1/products/{id}", productId))
                .andExpect(status().isOk())
                .andReturn();
        int remainingStock = objectMapper.readTree(updatedProduct.getResponse().getContentAsString()).get("stock").asInt();
        assertThat(remainingStock).isEqualTo(1);
    }

    @Test
    void negativeValuesAreRejectedByValidators() throws Exception {
        String adminToken = login("admin@orderly.local", "AdminPass123!");
        String clientToken = registerClient("validator@orderly.local", "BuyerPass123!", "LITTORAL");

        mockMvc.perform(post("/api/v1/products")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Bad Product\",\"price\":-1,\"stock\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(get("/api/v1/products?minPrice=-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        mockMvc.perform(post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productId\":\"00000000-0000-0000-0000-000000000001\",\"quantity\":-1}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    private String login(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }

    private String registerClient(String email, String password, String region) throws Exception {
        String payload = """
                {
                  "email": "%s",
                  "password": "%s",
                  "firstName": "Test",
                  "lastName": "Buyer",
                  "phone": "+237690000000",
                  "region": "%s"
                }
                """.formatted(email, password, region);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }
}
