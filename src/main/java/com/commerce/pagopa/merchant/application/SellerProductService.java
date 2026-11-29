package com.commerce.pagopa.merchant.application;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

import com.commerce.pagopa.catalog.api.*;
import com.commerce.pagopa.global.response.OffsetPageResponseDto;
import com.commerce.pagopa.merchant.application.dto.product.request.ProductAddStockRequestDto;
import com.commerce.pagopa.merchant.application.dto.product.request.ProductRegisterRequestDto;
import com.commerce.pagopa.merchant.domain.Seller;
import com.commerce.pagopa.merchant.domain.SellerRepository;

@Service
@RequiredArgsConstructor
public class SellerProductService {

    private final SellerRepository sellerRepository;
    private final ProductApi productApi;
    private final ProductStockApi productStockApi;
    private final CategoryQueryApi categoryQueryApi;

    @Transactional(readOnly = true)
    public OffsetPageResponseDto<ProductSummary> findAll(
            Long userId,
            Pageable pageable
    ) {
        Seller seller = sellerRepository.findByUserIdOrThrow(userId);

        return productApi.findAllByUserId(
                seller.getId(),
                pageable.getPageSize(),
                pageable.getPageNumber()
        );
    }

    @Transactional(readOnly = true)
    public ProductSummary find(Long productId) {
        return productApi.get(productId);
    }

    @Transactional
    public ProductSummary register(Long userId, ProductRegisterRequestDto requestDto) {
        Seller seller = sellerRepository.findByUserIdOrThrow(userId);

        return productApi.register(
                new ProductRegisterRequest(
                        seller.getId(),
                        requestDto.categoryId(),
                        requestDto.name(),
                        requestDto.description(),
                        requestDto.price(),
                        requestDto.stockQuantity(),
                        requestDto.imageUrls()
                )
        );
    }

    @Transactional
    public ProductStockResult addStock(Long productId, ProductAddStockRequestDto requestDto) {
        List<ProductStockResult> results = productStockApi
                .restoreStocks(
                        List.of(
                                new ProductStockRequest(
                                        productId,
                                        requestDto.quantity()
                                )
                        )
                );
        return results.getFirst();
    }

    @Transactional
    public ProductSummary hide(Long productId) {
        return productApi.hide(productId);
    }

    @Transactional
    public ProductSummary resume(Long productId) {
        return productApi.resume(productId);
    }

    @Transactional(readOnly = true)
    public List<CategoryOption> findCategoryOptions() {
        return categoryQueryApi.findProductCategoryOptions();
    }
}
