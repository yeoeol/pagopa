package com.commerce.pagopa.discovery.presentation;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import lombok.RequiredArgsConstructor;

import com.commerce.pagopa.discovery.application.SearchHistoryService;
import com.commerce.pagopa.discovery.application.dto.response.SearchHistoryResponseDto;
import com.commerce.pagopa.global.response.ApiResponse;
import com.commerce.pagopa.identity.api.CurrentUser;
import com.commerce.pagopa.identity.api.UserIdentity;

@Tag(
        name = "SEARCH HISTORY API",
        description = "검색 기록 관리 API"
)
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/search-histories")
public class SearchHistoryController {

    private final SearchHistoryService searchHistoryService;

    @Operation(
            summary = "검색 기록 조회",
            description = "검색 기록을 조회합니다."
    )
    @GetMapping
    public ResponseEntity<ApiResponse<List<SearchHistoryResponseDto>>> getHistories(
            @Parameter(hidden = true)
            @CurrentUser UserIdentity user
    ) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        searchHistoryService.getHistories(
                                user.userId(),
                                user.sessionId()
                        )
                )
        );
    }

    @Operation(
            summary = "검색 기록 단건 삭제",
            description = "검색 기록을 단건 삭제합니다."
    )
    @DeleteMapping("/{searchHistoryId}")
    public ResponseEntity<ApiResponse<Void>> deleteHistory(
            @Parameter(hidden = true)
            @CurrentUser UserIdentity user,
            @PathVariable("searchHistoryId") Long searchHistoryId
    ) {
        searchHistoryService.delete(
                searchHistoryId,
                user.userId(),
                user.sessionId()
        );
        return ResponseEntity.ok(ApiResponse.ok());
    }

    @Operation(
            summary = "검색 기록 전체 삭제",
            description = "검색 기록을 전체 삭제합니다."
    )
    @DeleteMapping
    public ResponseEntity<ApiResponse<Void>> deleteAllHistories(
            @Parameter(hidden = true)
            @CurrentUser UserIdentity user
    ) {
        searchHistoryService.deleteAll(
                user.userId(),
                user.sessionId()
        );
        return ResponseEntity.ok(ApiResponse.ok());
    }
}
