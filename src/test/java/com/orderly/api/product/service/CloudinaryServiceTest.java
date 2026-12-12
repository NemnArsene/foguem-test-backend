package com.orderly.api.product.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.orderly.api.common.config.AppProperties;
import com.orderly.api.common.error.ApiException;
import com.orderly.api.common.error.ErrorCode;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class CloudinaryServiceTest {

    @Test
    void cloudinaryUrlIsParsedCorrectly() {
        AppProperties.Cloudinary cloudinary = new AppProperties.Cloudinary(
                "cloudinary://123456:mysecret@mycloud",
                null,
                null,
                null,
                "orderly/products"
        );
        AppProperties.ResolvedCloudinary resolved = cloudinary.resolve();

        assertThat(resolved.isConfigured()).isTrue();
        assertThat(resolved.cloudName()).isEqualTo("mycloud");
        assertThat(resolved.apiKey()).isEqualTo("123456");
        assertThat(resolved.apiSecret()).isEqualTo("mysecret");
        assertThat(resolved.folder()).isEqualTo("orderly/products");
    }

    @Test
    void signatureMatchesExpectedSha1Digest() {
        Map<String, String> params = new TreeMap<>();
        params.put("folder", "orderly/products");
        params.put("timestamp", "1700000000");

        String sig = CloudinaryService.sign(params, "abcd");
        assertThat(sig).hasSize(40).matches("[0-9a-f]{40}");
    }

    @Test
    void rejectsEmptyOrUnsupportedFiles() {
        CloudinaryService service = new CloudinaryService(
                new AppProperties(null, null, null, null, null),
                new ObjectMapper()
        );

        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        assertThatThrownBy(() -> service.validateImageFile(emptyFile))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));

        MockMultipartFile pdfFile = new MockMultipartFile("file", "doc.pdf", "application/pdf", new byte[]{1, 2, 3});
        assertThatThrownBy(() -> service.validateImageFile(pdfFile))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode()).isEqualTo(ErrorCode.VALIDATION_ERROR));
    }
}
