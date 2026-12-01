package com.commerce.pagopa.review.presentation;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.commerce.pagopa.global.response.ErrorCode;
import com.commerce.pagopa.identity.infrastructure.jwt.JwtTokenProvider;
import com.commerce.pagopa.review.application.ReviewService;
import com.commerce.pagopa.support.ControllerIntegrationTest;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// ControllerWithoutFilterSliceTest(addFilters = false)로는 검증할 수 없는 401을 실제 보안 필터 체인으로 검증한다.
@ControllerIntegrationTest
class ReviewQueryAuthIntegrationTest {

    private static final String MY_REVIEWS_URL = "/api/v1/reviews/me";
    private static final String SUMMARY_URL = "/api/v1/reviews/products/{productId}/summary";
    private static final Long PRODUCT_ID = 1L;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReviewService reviewService;

    @Test
    @DisplayName("내 리뷰 목록: Authorization 헤더가 없으면 401 AUTH_001")
    void getAllByUser_noToken_unauthorized() throws Exception {
        mockMvc.perform(get(MY_REVIEWS_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.getCode()));

        verifyNoInteractions(reviewService);
    }

    @Test
    @DisplayName("내 리뷰 목록: 형식이 잘못된 토큰이면 401 AUTH_003")
    void getAllByUser_malformedToken_unauthorized() throws Exception {
        mockMvc.perform(
                        get(MY_REVIEWS_URL)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.token.value")
                )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_TOKEN.getCode()));

        verifyNoInteractions(reviewService);
    }

    @Test
    @DisplayName("내 리뷰 목록: 다른 키로 서명된 토큰이면 401 AUTH_003")
    void getAllByUser_wrongSignatureToken_unauthorized() throws Exception {
        mockMvc.perform(
                        get(MY_REVIEWS_URL)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenSignedWithAnotherKey())
                )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_TOKEN.getCode()));

        verifyNoInteractions(reviewService);
    }

    @Test
    @DisplayName("평점 요약: Authorization 헤더가 없으면 401 AUTH_001")
    void getSummary_noToken_unauthorized() throws Exception {
        mockMvc.perform(get(SUMMARY_URL, PRODUCT_ID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.getCode()));

        verifyNoInteractions(reviewService);
    }

    @Test
    @DisplayName("평점 요약: 형식이 잘못된 토큰이면 401 AUTH_003")
    void getSummary_malformedToken_unauthorized() throws Exception {
        mockMvc.perform(
                        get(SUMMARY_URL, PRODUCT_ID)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.token.value")
                )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_TOKEN.getCode()));

        verifyNoInteractions(reviewService);
    }

    @Test
    @DisplayName("평점 요약: 다른 키로 서명된 토큰이면 401 AUTH_003")
    void getSummary_wrongSignatureToken_unauthorized() throws Exception {
        mockMvc.perform(
                        get(SUMMARY_URL, PRODUCT_ID)
                                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenSignedWithAnotherKey())
                )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.INVALID_TOKEN.getCode()));

        verifyNoInteractions(reviewService);
    }

    private String tokenSignedWithAnotherKey() {
        return new JwtTokenProvider(
                "another-jwt-secret-key-must-be-at-least-32-bytes-long",
                60_000L,
                60_000L
        ).generateAccessToken(1L, "user@test.com", List.of("ROLE_USER"));
    }
}
