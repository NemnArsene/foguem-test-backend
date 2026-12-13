package com.orderly.api.dashboard.service;

import com.orderly.api.common.error.ApiException;
import com.orderly.api.common.error.ErrorCode;
import com.orderly.api.dashboard.dto.AlertsResponse;
import com.orderly.api.dashboard.dto.DashboardResponse;
import com.orderly.api.dashboard.dto.KpiValueResponse;
import com.orderly.api.dashboard.dto.PeriodResponse;
import com.orderly.api.dashboard.dto.RecentOrderResponse;
import com.orderly.api.dashboard.dto.RevenuePointResponse;
import com.orderly.api.dashboard.dto.ShareResponse;
import com.orderly.api.dashboard.dto.TopProductResponse;
import com.orderly.api.order.entity.Order;
import com.orderly.api.order.entity.OrderStatus;
import com.orderly.api.order.repository.OrderRepository;
import com.orderly.api.product.entity.ProductCategory;
import com.orderly.api.product.repository.ProductRepository;
import com.orderly.api.user.entity.Client;
import com.orderly.api.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Builds the admin sales dashboard from repository aggregations.
 *
 * <p>KPI definitions:</p>
 * <ul>
 *   <li><b>Revenue</b> – sum of the totals of the PAID orders of the window.</li>
 *   <li><b>Orders</b> – every order placed in the window, whatever its status.</li>
 *   <li><b>New customers</b> – client accounts created in the window.</li>
 *   <li><b>Conversion rate</b> – share of the customer base that placed at
 *       least one order during the window (distinct ordering clients / clients
 *       registered so far).</li>
 * </ul>
 *
 * <p>Each KPI is compared with the immediately preceding window of the same
 * length, which is what the "from last month" deltas display.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int LOW_STOCK_THRESHOLD = 5;
    private static final int TOP_PRODUCTS_LIMIT = 5;
    private static final int RECENT_ORDERS_LIMIT = 5;
    private static final int MAX_WINDOW_DAYS = 366;
    private static final ZoneOffset UTC = ZoneOffset.UTC;
    private static final DateTimeFormatter PERIOD_LABEL =
            DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

    private final OrderRepository orderRepository;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;

    @Transactional(readOnly = true)
    public DashboardResponse getDashboard(LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(UTC);
        LocalDate resolvedTo = to != null ? to : today;
        LocalDate resolvedFrom = from != null ? from : resolvedTo.minusDays(29);

        if (resolvedFrom.isAfter(resolvedTo)) {
            throw ApiException.badRequest(
                    ErrorCode.VALIDATION_ERROR,
                    "'from' must be on or before 'to'."
            );
        }
        long days = Duration.between(
                resolvedFrom.atStartOfDay(UTC), resolvedTo.plusDays(1).atStartOfDay(UTC)).toDays();
        if (days > MAX_WINDOW_DAYS) {
            throw ApiException.badRequest(
                    ErrorCode.VALIDATION_ERROR,
                    "The dashboard window cannot exceed " + MAX_WINDOW_DAYS + " days."
            );
        }

        LocalDate previousTo = resolvedFrom.minusDays(1);
        LocalDate previousFrom = previousTo.minusDays(days - 1);

        Instant currentFrom = resolvedFrom.atStartOfDay(UTC).toInstant();
        Instant currentTo = resolvedTo.plusDays(1).atStartOfDay(UTC).toInstant();
        Instant previousFromInstant = previousFrom.atStartOfDay(UTC).toInstant();
        Instant previousToInstant = previousTo.plusDays(1).atStartOfDay(UTC).toInstant();

        // --- KPI header -----------------------------------------------------
        double revenue = amount(orderRepository.sumRevenueBetween(
                OrderStatus.PAID, currentFrom, currentTo));
        double previousRevenue = amount(orderRepository.sumRevenueBetween(
                OrderStatus.PAID, previousFromInstant, previousToInstant));

        long orderCount = orderRepository.countOrdersBetween(currentFrom, currentTo);
        long previousOrderCount = orderRepository.countOrdersBetween(previousFromInstant, previousToInstant);

        long newCustomers = userRepository.countClientsCreatedBetween(currentFrom, currentTo);
        long previousNewCustomers = userRepository.countClientsCreatedBetween(
                previousFromInstant, previousToInstant);

        double conversion = conversionRate(
                userRepository.countClientsOrderedBetween(currentFrom, currentTo),
                userRepository.countClientsCreatedBefore(currentTo));
        double previousConversion = conversionRate(
                userRepository.countClientsOrderedBetween(previousFromInstant, previousToInstant),
                userRepository.countClientsCreatedBefore(currentFrom));

        PeriodResponse period = new PeriodResponse(
                resolvedFrom,
                resolvedTo,
                previousFrom,
                previousTo,
                (int) days,
                PERIOD_LABEL.format(resolvedFrom) + " – " + PERIOD_LABEL.format(resolvedTo)
        );

        // --- Panels ---------------------------------------------------------
        List<RevenuePointResponse> series = buildSeries(
                resolvedFrom,
                resolvedTo,
                orderRepository.findDailyRevenueAndOrders(
                        OrderStatus.PAID.getCode(), currentFrom, currentTo));

        List<ShareResponse> salesByCategory = toShares(
                orderRepository.findRevenueByCategory(OrderStatus.PAID, currentFrom, currentTo),
                this::categoryLabel);

        List<TopProductResponse> topProducts = buildTopProducts(
                currentFrom, currentTo, previousFromInstant, previousToInstant);

        List<RecentOrderResponse> recentOrders = orderRepository
                .findRecentOrders(currentTo, PageRequest.of(0, RECENT_ORDERS_LIMIT))
                .stream()
                .map(this::toRecentOrder)
                .toList();

        List<ShareResponse> customersByRegion = toShares(
                userRepository.countClientsByRegionBefore(currentTo),
                this::regionLabel);

        AlertsResponse alerts = new AlertsResponse(
                orderRepository.countByStatus(OrderStatus.PENDING),
                productRepository.countLowStock(LOW_STOCK_THRESHOLD),
                productRepository.countOutOfStock()
        );

        DashboardResponse response = new DashboardResponse(
                period,
                kpi(revenue, previousRevenue),
                kpi(orderCount, previousOrderCount),
                kpi(newCustomers, previousNewCustomers),
                kpi(conversion, previousConversion),
                series,
                salesByCategory,
                topProducts,
                recentOrders,
                customersByRegion,
                alerts
        );

        log.debug("Dashboard built from={} to={} days={} revenue={} orders={}",
                resolvedFrom, resolvedTo, days, revenue, orderCount);
        return response;
    }

    // ------------------------------------------------------------------
    // KPI helpers
    // ------------------------------------------------------------------

    private KpiValueResponse kpi(double value, double previous) {
        return new KpiValueResponse(round1(value), round1(previous), changePct(value, previous));
    }

    /** Relative change in percent, {@code null} when there is no baseline. */
    private Double changePct(double value, double previous) {
        if (previous == 0d) {
            return null;
        }
        return round1(((value - previous) / previous) * 100d);
    }

    private double conversionRate(long orderingClients, long customerBase) {
        if (customerBase <= 0) {
            return 0d;
        }
        return (orderingClients * 100d) / customerBase;
    }

    private double amount(BigDecimal value) {
        return value == null ? 0d : value.doubleValue();
    }

    private double number(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0d;
    }

    private long count(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private double round1(double value) {
        return Math.round(value * 10d) / 10d;
    }

    // ------------------------------------------------------------------
    // Panels
    // ------------------------------------------------------------------

    /** Fills every day of the window so the area chart stays continuous. */
    private List<RevenuePointResponse> buildSeries(
            LocalDate from, LocalDate to, List<Object[]> rows) {
        Map<LocalDate, double[]> byDay = new LinkedHashMap<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            byDay.put(day, new double[]{0d, 0L});
        }
        for (Object[] row : rows) {
            LocalDate day = toLocalDate(row[0]);
            if (day == null) {
                continue;
            }
            double[] bucket = byDay.get(day);
            if (bucket != null) {
                bucket[0] = number(row[1]);
                bucket[1] = count(row[2]);
            }
        }

        List<RevenuePointResponse> series = new ArrayList<>(byDay.size());
        byDay.forEach((day, bucket) -> series.add(
                new RevenuePointResponse(day.toString(), round1(bucket[0]), (long) bucket[1])));
        return series;
    }

    private List<TopProductResponse> buildTopProducts(
            Instant from, Instant to, Instant previousFrom, Instant previousTo) {
        Map<String, Double> previousRevenue = new LinkedHashMap<>();
        for (Object[] row : orderRepository.findTopSellingProducts(
                OrderStatus.PAID, previousFrom, previousTo)) {
            previousRevenue.put(productKey(row[2], row[0]), number(row[4]));
        }

        return orderRepository.findTopSellingProducts(OrderStatus.PAID, from, to).stream()
                .limit(TOP_PRODUCTS_LIMIT)
                .map(row -> {
                    String key = productKey(row[2], row[0]);
                    double revenue = number(row[4]);
                    return new TopProductResponse(
                            row[2] instanceof UUID id ? id : null,
                            (String) row[0],
                            (String) row[1],
                            count(row[3]),
                            round1(revenue),
                            changePct(revenue, previousRevenue.getOrDefault(key, 0d))
                    );
                })
                .toList();
    }

    /** Deleted products keep their snapshot but lose their id: fall back on the name. */
    private String productKey(Object productId, Object productName) {
        return productId != null ? productId.toString() : "name:" + productName;
    }

    private RecentOrderResponse toRecentOrder(Order order) {
        Client client = order.getClient();
        String clientName = client != null ? client.getFullName() : "Unknown customer";
        return new RecentOrderResponse(
                order.getId(),
                order.getOrderNumber(),
                clientName,
                initials(clientName),
                amount(order.getTotalAmount()),
                order.getStatus().getCode(),
                order.getStatus().name(),
                order.getCreatedAt()
        );
    }

    private String initials(String fullName) {
        String[] parts = fullName.trim().split("\\s+");
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < parts.length && i < 2; i++) {
            if (!parts[i].isEmpty()) {
                builder.append(Character.toUpperCase(parts[i].charAt(0)));
            }
        }
        return builder.length() > 0 ? builder.toString() : "?";
    }

    private List<ShareResponse> toShares(List<Object[]> rows, Function<Object, String> labeler) {
        double total = rows.stream().mapToDouble(row -> number(row[1])).sum();
        List<ShareResponse> shares = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            double value = number(row[1]);
            String key = row[0] != null ? row[0].toString() : ProductCategory.OTHER.name();
            shares.add(new ShareResponse(
                    key,
                    labeler.apply(row[0]),
                    round1(value),
                    total > 0 ? round1((value / total) * 100d) : 0d
            ));
        }
        return shares;
    }

    private String categoryLabel(Object raw) {
        ProductCategory category = raw instanceof ProductCategory value
                ? value
                : ProductCategory.from(raw != null ? raw.toString() : null);
        return category.getLabel();
    }

    private String regionLabel(Object raw) {
        if (raw == null) {
            return "Not specified";
        }
        return raw.toString().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private LocalDate toLocalDate(Object value) {
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        if (value instanceof LocalDate date) {
            return date;
        }
        if (value instanceof Instant instant) {
            return instant.atZone(UTC).toLocalDate();
        }
        if (value instanceof java.time.LocalDateTime dateTime) {
            return dateTime.toLocalDate();
        }
        if (value instanceof java.time.OffsetDateTime dateTime) {
            return dateTime.toLocalDate();
        }
        return null;
    }
}
