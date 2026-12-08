package com.commerce.pagopa.assistant.knowledge.presentation.admin;

import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.commerce.pagopa.assistant.knowledge.application.AssistantKnowledgeSyncService;
import com.commerce.pagopa.global.response.ErrorCode;
import com.commerce.pagopa.identity.application.JwtAuthenticationService;
import com.commerce.pagopa.identity.domain.RoleCode;
import com.commerce.pagopa.identity.infrastructure.jwt.AuthenticatedUser;
import com.commerce.pagopa.identity.infrastructure.jwt.JwtTokenProvider;
import com.commerce.pagopa.support.ControllerIntegrationTest;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 실제 보안 필터 체인(API 체인, stateless JWT)으로 관리자 지식 동기화 인가를 검증한다.
@ControllerIntegrationTest
class AssistantKnowledgeAdminAuthIntegrationTest {

    private static final String SYNC_URL = "/api/v1/admin/assistant/knowledge/sync";
    private static final Long USER_ID = 1L;
    private static final String EMAIL = "u@test.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private JwtAuthenticationService jwtAuthenticationService;

    @MockitoBean
    private AssistantKnowledgeSyncService assistantKnowledgeSyncService;

    private String tokenWithRole(RoleCode roleCode) {
        given(jwtAuthenticationService.loadActiveUser(USER_ID))
                .willReturn(new AuthenticatedUser(USER_ID, EMAIL, Set.of(roleCode)));
        return "Bearer " + jwtTokenProvider.generateAccessToken(USER_ID, EMAIL, List.of(roleCode.name()));
    }

    @Test
    @DisplayName("토큰이 없으면 401 AUTH_001")
    void syncAll_noToken_unauthorized() throws Exception {
        mockMvc.perform(post(SYNC_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.UNAUTHORIZED.getCode()));

        verifyNoInteractions(assistantKnowledgeSyncService);
    }

    @Test
    @DisplayName("ROLE_USER 토큰은 403 COMMON_005")
    void syncAll_roleUser_forbidden() throws Exception {
        mockMvc.perform(post(SYNC_URL).header(HttpHeaders.AUTHORIZATION, tokenWithRole(RoleCode.ROLE_USER)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        verifyNoInteractions(assistantKnowledgeSyncService);
    }

    @Test
    @DisplayName("ROLE_ADMIN 토큰은 CSRF 토큰 없이도 204이고 syncAll이 호출된다")
    void syncAll_roleAdminWithoutCsrf_noContent() throws Exception {
        mockMvc.perform(post(SYNC_URL).header(HttpHeaders.AUTHORIZATION, tokenWithRole(RoleCode.ROLE_ADMIN)))
                .andExpect(status().isNoContent());

        verify(assistantKnowledgeSyncService).syncAll();
    }
}
