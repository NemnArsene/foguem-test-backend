package com.orderly.api.user.repository;

import com.orderly.api.order.entity.Order;
import com.orderly.api.user.entity.Client;
import com.orderly.api.user.entity.User;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    // ---------------------------------------------------------------------
    // Dashboard KPI aggregations (admin dashboard)
    // ---------------------------------------------------------------------

    /** Clients created inside the window ("New Customers" KPI). */
    @Query("SELECT COUNT(c) FROM Client c WHERE c.createdAt >= :from AND c.createdAt < :to")
    long countClientsCreatedBetween(@Param("from") Instant from, @Param("to") Instant to);

    /** Size of the customer base at the end of the window (conversion denominator). */
    @Query("SELECT COUNT(c) FROM Client c WHERE c.createdAt < :to")
    long countClientsCreatedBefore(@Param("to") Instant to);

    /** Distinct clients that placed at least one order inside the window. */
    @Query("""
            SELECT COUNT(DISTINCT c.id)
            FROM Client c, Order o
            WHERE o.client = c AND o.createdAt >= :from AND o.createdAt < :to
            """)
    long countClientsOrderedBetween(@Param("from") Instant from, @Param("to") Instant to);

    /** Customer base split by region ("Customers by Region" panel). */
    @Query("""
            SELECT c.region, COUNT(c)
            FROM Client c
            WHERE c.createdAt < :to
            GROUP BY c.region
            ORDER BY COUNT(c) DESC
            """)
    List<Object[]> countClientsByRegionBefore(@Param("to") Instant to);
}
