package com.commerce.pagopa.review.application;

import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.commerce.pagopa.catalog.api.ProductApi;
import com.commerce.pagopa.global.response.OffsetPageResponseDto;
import com.commerce.pagopa.identity.api.ReviewAuthorQuery;
import com.commerce.pagopa.ordering.api.OrderItemApi;
import com.commerce.pagopa.review.application.dto.response.MyReviewResponseDto;
import com.commerce.pagopa.review.domain.Review;
import com.commerce.pagopa.review.domain.ReviewImage;
import com.commerce.pagopa.review.domain.ReviewRepository;
import com.commerce.pagopa.support.fixture.ReviewFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class ReviewServiceTest {

    @Mock
    ReviewRepository reviewRepository;
    @Mock
    ReviewAuthorQuery reviewAuthorQuery;
    @Mock
    ProductApi productApi;
    @Mock
    OrderItemApi orderItemApi;
    @Mock
    ApplicationEventPublisher events;
    @InjectMocks
    ReviewService reviewService;

    @Test
    void findAllByUser_mapsReviewAndImagesToMyReviewResponse() {
        // given
        Review review = ReviewFixture.aReview(
                "좋아요",
                4,
                10L,
                20L,
                1L
        );
        review.addImage(
                ReviewImage.create(
                        "https://img.test/1.png",
                        1,
                        review
                )
        );
        review.addImage(
                ReviewImage.create(
                        "https://img.test/2.png",
                        2,
                        review
                )
        );
        Pageable pageable = PageRequest.of(
                0,
                10
        );
        given(reviewRepository.findAllWithDetailsByUserId(
                1L,
                pageable
        )).willReturn(
                new PageImpl<>(
                        List.of(review),
                        pageable,
                        1
                )
        );

        // when
        OffsetPageResponseDto<MyReviewResponseDto> result = reviewService.findAllByUser(
                1L,
                pageable
        );

        // then
        assertThat(result.content()).hasSize(1);
        MyReviewResponseDto dto = result.content()
                .getFirst();
        assertThat(dto.productId()).isEqualTo(10L);
        assertThat(dto.rating()).isEqualTo(4);
        assertThat(dto.content()).isEqualTo("좋아요");
        assertThat(dto.images()).hasSize(2);
        assertThat(dto.images()
                .getFirst()
                .imageUrl()).isEqualTo("https://img.test/1.png");
    }

    @Test
    void findAllByUser_returnsEmptyPageWhenNoReviews() {
        // given
        Pageable pageable = PageRequest.of(
                0,
                10
        );
        given(reviewRepository.findAllWithDetailsByUserId(
                1L,
                pageable
        )).willReturn(
                new PageImpl<>(
                        List.of(),
                        pageable,
                        0
                )
        );

        // when
        OffsetPageResponseDto<MyReviewResponseDto> result = reviewService.findAllByUser(
                1L,
                pageable
        );

        // then
        assertThat(result.content()).isEmpty();
    }
}
