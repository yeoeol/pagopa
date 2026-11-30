package com.commerce.pagopa.review.application.dto.response;

import java.time.LocalDateTime;
import java.util.List;

public record MyReviewResponseDto(
        Long reviewId,
        Long productId,
        int rating,
        String content,
        List<ReviewImageResponseDto> images,
        LocalDateTime createdAt
) {
}
