package com.commerce.pagopa.discovery.presentation;

import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.commerce.pagopa.discovery.application.SearchHistoryService;
import com.commerce.pagopa.identity.application.JwtAuthenticationService;
import com.commerce.pagopa.identity.domain.RoleCode;
import com.commerce.pagopa.identity.infrastructure.jwt.AuthenticatedUser;
import com.commerce.pagopa.identity.infrastructure.jwt.JwtTokenProvider;
import com.commerce.pagopa.support.ControllerIntegrationTest;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 비로그인(anonymousUser principal) 요청이 500 없이 게스트 세션으로 처리되는지 실제 보안 필터 체인으로 검증한다.
@ControllerIntegrationTest
class SearchHistoryAnonymousIntegrationTest {

    private static final String URL = "/api/v1/search-histories";
    private static final Long USER_ID = 1L;
    private static final String EMAIL = "u@test.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private JwtAuthenticationService jwtAuthenticationService;

    @MockitoBean
    private SearchHistoryService searchHistoryService;

    @Test
    @DisplayName("비로그인 목록 조회는 200이며 게스트 세션 ID로 조회한다")
    void getHistories_anonymous_ok() throws Exception {
        mockMvc.perform(get(URL))
                .andExpect(status().isOk());

        verify(searchHistoryService).getHistories(isNull(), argThat(s -> s != null && !s.isBlank()));
    }

    @Test
    @DisplayName("비로그인 단건 삭제는 200이며 게스트 세션 ID로 삭제한다")
    void deleteHistory_anonymous_ok() throws Exception {
        mockMvc.perform(delete(URL + "/{id}", 5L))
                .andExpect(status().isOk());

        verify(searchHistoryService).delete(eq(5L), isNull(), argThat(s -> s != null && !s.isBlank()));
    }

    @Test
    @DisplayName("비로그인 전체 삭제는 200이며 게스트 세션 ID로 삭제한다")
    void deleteAllHistories_anonymous_ok() throws Exception {
        mockMvc.perform(delete(URL))
                .andExpect(status().isOk());

        verify(searchHistoryService).deleteAll(isNull(), argThat(s -> s != null && !s.isBlank()));
    }

    @Test
    @DisplayName("로그인 사용자 목록 조회는 userId로 조회한다")
    void getHistories_user_ok() throws Exception {
        given(jwtAuthenticationService.loadActiveUser(USER_ID))
                .willReturn(new AuthenticatedUser(USER_ID, EMAIL, Set.of(RoleCode.ROLE_USER)));
        String token = "Bearer " + jwtTokenProvider.generateAccessToken(
                USER_ID, EMAIL, List.of(RoleCode.ROLE_USER.name()));

        mockMvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk());

        verify(searchHistoryService).getHistories(eq(USER_ID), isNull());
    }
}
