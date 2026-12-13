package com.orderly.api.common.scripts;

import com.orderly.api.common.config.AppProperties;
import com.orderly.api.common.security.Action;
import com.orderly.api.common.security.Resource;
import com.orderly.api.common.security.RolePermissions;
import com.orderly.api.order.entity.CancellationReason;
import com.orderly.api.order.entity.Order;
import com.orderly.api.order.entity.OrderItem;
import com.orderly.api.order.entity.OrderStatus;
import com.orderly.api.order.repository.OrderRepository;
import com.orderly.api.product.entity.Product;
import com.orderly.api.product.entity.ProductCategory;
import com.orderly.api.product.repository.ProductRepository;
import com.orderly.api.user.entity.Admin;
import com.orderly.api.user.entity.Client;
import com.orderly.api.user.entity.Region;
import com.orderly.api.user.entity.User;
import com.orderly.api.user.entity.UserRole;
import com.orderly.api.user.repository.UserRepository;
import com.orderly.api.user.service.UserAuthorizationService;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@Component
@ConditionalOnProperty(name = "app.script")
@RequiredArgsConstructor
public class ScriptRunnerService implements ApplicationRunner {

    private static final Pattern AUTHORITY_PATTERN = Pattern.compile("hasAuthority\\('([A-Z_]+:[A-Z_]+)'\\)");
    private static final Set<String> PUBLIC_ENDPOINTS = Set.of(
            "POST /api/v1/auth/register",
            "POST /api/v1/auth/login",
            "GET /api/v1/health",
            "GET /api/v1/products",
            "GET /api/v1/products/{id}"
    );

