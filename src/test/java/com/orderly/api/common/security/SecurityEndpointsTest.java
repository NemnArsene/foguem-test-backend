package com.orderly.api.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class SecurityEndpointsTest {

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

    private static final Set<String> PUBLIC_ENDPOINTS = Set.of(
            "POST /api/v1/auth/register",
            "POST /api/v1/auth/login",
            "GET /api/v1/health",
            "GET /api/v1/products",
            "GET /api/v1/products/{id}");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Autowired
    private ObjectMapper objectMapper;

    @SuppressWarnings("null")
    @Test
    void allProtectedApiEndpointsRejectUnauthenticatedRequests() throws Exception {
        Map<RequestMappingInfo, HandlerMethod> mappings = handlerMapping.getHandlerMethods();
        int checked = 0;

        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : mappings.entrySet()) {
            if (!entry.getValue().getBeanType().getPackageName().startsWith("com.orderly.api")) {
                continue;
            }
            RequestMappingInfo info = entry.getKey();
            Set<String> patterns = info.getPatternValues();
            Set<RequestMethod> methods = info.getMethodsCondition().getMethods();

            for (String pattern : patterns) {
                if (!pattern.startsWith("/api/v1/")) {
                    continue;
                }
                for (RequestMethod method : methods) {
                    String signature = method.name() + " " + pattern;
                    if (PUBLIC_ENDPOINTS.contains(signature)) {
                        continue;
                    }
                    String resolvedPath = pattern.replace("{id}", UUID.randomUUID().toString());
                    MockHttpServletRequestBuilder request = buildRequest(method, resolvedPath);
                    mockMvc.perform(request)
                            .andExpect(status().isUnauthorized())
                            .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
                    checked++;
                }
            }
        }

        assertThat(checked).isGreaterThan(0);
    }

    @SuppressWarnings("null")
    @Test
    void clientCannotAccessAdminEndpoints() throws Exception {
        String registerPayload = """
                {
                  "email": "security-client@orderly.local",
                  "password": "Password123!",
                  "firstName": "Sec",
                  "lastName": "Client",
                  "region": "CENTRE"
                }
                """;
        @SuppressWarnings("null")
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registerPayload))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        String clientToken = json.get("accessToken").asText();

        mockMvc.perform(post("/api/v1/products")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Forbidden Item\",\"price\":1000,\"stock\":5}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(get("/api/v1/orders/export")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mockMvc.perform(get("/api/v1/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + clientToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @SuppressWarnings("null")
    private MockHttpServletRequestBuilder buildRequest(RequestMethod method, String path) {
        return switch (method) {
            case GET -> get(path);
            case POST -> post(path).contentType(MediaType.APPLICATION_JSON).content("{}");
            case PUT -> put(path).contentType(MediaType.APPLICATION_JSON).content("{}");
            case PATCH -> patch(path).contentType(MediaType.APPLICATION_JSON).content("{}");
            case DELETE -> delete(path);
            default -> throw new IllegalArgumentException("Unsupported method: " + method);
        };
    }
}
