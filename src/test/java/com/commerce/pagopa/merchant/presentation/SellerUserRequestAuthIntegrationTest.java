package com.commerce.pagopa.merchant.presentation;

import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.commerce.pagopa.global.response.ErrorCode;
import com.commerce.pagopa.identity.application.JwtAuthenticationService;
import com.commerce.pagopa.identity.domain.RoleCode;
import com.commerce.pagopa.identity.infrastructure.jwt.AuthenticatedUser;
import com.commerce.pagopa.identity.infrastructure.jwt.JwtTokenProvider;
import com.commerce.pagopa.merchant.application.SellerProductService;
import com.commerce.pagopa.merchant.application.SellerUserService;
import com.commerce.pagopa.support.ControllerIntegrationTest;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 실제 보안 필터 체인으로 POST /api/v1/sellers/request 인가(USER 허용, 그 외 거부)를 검증한다.
@ControllerIntegrationTest
class SellerUserRequestAuthIntegrationTest {

    private static final String REQUEST_URL = "/api/v1/sellers/request";
    private static final String HIDE_URL = "/api/v1/sellers/products/{productId}";
    private static final Long USER_ID = 1L;
    private static final String EMAIL = "u@test.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private JwtAuthenticationService jwtAuthenticationService;

    @MockitoBean
    private SellerUserService sellerUserService;

    @MockitoBean
    private SellerProductService sellerProductService;

    private String tokenWithRole(RoleCode roleCode) {
        given(jwtAuthenticationService.loadActiveUser(USER_ID))
                .willReturn(new AuthenticatedUser(USER_ID, EMAIL, Set.of(roleCode)));
        return "Bearer " + jwtTokenProvider.generateAccessToken(USER_ID, EMAIL, List.of(roleCode.name()));
    }

    @Test
    @DisplayName("ROLE_USER는 판매자 승급 요청에 200을 받는다")
    void requestSeller_roleUser_ok() throws Exception {
        mockMvc.perform(post(REQUEST_URL).header(HttpHeaders.AUTHORIZATION, tokenWithRole(RoleCode.ROLE_USER)))
                .andExpect(status().isOk());

        verify(sellerUserService).request(USER_ID);
    }

    @Test
    @DisplayName("토큰이 없으면 401 AUTH_001")
    void requestSeller_noToken_unauthorized() throws Exception {
        mockMvc.perform(post(REQUEST_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.getCode()));

        verifyNoInteractions(sellerUserService);
    }

    @Test
    @DisplayName("ROLE_ADMIN만 가진 사용자는 403")
    void requestSeller_roleAdminOnly_forbidden() throws Exception {
        mockMvc.perform(post(REQUEST_URL).header(HttpHeaders.AUTHORIZATION, tokenWithRole(RoleCode.ROLE_ADMIN)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        verifyNoInteractions(sellerUserService);
    }

    @Test
    @DisplayName("ROLE_SELLER만 가진 사용자는 403")
    void requestSeller_roleSellerOnly_forbidden() throws Exception {
        mockMvc.perform(post(REQUEST_URL).header(HttpHeaders.AUTHORIZATION, tokenWithRole(RoleCode.ROLE_SELLER)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        verifyNoInteractions(sellerUserService);
    }

    @Test
    @DisplayName("회귀: ROLE_USER는 다른 /api/v1/sellers/** 경로에 403")
    void hideProduct_roleUser_forbidden() throws Exception {
        mockMvc.perform(patch(HIDE_URL, 10L).header(HttpHeaders.AUTHORIZATION, tokenWithRole(RoleCode.ROLE_USER)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        verifyNoInteractions(sellerProductService);
    }
}
