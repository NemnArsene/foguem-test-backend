package com.orderly.api.product.service;

import com.orderly.api.common.error.ApiException;
import com.orderly.api.common.error.ErrorCode;
import com.orderly.api.common.persistence.PageResponse;
import com.orderly.api.product.dto.ProductRequest;
import com.orderly.api.product.dto.ProductResponse;
import com.orderly.api.product.entity.Product;
import com.orderly.api.product.repository.ProductRepository;
import com.orderly.api.product.repository.ProductSpecifications;
import java.math.BigDecimal;
import java.util.List;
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
public class ProductService {

    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of("name", "price", "stock", "createdAt", "updatedAt");
    private static final int MAX_PAGE_SIZE = 100;

    private final ProductRepository productRepository;

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> listProducts(
            String search,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            int page,
            int size,
            String sort
    ) {
        validatePriceRange(minPrice, maxPrice);
        Pageable pageable = buildPageable(page, size, sort);
        Specification<Product> spec = ProductSpecifications.withFilters(search, minPrice, maxPrice);
        Page<ProductResponse> result = productRepository.findAll(spec, pageable).map(ProductResponse::from);
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public List<Product> findAllForExport(String search, BigDecimal minPrice, BigDecimal maxPrice, String sort, int maxRows) {
        validatePriceRange(minPrice, maxPrice);
        Specification<Product> spec = ProductSpecifications.withFilters(search, minPrice, maxPrice);
        Sort resolvedSort = parseSort(sort);
        Page<Product> page = productRepository.findAll(spec, PageRequest.of(0, maxRows + 1, resolvedSort));
        if (page.getNumberOfElements() > maxRows) {
            throw ApiException.badRequest(
                    ErrorCode.EXPORT_LIMIT_EXCEEDED,
                    "Export exceeds the maximum allowed rows (" + maxRows + "). Please narrow your filters."
            );
        }
        return page.getContent();
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(UUID id) {
        Product product = findActiveProduct(id);
        return ProductResponse.from(product);
    }

    @Transactional
    public ProductResponse createProduct(ProductRequest request) {
        String normalizedName = request.name().trim();
        if (productRepository.existsByNameIgnoreCase(normalizedName)) {
            throw ApiException.conflict(
                    ErrorCode.PRODUCT_ALREADY_EXISTS,
                    "A product with this name already exists."
            );
        }

        Product product = new Product();
        applyFields(product, normalizedName, request);
        Product saved = productRepository.save(product);
        log.info("Product created productId={} name={}", saved.getId(), saved.getName());
        return ProductResponse.from(saved);
    }

    @Transactional
    public ProductResponse updateProduct(UUID id, ProductRequest request) {
        Product product = findActiveProduct(id);
        String normalizedName = request.name().trim();
        if (productRepository.existsByNameIgnoreCaseAndIdNot(normalizedName, id)) {
            throw ApiException.conflict(
                    ErrorCode.PRODUCT_ALREADY_EXISTS,
                    "A product with this name already exists."
            );
        }

        applyFields(product, normalizedName, request);
        Product saved = productRepository.save(product);
        log.info("Product updated productId={} name={}", saved.getId(), saved.getName());
        return ProductResponse.from(saved);
    }

    @Transactional
    public void deleteProduct(UUID id) {
        Product product = findActiveProduct(id);
        productRepository.delete(product);
        log.info("Product soft-deleted productId={} name={}", product.getId(), product.getName());
    }

    private Product findActiveProduct(UUID id) {
        return productRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("Product not found."));
    }

    private void applyFields(Product product, String normalizedName, ProductRequest request) {
        product.setName(normalizedName);
        product.setDescription(normalizeDescription(request.description()));
        product.setPrice(request.price());
        product.setStock(request.stock());
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private void validatePriceRange(BigDecimal minPrice, BigDecimal maxPrice) {
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw ApiException.badRequest(
                    ErrorCode.VALIDATION_ERROR,
                    "minPrice cannot be greater than maxPrice."
            );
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
            throw ApiException.badRequest(
                    ErrorCode.VALIDATION_ERROR,
                    "Unsupported sort field: " + field
            );
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length > 1 && "desc".equalsIgnoreCase(parts[1].trim())) {
            direction = Sort.Direction.DESC;
        }
        return Sort.by(direction, field);
    }
}
