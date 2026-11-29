package com.commerce.pagopa.merchant.presentation;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.commerce.pagopa.global.response.ErrorCode;
import com.commerce.pagopa.identity.infrastructure.jwt.JwtTokenProvider;
import com.commerce.pagopa.merchant.application.SellerProductService;
import com.commerce.pagopa.support.testcontainers.MySqlIntegrationTest;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// ControllerSliceTest(addFilters = false)로는 검증할 수 없는 401을 실제 보안 필터 체인으로 검증한다.
@SpringBootTest
@AutoConfigureMockMvc
@MySqlIntegrationTest
class SellerProductHideAuthIntegrationTest {

    private static final String HIDE_URL = "/api/v1/sellers/products/{productId}";
    private static final Long PRODUCT_ID = 10L;

    @Autowired
    private MockMvc mockMvc;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @MockitoBean
    private SellerProductService sellerProductService;

    @Test
    @DisplayName("Authorization 헤더가 없으면 401 AUTH_001")
    void hideProduct_noToken_unauthorized() throws Exception {
        mockMvc.perform(patch(HIDE_URL, PRODUCT_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.getCode()));

        verifyNoInteractions(sellerProductService);
    }

    @Test
    @DisplayName("형식이 잘못된 토큰이면 401 AUTH_003")
    void hideProduct_malformedToken_unauthorized() throws Exception {
        mockMvc.perform(
                        patch(HIDE_URL, PRODUCT_ID)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.token.value")
                )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_TOKEN.getCode()));

        verifyNoInteractions(sellerProductService);
    }

    @Test
    @DisplayName("다른 키로 서명된 토큰이면 401 AUTH_003")
    void hideProduct_wrongSignatureToken_unauthorized() throws Exception {
        String token = new JwtTokenProvider(
                "another-jwt-secret-key-must-be-at-least-32-bytes-long",
                60_000L,
                60_000L
        ).generateAccessToken(1L, "seller@test.com", List.of("ROLE_SELLER"));

        mockMvc.perform(
                        patch(HIDE_URL, PRODUCT_ID)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_TOKEN.getCode()));

        verifyNoInteractions(sellerProductService);
    }

    @Test
    @DisplayName("만료된 토큰이면 401 AUTH_004")
    void hideProduct_expiredToken_unauthorized() throws Exception {
        // 같은 비밀키로 만료 시각이 과거인 토큰을 만든다.
        String token = new JwtTokenProvider(jwtSecret, -60_000L, -60_000L)
                .generateAccessToken(1L, "seller@test.com", List.of("ROLE_SELLER"));

        mockMvc.perform(
                        patch(HIDE_URL, PRODUCT_ID)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.EXPIRED_TOKEN.getCode()));

        verifyNoInteractions(sellerProductService);
    }
}
