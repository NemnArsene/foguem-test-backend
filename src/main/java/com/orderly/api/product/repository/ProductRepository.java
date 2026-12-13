package com.orderly.api.product.repository;

import com.orderly.api.product.entity.Product;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, UUID>, JpaSpecificationExecutor<Product> {

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Product p WHERE p.id IN :ids ORDER BY p.id ASC")
    List<Product> findAllByIdInForUpdate(@Param("ids") Collection<UUID> ids);

    @Modifying
    @Query(value = "UPDATE products SET stock = stock + :quantity WHERE id = :id", nativeQuery = true)
    void restoreStockEvenIfDeleted(@Param("id") UUID id, @Param("quantity") int quantity);

    // ---------------------------------------------------------------------
    // Dashboard KPI aggregations (admin dashboard)
    // ---------------------------------------------------------------------

    @Query("SELECT COUNT(p) FROM Product p WHERE p.stock = 0")
    long countOutOfStock();

    @Query("SELECT COUNT(p) FROM Product p WHERE p.stock > 0 AND p.stock <= :threshold")
    long countLowStock(@Param("threshold") int threshold);
}
