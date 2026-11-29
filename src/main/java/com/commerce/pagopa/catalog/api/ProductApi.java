package com.commerce.pagopa.catalog.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.commerce.pagopa.global.response.OffsetPageResponseDto;

public interface ProductApi {
    boolean existsById(Long productId);

    Map<Long, ProductSummary> findAllByIds(Collection<Long> productIds);

    ProductSummary get(Long productId);

    ProductSummary register(ProductRegisterRequest request);

    ProductSummary hide(Long productId);

    ProductSummary resume(Long productId);

    OffsetPageResponseDto<ProductSummary> findAllByUserId(Long sellerId, int pageSize, int pageNumber);

    List<ProductSummary> findCandidatesByKeyword(String keyword, Collection<Long> excludedProductIds, int limit);

    List<ProductSummary> findDefaultProducts(Collection<Long> excludedProductIds, int limit);
}
