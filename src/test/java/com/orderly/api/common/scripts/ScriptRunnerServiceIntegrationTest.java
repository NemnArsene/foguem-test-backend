package com.orderly.api.common.scripts;

import static org.assertj.core.api.Assertions.assertThat;

import com.orderly.api.common.config.AppProperties;
import com.orderly.api.common.security.RolePermissions;
import com.orderly.api.order.repository.OrderRepository;
import com.orderly.api.product.repository.ProductRepository;
import com.orderly.api.user.repository.UserRepository;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class ScriptRunnerServiceIntegrationTest {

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
    private ApplicationContext applicationContext;

    @Autowired
    private AppProperties appProperties;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void checkAuthorizationsDetectsMissingRowsRespectsPromptAndPassesAfterSeed() throws IOException {
        ScriptRunnerService runner = new ScriptRunnerService(
                applicationContext,
                appProperties,
                jdbcTemplate,
                userRepository,
                productRepository,
                orderRepository,
                passwordEncoder
        );

        assertThat(runner.checkAuthorizations()).isEqualTo(1);

        ByteArrayInputStream declineInput = new ByteArrayInputStream("n\n".getBytes(StandardCharsets.UTF_8));
        runner.seedAuthorizations(false, declineInput);
        assertThat(runner.checkAuthorizations()).isEqualTo(1);

        ByteArrayInputStream approveInput = new ByteArrayInputStream("y\n".getBytes(StandardCharsets.UTF_8));
        runner.seedAuthorizations(false, approveInput);

        assertThat(runner.checkAuthorizations()).isEqualTo(0);

        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM authorizations", Integer.class);
        assertThat(count).isEqualTo(RolePermissions.allDefinedPermissions().size());
    }

    @Test
    void seedMockDataIsIdempotent() {
        ScriptRunnerService runner = new ScriptRunnerService(
                applicationContext,
                appProperties,
                jdbcTemplate,
                userRepository,
                productRepository,
                orderRepository,
                passwordEncoder
        );

        runner.seedMockData();
        long productCountAfterFirst = productRepository.count();
        long orderCountAfterFirst = orderRepository.count();
        long userCountAfterFirst = userRepository.count();

        runner.seedMockData();

        assertThat(productRepository.count()).isEqualTo(10);
        assertThat(productRepository.count()).isEqualTo(productCountAfterFirst);
        assertThat(orderRepository.count()).isEqualTo(3);
        assertThat(orderRepository.count()).isEqualTo(orderCountAfterFirst);
        assertThat(userRepository.count()).isEqualTo(userCountAfterFirst);
    }

    @Test
    void seedAdminCreatesAndUpdatesAdminPassword() {
        ScriptRunnerService runner = new ScriptRunnerService(
                applicationContext,
                appProperties,
                jdbcTemplate,
                userRepository,
                productRepository,
                orderRepository,
                passwordEncoder
        );

        int createdExit = runner.seedAdmin("lead-admin@orderly.local", "StrongPass123!", "Lead", "Admin");
        assertThat(createdExit).isEqualTo(0);

        var created = userRepository.findByEmailIgnoreCase("lead-admin@orderly.local").orElseThrow();
        assertThat(passwordEncoder.matches("StrongPass123!", created.getPasswordHash())).isTrue();

        int updatedExit = runner.seedAdmin("lead-admin@orderly.local", "UpdatedPass456!", "Lead", "Admin");
        assertThat(updatedExit).isEqualTo(0);

        var updated = userRepository.findByEmailIgnoreCase("lead-admin@orderly.local").orElseThrow();
        assertThat(passwordEncoder.matches("UpdatedPass456!", updated.getPasswordHash())).isTrue();
    }
}