    private final ApplicationContext applicationContext;
    private final AppProperties appProperties;
    private final JdbcTemplate jdbcTemplate;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.script}")
    private String scriptName;

    @Value("${app.script-auto-approve:false}")
    private boolean autoApprove;

    @Value("${app.script-admin-email:}")
    private String scriptAdminEmail;

    @Value("${app.script-admin-password:}")
    private String scriptAdminPassword;

    @Value("${app.script-admin-first-name:System}")
    private String scriptAdminFirstName;

    @Value("${app.script-admin-last-name:Administrator}")
    private String scriptAdminLastName;

    @Override
    public void run(ApplicationArguments args) {
        int exitCode = 0;
        try {
            switch (scriptName.trim().toLowerCase(Locale.ROOT)) {
                case "check-authorizations" -> exitCode = checkAuthorizations();
                case "seed-authorizations" -> exitCode = seedAuthorizations(autoApprove, System.in);
                case "seed-admin" -> exitCode = seedAdmin(
                        scriptAdminEmail,
                        scriptAdminPassword,
                        scriptAdminFirstName,
                        scriptAdminLastName
                );
                case "seed-mock-data" -> seedMockData();
                default -> {
                    log.error("Unknown script '{}'. Expected: check-authorizations, seed-authorizations, seed-admin, seed-mock-data",
                            scriptName);
                    exitCode = 1;
                }
            }
        } catch (Exception ex) {
            log.error("Script '{}' failed: {}", scriptName, ex.getMessage(), ex);
            exitCode = 1;
        }
        int finalCode = exitCode;
        SpringApplication.exit(applicationContext, () -> finalCode);
        System.exit(finalCode);
    }

    int checkAuthorizations() {
        List<String> errors = new ArrayList<>();
        Set<String> codeAuthorities = new TreeSet<>();

        List<EndpointInfo> endpoints = scanControllerEndpoints();
        log.info("=== Authorization Check: scanned {} endpoints ===", endpoints.size());

        for (EndpointInfo endpoint : endpoints) {
            String signature = endpoint.method() + " " + endpoint.path();
            if (PUBLIC_ENDPOINTS.contains(signature)) {
                log.info("[PUBLIC]    {}", signature);
                continue;
            }
            if (endpoint.preAuthorize() == null || endpoint.preAuthorize().isBlank()) {
                errors.add("Missing @PreAuthorize on protected endpoint: " + signature);
                continue;
            }
            Matcher matcher = AUTHORITY_PATTERN.matcher(endpoint.preAuthorize());
            List<String> extracted = new ArrayList<>();
            while (matcher.find()) {
                extracted.add(matcher.group(1));
            }
            if (extracted.isEmpty()) {
                errors.add("No hasAuthority('RESOURCE:ACTION') found in @PreAuthorize for: " + signature);
                continue;
            }
            for (String perm : extracted) {
                codeAuthorities.add(perm);
                if (!isValidResourceAction(perm)) {
                    errors.add("Invalid Resource:Action enum in controller (" + signature + "): " + perm);
                }
                if (!RolePermissions.allDefinedPermissions().contains(perm)) {
                    errors.add("Permission used in controller (" + signature + ") is not assigned in RolePermissions: " + perm);
                }
            }
            log.info("[PROTECTED] {} -> {}", signature, String.join(", ", extracted));
        }

        AuthorizationDiff diff = computeAuthorizationDiff();
        log.info("=== Database Authorization Diff ===");
        log.info("New authorizations to add in DB: {}", diff.missingInDb().size());
        for (String code : diff.missingInDb()) {
            log.warn("  + {} ({}) - {}", formatKey(code), code, formatLabel(code));
            errors.add("Missing authorization in database: " + formatKey(code) + " (" + code + ")");
        }

        if (!diff.staleInDb().isEmpty()) {
            log.info("Stale authorizations in DB: {}", diff.staleInDb().size());
            for (String code : diff.staleInDb()) {
                log.warn("  - {} ({})", formatKey(code), code);
                errors.add("Stale authorization in database: " + code);
            }
        }

        for (String missingRoleLink : diff.missingRoleLinks()) {
            errors.add("Missing mapping in 'role_authorizations': " + missingRoleLink);
        }
        for (String staleRoleLink : diff.staleRoleLinks()) {
            errors.add("Stale mapping in 'role_authorizations': " + staleRoleLink);
        }

        if (errors.isEmpty()) {
            log.info("SUCCESS: 0 new authorization(s) to add. All {} authorizations and role mappings are synchronized.",
                    RolePermissions.allDefinedPermissions().size());
            return 0;
        }

        log.error("FAILED: Found {} authorization discrepancy(ies):", errors.size());
        for (String error : errors) {
            log.error("  - {}", error);
        }
        return 1;
    }

    @Transactional
    int seedAuthorizations(boolean skipPrompt, InputStream inputStream) throws IOException {
        AuthorizationDiff diff = computeAuthorizationDiff();
        if (diff.isInSync()) {
            log.info("0 new authorization(s) to add. Database is already up to date.");
            return 0;
        }

        System.out.println();
        System.out.println("=== Authorizations Sync Summary ===");
        System.out.printf("New authorizations to insert (%d):%n", diff.missingInDb().size());
        for (String code : diff.missingInDb()) {
            System.out.printf("  + key=%s | code=%s | label=%s%n", formatKey(code), code, formatLabel(code));
        }
        if (!diff.missingRoleLinks().isEmpty()) {
            System.out.printf("Role authorization links to insert (%d):%n", diff.missingRoleLinks().size());
            for (String link : diff.missingRoleLinks()) {
                System.out.printf("  + %s%n", link);
            }
        }
        if (!diff.staleInDb().isEmpty() || !diff.staleRoleLinks().isEmpty()) {
            System.out.printf("Stale items to remove: %d authorization(s), %d role link(s)%n",
                    diff.staleInDb().size(), diff.staleRoleLinks().size());
        }

        if (!skipPrompt) {
            System.out.print("Do you want to insert these authorizations into the database? [y/n]: ");
            System.out.flush();
            BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
            String answer = reader.readLine();
            if (answer == null || !isAffirmative(answer)) {
                log.info("Aborted by user. No changes were applied to the database.");
                return 0;
            }
        }

        Set<String> defined = new TreeSet<>(RolePermissions.allDefinedPermissions());
        int upserted = 0;

        for (String code : defined) {
            String[] parts = code.split(":");
            String resource = parts[0];
            String action = parts[1];
            String authKey = UserAuthorizationService.toKey(resource, action);
            String label = UserAuthorizationService.toLabel(resource, action);
            String description = UserAuthorizationService.toDescription(resource, action);

            jdbcTemplate.update(
                    """
                    INSERT INTO authorizations (id, code, auth_key, label, description, resource, action, enabled, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, TRUE, now(), now())
                    ON CONFLICT (code) DO UPDATE
                    SET auth_key = EXCLUDED.auth_key,
                        label = EXCLUDED.label,
                        description = EXCLUDED.description,
                        resource = EXCLUDED.resource,
                        action = EXCLUDED.action,
                        updated_at = now()
                    """,
                    UUID.randomUUID(), code, authKey, label, description, resource, action
            );
            upserted++;
        }

        int roleLinks = 0;
        for (UserRole role : UserRole.values()) {
            Set<String> rolePerms = RolePermissions.permissionsFor(role);
            for (String code : rolePerms) {
                jdbcTemplate.update(
                        """
                        INSERT INTO role_authorizations (role, authorization_code)
                        VALUES (?, ?)
                        ON CONFLICT (role, authorization_code) DO NOTHING
                        """,
                        role.name(), code
                );
                roleLinks++;
            }

            List<String> existingForRole = jdbcTemplate.queryForList(
                    "SELECT authorization_code FROM role_authorizations WHERE role = ?",
                    String.class,
                    role.name()
            );
            for (String existing : existingForRole) {
                if (!rolePerms.contains(existing)) {
                    jdbcTemplate.update(
                            "DELETE FROM role_authorizations WHERE role = ? AND authorization_code = ?",
                            role.name(), existing
                    );
                    log.info("Removed stale role_authorization ({}, {})", role.name(), existing);
                }
            }
        }

        for (String staleCode : diff.staleInDb()) {
            jdbcTemplate.update("DELETE FROM authorizations WHERE code = ?", staleCode);
            log.info("Removed stale authorization '{}'", staleCode);
        }

        log.info("SUCCESS: Synced {} authorizations and {} role mappings into database.", upserted, roleLinks);
        return 0;
    }

    @Transactional
    int seedAdmin(String emailOverride, String passwordOverride, String firstName, String lastName) {
        String rawEmail = (emailOverride != null && !emailOverride.isBlank())
                ? emailOverride
                : appProperties.admin().email();
        String rawPassword = (passwordOverride != null && !passwordOverride.isBlank())
                ? passwordOverride
                : appProperties.admin().password();

        if (rawEmail == null || rawEmail.isBlank() || !rawEmail.contains("@")) {
            log.error("A valid admin email is required.");
            return 1;
        }
        if (rawPassword == null || rawPassword.length() < 8) {
            log.error("Admin password must be at least 8 characters.");
            return 1;
        }

        String normalizedEmail = rawEmail.trim().toLowerCase(Locale.ROOT);
        String resolvedFirst = (firstName != null && !firstName.isBlank()) ? firstName.trim() : "System";
        String resolvedLast = (lastName != null && !lastName.isBlank()) ? lastName.trim() : "Administrator";

        User existing = userRepository.findByEmailIgnoreCase(normalizedEmail).orElse(null);
        if (existing != null) {
            if (!(existing instanceof Admin admin)) {
                log.error("Account {} already exists as a CLIENT and cannot be converted to ADMIN.", normalizedEmail);
                return 1;
            }
            admin.setPasswordHash(passwordEncoder.encode(rawPassword));
            admin.setFirstName(resolvedFirst);
            admin.setLastName(resolvedLast);
            admin.setEnabled(true);
            userRepository.save(admin);
            log.info("SUCCESS: Updated existing ADMIN account email={}", normalizedEmail);
            return 0;
        }

        Admin admin = new Admin();
        admin.setEmail(normalizedEmail);
        admin.setPasswordHash(passwordEncoder.encode(rawPassword));
        admin.setFirstName(resolvedFirst);
        admin.setLastName(resolvedLast);
        admin.setEnabled(true);
        userRepository.save(admin);
        log.info("SUCCESS: Created new ADMIN account email={}", normalizedEmail);
        return 0;
    }

    @Transactional
    void seedMockData() {
        Client alice = ensureClient("alice@orderly.local", "Client123!", "Alice", "Ngo", "+237690112233", Region.LITTORAL);
        Client bob = ensureClient("bob@orderly.local", "Client123!", "Bob", "Kamga", "+237677445566", Region.CENTRE);

        List<ProductSeed> catalog = List.of(
                new ProductSeed("Dell Latitude 5540", "15.6\" FHD laptop, Intel Core i7, 16GB RAM, 512GB SSD", "620000.00", 12, "ELECTRONICS"),
                new ProductSeed("HP ProBook 450 G10", "Business notebook 15.6\", 16GB RAM, 512GB NVMe", "540000.00", 8, "ELECTRONICS"),
                new ProductSeed("LG UltraFine 27 4K", "27-inch IPS UHD monitor with USB-C 90W", "245000.00", 15, "ELECTRONICS"),
                new ProductSeed("Logitech MX Master 3S", "Wireless ergonomic performance mouse", "68000.00", 25, "ELECTRONICS"),
                new ProductSeed("Keychron K2 Mechanical", "Compact 75% wireless mechanical keyboard", "75000.00", 18, "ELECTRONICS"),
                new ProductSeed("Samsung T7 Shield 1TB", "Rugged portable SSD USB 3.2 Gen 2", "85000.00", 20, "ELECTRONICS"),
                new ProductSeed("Sony WH-1000XM5", "Wireless noise-cancelling headphones", "210000.00", 4, "ELECTRONICS"),
                new ProductSeed("APC Back-UPS 1200VA", "Line-interactive UPS battery backup", "115000.00", 9, "ELECTRONICS"),
                new ProductSeed("TP-Link Archer AX55", "Wi-Fi 6 Dual-Band Gigabit Router", "58000.00", 14, "ELECTRONICS"),
                new ProductSeed("Anker USB-C Hub 8-in-1", "HDMI 4K, Ethernet, SD reader and 100W PD (sold out demo)", "32000.00", 0, "ELECTRONICS")
        );

        Map<String, Product> savedProducts = new HashMap<>();
        int createdProducts = 0;
        for (ProductSeed seed : catalog) {
            Product product = productRepository.findAll().stream()
                    .filter(p -> p.getName().equalsIgnoreCase(seed.name()))
                    .findFirst()
                    .orElse(null);
            if (product == null) {
                product = new Product();
                product.setName(seed.name());
                product.setDescription(seed.description());
                product.setPrice(new BigDecimal(seed.price()));
                product.setStock(seed.stock());
                product.setCategory(ProductCategory.from(seed.category()));
                product = productRepository.save(product);
                createdProducts++;
            } else if (product.getCategory() == null || product.getCategory() == ProductCategory.OTHER) {
                // Catalog seeded before the category column existed: backfill it so
                // the "Sales by Category" donut is not a single "Others" slice.
                product.setCategory(ProductCategory.from(seed.category()));
                product = productRepository.save(product);
            }
            savedProducts.put(seed.name(), product);
        }

        int createdOrders = 0;
        if (orderRepository.count() == 0) {
            Product laptop = savedProducts.get("Dell Latitude 5540");
            Product mouse = savedProducts.get("Logitech MX Master 3S");
            Product monitor = savedProducts.get("LG UltraFine 27 4K");
            Product ssd = savedProducts.get("Samsung T7 Shield 1TB");

            createSampleOrder(alice, OrderStatus.PENDING, Map.of(laptop, 1, mouse, 2), null, null);
            createSampleOrder(bob, OrderStatus.PAID, Map.of(monitor, 1, ssd, 1), null, null);
            createSampleOrder(alice, OrderStatus.CANCELLED, Map.of(ssd, 2),
                    CancellationReason.CUSTOMER_REQUEST, "Ordered wrong storage capacity");
            createdOrders = 3;
        }

        log.info("SUCCESS: Mock data ready (newProducts={}, newOrders={}, clients=[alice@orderly.local, bob@orderly.local] / Client123!)",
                createdProducts, createdOrders);
    }

    private AuthorizationDiff computeAuthorizationDiff() {
        Set<String> defined = new TreeSet<>(RolePermissions.allDefinedPermissions());
        Set<String> dbAuthorizations = new TreeSet<>(
                jdbcTemplate.queryForList("SELECT code FROM authorizations", String.class));

        List<String> missingInDb = defined.stream().filter(c -> !dbAuthorizations.contains(c)).toList();
        List<String> staleInDb = dbAuthorizations.stream().filter(c -> !defined.contains(c)).toList();

        Map<UserRole, Set<String>> dbRolePerms = new HashMap<>();
        for (UserRole role : UserRole.values()) {
            dbRolePerms.put(role, new HashSet<>());
        }
        jdbcTemplate.query(
                "SELECT role, authorization_code FROM role_authorizations",
                rs -> {
                    UserRole role = UserRole.valueOf(rs.getString("role"));
                    dbRolePerms.get(role).add(rs.getString("authorization_code"));
                });

        List<String> missingRoleLinks = new ArrayList<>();
        List<String> staleRoleLinks = new ArrayList<>();
        for (UserRole role : UserRole.values()) {
            Set<String> expected = new TreeSet<>(RolePermissions.permissionsFor(role));
            Set<String> actual = new TreeSet<>(dbRolePerms.get(role));
            for (String perm : expected) {
                if (!actual.contains(perm)) {
                    missingRoleLinks.add("(" + role + ", " + perm + ")");
                }
            }
            for (String perm : actual) {
                if (!expected.contains(perm)) {
                    staleRoleLinks.add("(" + role + ", " + perm + ")");
                }
            }
        }
        return new AuthorizationDiff(missingInDb, staleInDb, missingRoleLinks, staleRoleLinks);
    }

    private boolean isAffirmative(String input) {
        String normalized = input.trim().toLowerCase(Locale.ROOT);
        return normalized.equals("y") || normalized.equals("yes") || normalized.equals("o") || normalized.equals("oui");
    }

    private String formatKey(String code) {
        String[] parts = code.split(":");
        return UserAuthorizationService.toKey(parts[0], parts[1]);
    }

    private String formatLabel(String code) {
        String[] parts = code.split(":");
        return UserAuthorizationService.toLabel(parts[0], parts[1]);
    }

    private Client ensureClient(String email, String rawPassword, String firstName, String lastName, String phone, Region region) {
        User existing = userRepository.findByEmailIgnoreCase(email).orElse(null);
        if (existing instanceof Client client) {
            return client;
        }
        Client client = new Client();
        client.setEmail(email);
        client.setPasswordHash(passwordEncoder.encode(rawPassword));
        client.setFirstName(firstName);
        client.setLastName(lastName);
        client.setPhone(phone);
        client.setRegion(region);
        client.setEnabled(true);
        return userRepository.save(client);
    }

    private void createSampleOrder(
            Client client,
            OrderStatus status,
            Map<Product, Integer> items,
            CancellationReason reason,
            String comment
    ) {
        Order order = new Order();
        long seq = orderRepository.nextOrderSequence();
        int year = Year.now(ZoneOffset.UTC).getValue();
        order.setOrderNumber("ORD-%d-%06d".formatted(year, seq));
        order.setClient(client);
        order.setRegion(client.getRegion());
        order.setStatus(status);

        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<Product, Integer> entry : items.entrySet()) {
            Product product = entry.getKey();
            int qty = entry.getValue();
            BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(qty));

            OrderItem item = new OrderItem();
            item.setProduct(product);
            item.setProductName(product.getName());
            item.setProductImageUrl(product.getImageUrl());
            item.setProductCategory(product.getCategory() != null ? product.getCategory() : ProductCategory.OTHER);
            item.setUnitPrice(product.getPrice());
            item.setQuantity(qty);
            item.setLineTotal(lineTotal);
            order.addItem(item);

            total = total.add(lineTotal);
            if (status != OrderStatus.CANCELLED && product.getStock() >= qty) {
                product.setStock(product.getStock() - qty);
                productRepository.save(product);
            }
        }

        order.setTotalAmount(total);
        if (status == OrderStatus.PAID) {
            order.setValidatedAt(Instant.now());
            order.setValidatedBy("system-seed");
        } else if (status == OrderStatus.CANCELLED) {
            order.setCancellationReason(reason);
            order.setCancellationComment(comment);
            order.setCancelledAt(Instant.now());
            order.setCancelledBy(client.getEmail());
        }
        orderRepository.save(order);
    }

    private List<EndpointInfo> scanControllerEndpoints() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));

        List<EndpointInfo> results = new ArrayList<>();
        for (var bd : scanner.findCandidateComponents("com.orderly.api")) {
            try {
                Class<?> controllerClass = Class.forName(bd.getBeanClassName());
                RequestMapping classMapping = AnnotatedElementUtils.findMergedAnnotation(controllerClass, RequestMapping.class);
                String basePath = classMapping != null && classMapping.path().length > 0 ? classMapping.path()[0] : "";

                for (Method method : controllerClass.getDeclaredMethods()) {
                    RequestMapping methodMapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                    if (methodMapping == null) {
                        continue;
                    }
                    String subPath = methodMapping.path().length > 0 ? methodMapping.path()[0] : "";
                    String fullPath = normalizePath(basePath, subPath);
                    PreAuthorize preAuthorize = AnnotatedElementUtils.findMergedAnnotation(method, PreAuthorize.class);
                    String expression = preAuthorize != null ? preAuthorize.value() : null;

                    for (RequestMethod httpMethod : methodMapping.method()) {
                        results.add(new EndpointInfo(httpMethod.name(), fullPath, expression));
                    }
                }
            } catch (ClassNotFoundException ex) {
                throw new IllegalStateException("Failed to load controller class: " + bd.getBeanClassName(), ex);
            }
        }
        return results;
    }

    private String normalizePath(String basePath, String subPath) {
        String combined = (basePath == null ? "" : basePath) + (subPath == null ? "" : subPath);
        return combined.replaceAll("//+", "/");
    }

    private boolean isValidResourceAction(String permission) {
        String[] parts = permission.split(":");
        if (parts.length != 2) {
            return false;
        }
        try {
            Resource.valueOf(parts[0]);
            Action.valueOf(parts[1]);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private record AuthorizationDiff(
            List<String> missingInDb,
            List<String> staleInDb,
            List<String> missingRoleLinks,
            List<String> staleRoleLinks
    ) {
        boolean isInSync() {
            return missingInDb.isEmpty()
                    && staleInDb.isEmpty()
                    && missingRoleLinks.isEmpty()
                    && staleRoleLinks.isEmpty();
        }
    }

    private record EndpointInfo(String method, String path, String preAuthorize) {
    }

    private record ProductSeed(String name, String description, String price, int stock, String category) {
    }
}
