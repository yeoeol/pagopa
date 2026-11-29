package com.commerce.pagopa.catalog.application;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

import com.commerce.pagopa.catalog.api.ProductApi;
import com.commerce.pagopa.catalog.api.ProductRegisterRequest;
import com.commerce.pagopa.catalog.api.ProductSummary;
import com.commerce.pagopa.catalog.domain.*;
import com.commerce.pagopa.global.exception.BusinessException;
import com.commerce.pagopa.global.response.ErrorCode;
import com.commerce.pagopa.global.response.OffsetPageResponseDto;


@Service
@RequiredArgsConstructor
public class ProductApiService implements ProductApi {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;

    private static final int MIN_RECOMMENDATION_LIMIT = 1;
    private static final int MAX_RECOMMENDATION_LIMIT = 100;

    @Override
    @Transactional(readOnly = true)
    public boolean existsById(Long productId) {
        return productRepository.existsById(productId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ProductSummary> findAllByIds(Collection<Long> productIds) {
        Map<Long, ProductSummary> productSummary = new HashMap<>();

        List<Product> products = productRepository.findByIdIn(productIds);
        products.forEach(
                product -> productSummary.put(
                        product.getId(),
                        toSummary(product)
                )
        );

        return productSummary;
    }

    @Override
    @Transactional(readOnly = true)
    public ProductSummary get(Long productId) {
        Product product = productRepository.findByIdOrThrow(productId);
        return toSummary(product);
    }

    @Override
    @Transactional
    public ProductSummary register(ProductRegisterRequest request) {
        Category category = categoryRepository.findByIdOrThrow(request.categoryId());

        Product product = Product.create(
                request.name(),
                request.description(),
                request.price(),
                request.stockQuantity(),
                category,
                request.sellerId()
        );

        for (int i = 0; i < request.imageUrls().size(); i++) {
            boolean isThumbnail = (i == 0);
            ProductImage productImage = ProductImage.create(
                    request.imageUrls()
                            .get(i),
                    i + 1,
                    isThumbnail,
                    product
            );
            product.addImage(productImage);
        }

        return toSummary(productRepository.save(product));
    }

    @Override
    @Transactional
    public ProductSummary hide(Long productId) {
        // 재고 차감·복구(findByIdForUpdate)와 같은 락으로 직렬화해 status 덮어쓰기(lost update)를 막는다
        Product product = productRepository.findByIdForUpdateOrThrow(productId);
        product.hide();
        return toSummary(product);
    }

    @Override
    @Transactional
    public ProductSummary resume(Long productId) {
        // hide와 같이 재고 차감·복구 락으로 직렬화해 재고 확인 후 상태 변경 사이의 경합을 막는다
        Product product = productRepository.findByIdForUpdateOrThrow(productId);
        product.resumeSale();
        return toSummary(product);
    }

    @Override
    @Transactional(readOnly = true)
    public OffsetPageResponseDto<ProductSummary> findAllByUserId(
            Long sellerId,
            int pageSize,
            int pageNumber
    ) {
        Page<Product> products = productRepository.findAllBySellerId(
                sellerId,
                PageRequest.of(
                        pageNumber,
                        pageSize,
                        Sort.Direction.DESC,
                        "createdAt"
                )
        );

        return OffsetPageResponseDto.from(
                products.map(product -> new ProductSummary(
                        product.getId(),
                        product.getName(),
                        product.getDescription(),
                        product.getPrice(),
                        product.getStockQuantity(),
                        product.getStatus().name(),
                        product.getCategory().getId(),
                        product.getSellerId()
                ))
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductSummary> findCandidatesByKeyword(
            String keyword,
            Collection<Long> excludedProductIds,
            int limit
    ) {
        validateRecommendationLimit(limit);

        return productRepository.findRecommendationCandidatesByKeyword(
                keyword,
                excludedProductIds,
                limit
        )
                .stream()
                .map(this::toSummary)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductSummary> findDefaultProducts(Collection<Long> excludedProductIds, int limit) {
        validateRecommendationLimit(limit);

        return productRepository.findDefaultRecommendationProducts(
                excludedProductIds,
                limit
        )
                .stream()
                .map(this::toSummary)
                .toList();
    }

    private void validateRecommendationLimit(int limit) {
        if (limit < MIN_RECOMMENDATION_LIMIT || limit > MAX_RECOMMENDATION_LIMIT) {
            throw new BusinessException(
                    ErrorCode.RECOMMENDATION_INVALID_LIMIT,
                    "limit must be between 1 and 100: " + limit
            );
        }
    }

    private ProductSummary toSummary(Product product) {
        return new ProductSummary(
                product.getId(),
                product.getName(),
                product.getDescription(),
                product.getPrice(),
                product.getStockQuantity(),
                product.getStatus()
                        .name(),
                product.getCategory()
                        .getId(),
                product.getSellerId()
        );
    }
}
