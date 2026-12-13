package com.orderly.api.order.repository;

import com.orderly.api.order.entity.Order;
import com.orderly.api.order.entity.OrderStatus;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {

    @Override
    @EntityGraph(attributePaths = "client")
    Page<Order> findAll(Specification<Order> spec, Pageable pageable);

    @Query(value = "SELECT nextval('order_number_seq')", nativeQuery = true)
    long nextOrderSequence();

    // ---------------------------------------------------------------------
    // Dashboard KPI aggregations (admin dashboard)
    // ---------------------------------------------------------------------

    /** Revenue = sum of the totals of PAID orders only. */
    @Query("""
            SELECT COALESCE(SUM(o.totalAmount), 0)
            FROM Order o
            WHERE o.status = :status AND o.createdAt >= :from AND o.createdAt < :to
            """)
    BigDecimal sumRevenueBetween(@Param("status") OrderStatus status,
                                 @Param("from") Instant from,
                                 @Param("to") Instant to);

    /** Every order placed in the window, whatever its status. */
    @Query("SELECT COUNT(o) FROM Order o WHERE o.createdAt >= :from AND o.createdAt < :to")
    long countOrdersBetween(@Param("from") Instant from, @Param("to") Instant to);

    @Query("SELECT COUNT(o) FROM Order o WHERE o.status = :status")
    long countByStatus(@Param("status") OrderStatus status);

    /**
     * Day-by-day revenue / order count for the "Revenue Overview" chart.
     * Native on purpose: {@code date_trunc} is pinned to UTC so the buckets can
     * never drift with the server session timezone. {@code status} is stored as
     * the business code (200/300/400) through {@code OrderStatusConverter},
     * hence the parameter instead of a literal.
     */
    @Query(value = """
            SELECT (created_at AT TIME ZONE 'UTC')::date AS day,
                   COALESCE(SUM(CASE WHEN status = :paidStatus THEN total_amount END), 0) AS revenue,
                   COUNT(*) AS orders
            FROM orders
            WHERE created_at >= :from AND created_at < :to
            GROUP BY day
            ORDER BY day
            """, nativeQuery = true)
    List<Object[]> findDailyRevenueAndOrders(@Param("paidStatus") int paidStatus,
                                             @Param("from") Instant from,
                                             @Param("to") Instant to);

    /** Best sellers of the window: one row per product, ordered by units sold. */
    @Query("""
            SELECT i.productName, i.productImageUrl, i.productId,
                   SUM(i.quantity), SUM(i.lineTotal)
            FROM OrderItem i
            JOIN i.order o
            WHERE o.status = :status AND o.createdAt >= :from AND o.createdAt < :to
            GROUP BY i.productName, i.productImageUrl, i.productId
            ORDER BY SUM(i.quantity) DESC
            """)
    List<Object[]> findTopSellingProducts(@Param("status") OrderStatus status,
                                          @Param("from") Instant from,
                                          @Param("to") Instant to);

    /** Revenue split per product category ("Sales by Category" donut). */
    @Query("""
            SELECT p.category, SUM(i.lineTotal)
            FROM OrderItem i
            JOIN i.order o
            LEFT JOIN i.product p
            WHERE o.status = :status AND o.createdAt >= :from AND o.createdAt < :to
            GROUP BY p.category
            ORDER BY SUM(i.lineTotal) DESC
            """)
    List<Object[]> findRevenueByCategory(@Param("status") OrderStatus status,
                                         @Param("from") Instant from,
                                         @Param("to") Instant to);

    /** Latest orders for the "Recent Orders" panel, client joined in one query. */
    @EntityGraph(attributePaths = "client")
    @Query("SELECT o FROM Order o WHERE o.createdAt < :to ORDER BY o.createdAt DESC")
    List<Order> findRecentOrders(@Param("to") Instant to, Pageable pageable);

    // items + client + item.product are fetched in ONE query to avoid the
    // classic N+1 (one SELECT per OrderItem.product when only items are joined).
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.items i
            LEFT JOIN FETCH i.product
            LEFT JOIN FETCH o.client
            WHERE o.id = :id
            """)
    Optional<Order> findByIdWithItemsForUpdate(@Param("id") UUID id);

    @Query("""
            SELECT o FROM Order o
            LEFT JOIN FETCH o.items i
            LEFT JOIN FETCH i.product
            LEFT JOIN FETCH o.client
            WHERE o.id = :id
            """)
    Optional<Order> findByIdWithDetails(@Param("id") UUID id);
}
