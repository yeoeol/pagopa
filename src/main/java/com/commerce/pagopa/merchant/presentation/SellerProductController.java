package com.commerce.pagopa.merchant.presentation;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import org.springdoc.core.annotations.ParameterObject;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import lombok.RequiredArgsConstructor;

import com.commerce.pagopa.catalog.api.ProductStockResult;
import com.commerce.pagopa.catalog.api.ProductSummary;
import com.commerce.pagopa.global.response.ApiResponse;
import com.commerce.pagopa.global.response.OffsetPageResponseDto;
import com.commerce.pagopa.merchant.application.SellerProductService;
import com.commerce.pagopa.merchant.application.dto.product.request.ProductAddStockRequestDto;
import com.commerce.pagopa.merchant.application.dto.product.request.ProductRegisterRequestDto;

@Tag(
        name = "SELLER PRODUCT API",
        description = "판매자 - 상품 관리 API"
)
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/sellers/products")
public class SellerProductController {

    private final SellerProductService sellerProductService;

    @Operation(
            summary = "판매자 상품 목록 조회",
            description = "판매자 본인 상품 목록을 조회합니다."
    )
    @GetMapping
    public ResponseEntity<ApiResponse<OffsetPageResponseDto<ProductSummary>>> getSellerProducts(
            @AuthenticationPrincipal(expression = "userId") Long userId,
            @ParameterObject
            @PageableDefault(
                    size = 10,
                    page = 0,
                    sort = "createdAt"
            ) Pageable pageable
    ) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        sellerProductService.findAll(
                                userId,
                                pageable
                        )
                )
        );
    }

    @Operation(
            summary = "판매자 상품 상세 조회",
            description = "판매자 본인의 특정 상품을 조회합니다."
    )
    @GetMapping("/{productId}")
    @PreAuthorize("@sellerProductOwnerValidator.isOwner(#productId, principal.userId)")
    public ResponseEntity<ApiResponse<ProductSummary>> getSellerProduct(@PathVariable("productId") Long productId) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        sellerProductService.find(productId)
                )
        );
    }

    @Operation(
            summary = "판매자 상품 등록",
            description = "판매자 상품을 등록합니다."
    )
    @PostMapping
    public ResponseEntity<ApiResponse<ProductSummary>> register(
            @AuthenticationPrincipal(expression = "userId") Long userId,
            @Valid @RequestBody ProductRegisterRequestDto requestDto
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        ApiResponse.ok(
                                sellerProductService.register(
                                        userId,
                                        requestDto
                                )
                        )
                );
    }

    @Operation(
            summary = "판매자 상품 숨김",
            description = "상품을 등록한 판매자가 상품 상태를 숨김(HIDDEN)으로 변경합니다. 요청 바디는 없습니다."
    )
    @PatchMapping("/{productId}")
    @PreAuthorize("@sellerProductOwnerValidator.isOwner(#productId, principal.userId)")
    public ResponseEntity<ApiResponse<ProductSummary>> hide(@PathVariable("productId") @Positive Long productId) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        sellerProductService.hide(productId)
                )
        );
    }

    @Operation(
            summary = "판매자 상품 품절 해제",
            description = "상품을 등록한 판매자가 품절(SOLD_OUT) 상품을 판매중(ACTIVE)으로 변경합니다. 재고가 1 이상이어야 하며, 요청 바디는 없습니다."
    )
    @PatchMapping("/{productId}/resume")
    @PreAuthorize("@sellerProductOwnerValidator.isOwner(#productId, principal.userId)")
    public ResponseEntity<ApiResponse<ProductSummary>> resume(@PathVariable("productId") @Positive Long productId) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        sellerProductService.resume(productId)
                )
        );
    }

    @Operation(
            summary = "판매자 상품 재고 추가",
            description = "특정 판매자 상품의 재고를 추가합니다."
    )
    @PatchMapping("/{productId}/stock")
    @PreAuthorize("@sellerProductOwnerValidator.isOwner(#productId, principal.userId)")
    public ResponseEntity<ApiResponse<ProductStockResult>> addStock(
            @PathVariable("productId") Long productId,
            @Valid @RequestBody ProductAddStockRequestDto requestDto
    ) {
        return ResponseEntity.ok(
                ApiResponse.ok(
                        sellerProductService.addStock(
                                productId,
                                requestDto
                        )
                )
        );
    }
}
