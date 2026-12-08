package com.commerce.pagopa.identity.infrastructure.handler;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import tools.jackson.databind.json.JsonMapper;

import com.commerce.pagopa.global.response.ApiResponse;
import com.commerce.pagopa.global.response.ErrorCode;

@Slf4j
@Component
@RequiredArgsConstructor
public class ApiAccessDeniedHandler implements AccessDeniedHandler {

    private final JsonMapper jsonMapper;

    @Override
    public void handle(
            HttpServletRequest request,
            HttpServletResponse response,
            AccessDeniedException accessDeniedException
    ) throws IOException {
        if (response.isCommitted()) {
            return;
        }

        ErrorCode errorCode = ErrorCode.ACCESS_DENIED;

        log.warn(
                "[AccessDeniedHandler] path={}, errorCode={}, message={}",
                request.getRequestURI(),
                errorCode.getCode(),
                accessDeniedException.getMessage()
        );

        response.setStatus(
                errorCode.getHttpStatus()
                        .value()
        );
        response.setContentType("application/json;charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        response.getWriter()
                .write(jsonMapper.writeValueAsString(ApiResponse.error(errorCode)));
    }
}
