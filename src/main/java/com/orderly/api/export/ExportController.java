package com.orderly.api.export;

import com.orderly.api.common.config.AppProperties;
import com.orderly.api.common.error.ApiException;
import com.orderly.api.common.error.ErrorCode;
import com.orderly.api.order.dto.OrderFilter;
import com.orderly.api.order.entity.Order;
import com.orderly.api.order.entity.OrderStatus;
import com.orderly.api.order.service.OrderService;
import com.orderly.api.product.entity.Product;
import com.orderly.api.product.service.ProductService;
import com.orderly.api.user.entity.Client;
import com.orderly.api.user.entity.Region;
import com.orderly.api.user.entity.User;
import com.orderly.api.user.entity.UserRole;
import com.orderly.api.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.DecimalMin;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@Validated
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Exports", description = "Admin XLSX and PDF exports")
public class ExportController {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);
    private static final MediaType XLSX_MEDIA_TYPE =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ProductService productService;
    private final OrderService orderService;
    private final UserService userService;
    private final XlsxWriter xlsxWriter;
    private final PdfWriterHelper pdfWriter;
    private final AppProperties appProperties;

    @GetMapping("/products/export")
    @PreAuthorize("hasAuthority('PRODUCT:EXPORT')")
    @Operation(summary = "Export filtered products as XLSX or PDF (ADMIN)")
    public ResponseEntity<byte[]> exportProducts(
            @RequestParam(defaultValue = "xlsx") String format,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) @DecimalMin("0.00") BigDecimal minPrice,
            @RequestParam(required = false) @DecimalMin("0.00") BigDecimal maxPrice,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        List<Product> products = productService.findAllForExport(
                search, minPrice, maxPrice, sort, appProperties.export().maxRows());

        TabularExport export = new TabularExport(
                "Orderly Products",
                List.of("Name", "Description", "Price (XAF)", "Stock", "Created At"),
                products.stream()
                        .map(p -> List.of(
                                TabularExport.safeCell(p.getName()),
                                TabularExport.safeCell(p.getDescription()),
                                p.getPrice().toPlainString(),
                                String.valueOf(p.getStock()),
                                DATE_FORMAT.format(p.getCreatedAt())
                        ))
                        .toList()
        );
        log.info("Products export generated format={} count={}", format, products.size());
        return renderExport(export, format, "products");
    }

    @GetMapping("/orders/export")
    @PreAuthorize("hasAuthority('ORDER:EXPORT')")
    @Operation(summary = "Export filtered orders as XLSX or PDF (ADMIN)")
    public ResponseEntity<byte[]> exportOrders(
            @RequestParam(defaultValue = "xlsx") String format,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Region region,
            @RequestParam(required = false) Instant dateFrom,
            @RequestParam(required = false) Instant dateTo,
            @RequestParam(required = false) @DecimalMin("0.00") BigDecimal minAmount,
            @RequestParam(required = false) @DecimalMin("0.00") BigDecimal maxAmount,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        OrderStatus parsedStatus = status != null ? OrderStatus.fromCode(status) : null;
        OrderFilter filter = new OrderFilter(null, parsedStatus, region, dateFrom, dateTo, minAmount, maxAmount, search);
        List<Order> orders = orderService.findAllForExport(filter, sort, appProperties.export().maxRows());

        TabularExport export = new TabularExport(
                "Orderly Orders",
                List.of("Order No", "Client", "Region", "Created At", "Amount (XAF)", "Status"),
                orders.stream()
                        .map(o -> List.of(
                                o.getOrderNumber(),
                                o.getClient() != null ? o.getClient().getFullName() : "Deleted client",
                                o.getRegion().name(),
                                DATE_FORMAT.format(o.getCreatedAt()),
                                o.getTotalAmount().toPlainString(),
                                o.getStatus().name() + " (" + o.getStatus().getCode() + ")"
                        ))
                        .toList()
        );
        log.info("Orders export generated format={} count={}", format, orders.size());
        return renderExport(export, format, "orders");
    }

    @GetMapping("/users/export")
    @PreAuthorize("hasAuthority('USER:EXPORT')")
    @Operation(summary = "Export filtered users as XLSX or PDF (ADMIN)")
    public ResponseEntity<byte[]> exportUsers(
            @RequestParam(defaultValue = "xlsx") String format,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UserRole role,
            @RequestParam(defaultValue = "createdAt,desc") String sort
    ) {
        List<User> users = userService.findAllForExport(search, role, sort, appProperties.export().maxRows());

        TabularExport export = new TabularExport(
                "Orderly Users",
                List.of("Full Name", "Email", "Role", "Phone", "Region", "Created At"),
                users.stream()
                        .map(u -> {
                            String phone = u instanceof Client c ? TabularExport.safeCell(c.getPhone()) : "";
                            String region = u instanceof Client c && c.getRegion() != null ? c.getRegion().name() : "";
                            return List.of(
                                    u.getFullName(),
                                    u.getEmail(),
                                    u.getRole().name(),
                                    phone,
                                    region,
                                    DATE_FORMAT.format(u.getCreatedAt())
                            );
                        })
                        .toList()
        );
        log.info("Users export generated format={} count={}", format, users.size());
        return renderExport(export, format, "users");
    }

    private ResponseEntity<byte[]> renderExport(TabularExport export, String format, String filePrefix) {
        String normalized = format == null ? "" : format.trim().toLowerCase(Locale.ROOT);
        byte[] content;
        MediaType mediaType;
        String extension;

        switch (normalized) {
            case "xlsx" -> {
                content = xlsxWriter.write(export);
                mediaType = XLSX_MEDIA_TYPE;
                extension = "xlsx";
            }
            case "pdf" -> {
                content = pdfWriter.write(export);
                mediaType = MediaType.APPLICATION_PDF;
                extension = "pdf";
            }
            default -> throw ApiException.badRequest(
                    ErrorCode.VALIDATION_ERROR,
                    "Unsupported export format '" + format + "'. Expected 'xlsx' or 'pdf'."
            );
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(mediaType);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filePrefix + "-export." + extension).build());
        return ResponseEntity.ok().headers(headers).body(content);
    }
}
