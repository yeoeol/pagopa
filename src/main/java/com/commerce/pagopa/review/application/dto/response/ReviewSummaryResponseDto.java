package com.commerce.pagopa.review.application.dto.response;

import java.util.Map;

public record ReviewSummaryResponseDto(
        Long productId,
        long reviewCount,
        double averageRating,
        Map<Integer, Long> ratingCounts
) {
}
