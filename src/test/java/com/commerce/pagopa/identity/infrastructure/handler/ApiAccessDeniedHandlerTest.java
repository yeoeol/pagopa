package com.commerce.pagopa.identity.infrastructure.handler;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.commerce.pagopa.global.response.ErrorCode;

import static org.assertj.core.api.Assertions.assertThat;

class ApiAccessDeniedHandlerTest {

    private final JsonMapper jsonMapper = new JsonMapper();
    private final ApiAccessDeniedHandler accessDeniedHandler = new ApiAccessDeniedHandler(jsonMapper);

    @Test
    void handle_returnsForbiddenResponse() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST",
                "/api/v1/sellers/request"
        );
        MockHttpServletResponse response = new MockHttpServletResponse();

        accessDeniedHandler.handle(
                request,
                response,
                new AccessDeniedException("Access Denied")
        );

        JsonNode body = jsonMapper.readTree(response.getContentAsString());

        assertThat(response.getStatus()).isEqualTo(
                ErrorCode.ACCESS_DENIED.getHttpStatus()
                        .value()
        );
        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(
                body.get("success")
                        .asBoolean()
        ).isFalse();
        assertThat(
                body.get("error")
                        .get("code")
                        .asString()
        ).isEqualTo(ErrorCode.ACCESS_DENIED.getCode());
        assertThat(
                body.get("error")
                        .get("message")
                        .asString()
        ).isEqualTo(ErrorCode.ACCESS_DENIED.getMessage());
    }

    @Test
    void handle_writesNothing_whenResponseIsCommitted() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "POST",
                "/api/v1/sellers/request"
        );
        MockHttpServletResponse response = new MockHttpServletResponse();
        response.setCommitted(true);

        accessDeniedHandler.handle(
                request,
                response,
                new AccessDeniedException("Access Denied")
        );

        assertThat(response.getContentAsString()).isEmpty();
    }
}
