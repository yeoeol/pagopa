package com.commerce.pagopa.review.application;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

import com.commerce.pagopa.catalog.api.ProductApi;
import com.commerce.pagopa.global.exception.BusinessException;
import com.commerce.pagopa.global.response.OffsetPageResponseDto;
import com.commerce.pagopa.identity.api.ReviewAuthorQuery;
import com.commerce.pagopa.identity.api.ReviewAuthorSummary;
import com.commerce.pagopa.ordering.api.OrderItemApi;
import com.commerce.pagopa.ordering.api.OrderItemSummary;
import com.commerce.pagopa.review.application.dto.request.ReviewCreateRequestDto;
import com.commerce.pagopa.review.application.dto.request.ReviewUpdateRequestDto;
import com.commerce.pagopa.review.application.dto.response.MyReviewResponseDto;
import com.commerce.pagopa.review.application.dto.response.ProductReviewResponseDto;
import com.commerce.pagopa.review.application.dto.response.ReviewResponseDto;
import com.commerce.pagopa.review.application.dto.response.ReviewSummaryResponseDto;
import com.commerce.pagopa.review.domain.Review;
import com.commerce.pagopa.review.domain.ReviewImage;
import com.commerce.pagopa.review.domain.ReviewRepository;
import com.commerce.pagopa.review.event.ReviewDeleted;

import static com.commerce.pagopa.global.response.ErrorCode.PRODUCT_NOT_FOUND;

@Service
@RequiredArgsConstructor
public class ReviewService {

    private final ReviewRepository reviewRepository;
    private final ReviewAuthorQuery reviewAuthorQuery;
    private final ProductApi productApi;
    private final OrderItemApi orderItemApi;
    private final ApplicationEventPublisher events;

    @Transactional
    public ReviewResponseDto create(Long userId, ReviewCreateRequestDto requestDto) {
        OrderItemSummary summary = orderItemApi.getReviewableOrderItem(
                userId,
                requestDto.orderItemId()
        );

        Review review = Review.create(
                requestDto.content(),
                requestDto.rating(),
                summary.productId(),
                summary.orderItemId(),
                userId
        );

        for (int i = 0; i < requestDto.imageUrls()
                .size(); i++) {
            ReviewImage reviewImage = ReviewImage.create(
                    requestDto.imageUrls()
                            .get(i),
                    i + 1,
                    review
            );
            review.addImage(reviewImage);
        }

        return ReviewResponseDto.from(reviewRepository.save(review));
    }

    @Transactional(readOnly = true)
    public List<ReviewResponseDto> findAll() {
        return reviewRepository.findAll()
                .stream()
                .map(ReviewResponseDto::from)
                .toList();
    }

    @Transactional
    public void update(Long reviewId, ReviewUpdateRequestDto requestDto) {
        Review review = reviewRepository.findByIdOrThrow(reviewId);
        review.update(
                requestDto.content(),
                requestDto.rating()
        );
    }

    @Transactional
    public void delete(Long reviewId) {
        Review review = reviewRepository.findByIdOrThrow(reviewId);

        List<String> imageUrls = review.getImages()
                .stream()
                .map(ReviewImage::getImageUrl)
                .toList();

        reviewRepository.deleteById(review.getId());

        events.publishEvent(
                new ReviewDeleted(
                        UUID.randomUUID(),
                        review.getId(),
                        imageUrls,
                        LocalDateTime.now()
                )
        );
    }

    @Transactional(readOnly = true)
    public OffsetPageResponseDto<ProductReviewResponseDto> findAllByProduct(
            Long productId,
            Pageable pageable
    ) {
        if (!productApi.existsById(productId)) {
            throw new BusinessException(PRODUCT_NOT_FOUND);
        }

        Page<Review> reviews = reviewRepository.findAllWithDetailsByProductId(
                productId,
                pageable
        );

        Set<Long> userIds = reviews.stream()
                .map(Review::getUserId)
                .collect(Collectors.toSet());

        Map<Long, ReviewAuthorSummary> authors = reviewAuthorQuery.findAllByIds(userIds);
        return OffsetPageResponseDto.from(
                reviews.map(review -> ProductReviewResponseDto.from(
                        review,
                        authors.get(review.getUserId())
                ))
        );
    }

    @Transactional(readOnly = true)
    public OffsetPageResponseDto<MyReviewResponseDto> findAllByUser(
            Long userId,
            Pageable pageable
    ) {
        return OffsetPageResponseDto.from(
                reviewRepository.findAllWithDetailsByUserId(
                        userId,
                        pageable
                )
                        .map(MyReviewResponseDto::from)
        );
    }

    @Transactional(readOnly = true)
    public ReviewSummaryResponseDto getSummary(Long productId) {
        if (!productApi.existsById(productId)) {
            throw new BusinessException(PRODUCT_NOT_FOUND);
        }

        return ReviewSummaryResponseDto.of(
                productId,
                reviewRepository.countRatingsByProductId(productId)
        );
    }
}
