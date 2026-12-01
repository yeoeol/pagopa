package com.commerce.pagopa.review.application.dto.response;

import java.time.LocalDateTime;
import java.util.List;

import com.commerce.pagopa.review.domain.Review;

public record MyReviewResponseDto(
        Long reviewId,
        Long productId,
        int rating,
        String content,
        List<ReviewImageResponseDto> images,
        LocalDateTime createdAt
) {
    public static MyReviewResponseDto from(Review review) {
        return new MyReviewResponseDto(
                review.getId(),
                review.getProductId(),
                review.getRating(),
                review.getContent(),
                review.getImages()
                        .stream()
                        .map(ReviewImageResponseDto::from)
                        .toList(),
                review.getCreatedAt()
        );
    }
}
