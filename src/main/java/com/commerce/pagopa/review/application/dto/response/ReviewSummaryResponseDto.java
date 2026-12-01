package com.commerce.pagopa.review.application.dto.response;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.commerce.pagopa.review.domain.RatingCount;

public record ReviewSummaryResponseDto(
        Long productId,
        long reviewCount,
        double averageRating,
        Map<Integer, Long> ratingCounts
) {

    private static final int MIN_RATING = 1;
    private static final int MAX_RATING = 5;

    public static ReviewSummaryResponseDto of(Long productId, List<RatingCount> distribution) {
        Map<Integer, Long> ratingCounts = new LinkedHashMap<>();
        for (int rating = MIN_RATING; rating <= MAX_RATING; rating++) {
            ratingCounts.put(
                    rating,
                    0L
            );
        }

        long reviewCount = 0;
        long ratingSum = 0;
        for (RatingCount ratingCount : distribution) {
            ratingCounts.put(
                    ratingCount.rating(),
                    ratingCount.count()
            );
            reviewCount += ratingCount.count();
            ratingSum += (long) ratingCount.rating() * ratingCount.count();
        }

        // 정수 합/개수를 BigDecimal로 나눠 double 이진 오차 없이 HALF_UP
        double averageRating = reviewCount == 0
                ? 0.0
                : BigDecimal.valueOf(ratingSum)
                        .divide(
                                BigDecimal.valueOf(reviewCount),
                                1,
                                RoundingMode.HALF_UP
                        )
                        .doubleValue();

        return new ReviewSummaryResponseDto(
                productId,
                reviewCount,
                averageRating,
                ratingCounts
        );
    }
}
