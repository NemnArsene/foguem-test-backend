package com.orderly.api.product.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.orderly.api.common.config.AppProperties;
import com.orderly.api.common.error.ApiException;
import com.orderly.api.common.error.ErrorCode;
import com.orderly.api.product.dto.ProductImageUploadResponse;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Service
@RequiredArgsConstructor
public class CloudinaryService {

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024L * 1024L;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg",
            "image/png",
            "image/webp",
            "image/gif"
    );

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public ProductImageUploadResponse uploadProductImage(MultipartFile file) {
        validateImageFile(file);

        AppProperties.ResolvedCloudinary config = resolveOrThrow();
        long timestamp = Instant.now().getEpochSecond();

        Map<String, String> paramsToSign = new TreeMap<>();
        paramsToSign.put("folder", config.folder());
        paramsToSign.put("timestamp", String.valueOf(timestamp));

        String signature = sign(paramsToSign, config.apiSecret());
        String boundary = "----OrderlyBoundary" + UUID.randomUUID().toString().replace("-", "");

        try {
            byte[] body = buildMultipartBody(
                    boundary,
                    file.getBytes(),
                    sanitizeFilename(file.getOriginalFilename()),
                    file.getContentType(),
                    config.apiKey(),
                    String.valueOf(timestamp),
                    signature,
                    config.folder()
            );

            URI endpoint = URI.create("https://api.cloudinary.com/v1_1/" + config.cloudName() + "/image/upload");
            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.error("Cloudinary upload failed status={} body={}", response.statusCode(), response.body());
                throw new ApiException(
                        HttpStatus.BAD_GATEWAY,
                        ErrorCode.INTERNAL_ERROR,
                        "Failed to upload image to Cloudinary."
                );
            }

            JsonNode json = objectMapper.readTree(response.body());
            String secureUrl = json.path("secure_url").asText(null);
            String publicId = json.path("public_id").asText(null);
            if (secureUrl == null || publicId == null) {
                throw new ApiException(
                        HttpStatus.BAD_GATEWAY,
                        ErrorCode.INTERNAL_ERROR,
                        "Cloudinary returned an incomplete upload response."
                );
            }

            log.info("Uploaded product image to Cloudinary publicId={}", publicId);
            return new ProductImageUploadResponse(secureUrl, publicId);
        } catch (ApiException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.BAD_GATEWAY, ErrorCode.INTERNAL_ERROR, "Image upload interrupted.");
        } catch (IOException ex) {
            log.error("Cloudinary upload IO error: {}", ex.getMessage(), ex);
            throw new ApiException(HttpStatus.BAD_GATEWAY, ErrorCode.INTERNAL_ERROR, "Image upload failed.");
        }
    }

    public void deleteImageQuietly(String publicId) {
        if (publicId == null || publicId.isBlank()) {
            return;
        }
        AppProperties.ResolvedCloudinary config = appProperties.cloudinary() != null
                ? appProperties.cloudinary().resolve()
                : null;
        if (config == null || !config.isConfigured()) {
            return;
        }

        long timestamp = Instant.now().getEpochSecond();
        Map<String, String> paramsToSign = new TreeMap<>();
        paramsToSign.put("public_id", publicId);
        paramsToSign.put("timestamp", String.valueOf(timestamp));
        String signature = sign(paramsToSign, config.apiSecret());

        String boundary = "----OrderlyBoundary" + UUID.randomUUID().toString().replace("-", "");
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            writeField(out, boundary, "public_id", publicId);
            writeField(out, boundary, "api_key", config.apiKey());
            writeField(out, boundary, "timestamp", String.valueOf(timestamp));
            writeField(out, boundary, "signature", signature);
            out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            URI endpoint = URI.create("https://api.cloudinary.com/v1_1/" + config.cloudName() + "/image/destroy");
            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                log.info("Deleted old Cloudinary image publicId={}", publicId);
            } else {
                log.warn("Failed to delete Cloudinary image publicId={} status={}", publicId, response.statusCode());
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ex) {
            log.warn("Error deleting Cloudinary image publicId={}: {}", publicId, ex.getMessage());
        }
    }

    void validateImageFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_ERROR, "Image file is required.");
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw ApiException.badRequest(ErrorCode.VALIDATION_ERROR, "Image file must not exceed 5 MB.");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase())) {
            throw ApiException.badRequest(
                    ErrorCode.VALIDATION_ERROR,
                    "Unsupported image type. Allowed types: JPEG, PNG, WebP, GIF."
            );
        }
    }

    static String sign(Map<String, String> sortedParams, String apiSecret) {
        StringBuilder payload = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, String> entry : sortedParams.entrySet()) {
            if (!first) {
                payload.append('&');
            }
            payload.append(entry.getKey()).append('=').append(entry.getValue());
            first = false;
        }
        payload.append(apiSecret);

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest(payload.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-1 algorithm unavailable", ex);
        }
    }

    private AppProperties.ResolvedCloudinary resolveOrThrow() {
        AppProperties.ResolvedCloudinary resolved = appProperties.cloudinary() != null
                ? appProperties.cloudinary().resolve()
                : null;
        if (resolved == null || !resolved.isConfigured()) {
            throw new ApiException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    ErrorCode.INTERNAL_ERROR,
                    "Cloudinary image storage is not configured."
            );
        }
        return resolved;
    }

    private byte[] buildMultipartBody(
            String boundary,
            byte[] fileBytes,
            String filename,
            String contentType,
            String apiKey,
            String timestamp,
            String signature,
            String folder
    ) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeField(out, boundary, "api_key", apiKey);
        writeField(out, boundary, "timestamp", timestamp);
        writeField(out, boundary, "signature", signature);
        writeField(out, boundary, "folder", folder);

        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"file\"; filename=\"" + filename + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Type: " + (contentType != null ? contentType : "application/octet-stream") + "\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(fileBytes);
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
        out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    private void writeField(ByteArrayOutputStream out, String boundary, String name, String value) throws IOException {
        out.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(("Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write((value + "\r\n").getBytes(StandardCharsets.UTF_8));
    }

    private String sanitizeFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return "product-image";
        }
        return originalFilename.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
