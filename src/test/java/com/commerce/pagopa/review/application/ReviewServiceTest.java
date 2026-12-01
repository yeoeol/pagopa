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
import com.commerce.pagopa.global.exception.BusinessException;
import com.commerce.pagopa.global.response.ErrorCode;
import com.commerce.pagopa.global.response.OffsetPageResponseDto;
import com.commerce.pagopa.identity.api.ReviewAuthorQuery;
import com.commerce.pagopa.ordering.api.OrderItemApi;
import com.commerce.pagopa.review.application.dto.response.MyReviewResponseDto;
import com.commerce.pagopa.review.application.dto.response.ReviewSummaryResponseDto;
import com.commerce.pagopa.review.domain.RatingCount;
import com.commerce.pagopa.review.domain.Review;
import com.commerce.pagopa.review.domain.ReviewImage;
import com.commerce.pagopa.review.domain.ReviewRepository;
import com.commerce.pagopa.support.fixture.ReviewFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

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

    @Test
    void getSummary_fillsMissingRatingsWithZero() {
        // given: 5점 2건, 3점 1건
        given(productApi.existsById(10L)).willReturn(true);
        given(reviewRepository.countRatingsByProductId(10L)).willReturn(
                List.of(
                        new RatingCount(
                                5,
                                2L
                        ),
                        new RatingCount(
                                3,
                                1L
                        )
                )
        );

        // when
        ReviewSummaryResponseDto result = reviewService.getSummary(10L);

        // then: 13/3 = 4.333... -> 4.3
        assertThat(result.productId()).isEqualTo(10L);
        assertThat(result.reviewCount()).isEqualTo(3L);
        assertThat(result.averageRating()).isEqualTo(4.3);
        assertThat(result.ratingCounts()).containsOnly(
                entry(
                        1,
                        0L
                ),
                entry(
                        2,
                        0L
                ),
                entry(
                        3,
                        1L
                ),
                entry(
                        4,
                        0L
                ),
                entry(
                        5,
                        2L
                )
        );
    }

    @Test
    void getSummary_returnsZerosWhenNoReviews() {
        // given
        given(productApi.existsById(10L)).willReturn(true);
        given(reviewRepository.countRatingsByProductId(10L)).willReturn(List.of());

        // when
        ReviewSummaryResponseDto result = reviewService.getSummary(10L);

        // then
        assertThat(result.reviewCount()).isZero();
        assertThat(result.averageRating()).isEqualTo(0.0);
        assertThat(result.ratingCounts()).containsOnly(
                entry(
                        1,
                        0L
                ),
                entry(
                        2,
                        0L
                ),
                entry(
                        3,
                        0L
                ),
                entry(
                        4,
                        0L
                ),
                entry(
                        5,
                        0L
                )
        );
    }

    @Test
    void getSummary_throwsProductNotFoundAndSkipsAggregation() {
        // given
        given(productApi.existsById(10L)).willReturn(false);

        // when & then
        assertThatThrownBy(() -> reviewService.getSummary(10L))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.PRODUCT_NOT_FOUND);
        verify(
                reviewRepository,
                never()
        ).countRatingsByProductId(any());
    }

    @Test
    void getSummary_roundsHalfUpAtTieTo4Point3() {
        // given: 5,5,4,3 -> 17/4 = 4.25
        givenDistribution(
                0,
                0,
                1,
                1,
                2
        );

        // when & then
        assertThat(reviewService.getSummary(10L)
                .averageRating()).isEqualTo(4.3);
    }

    @Test
    void getSummary_roundsDownJustBelowTieTo4Point2() {
        // given: 3점 3건, 4점 13건, 5점 9건 = 25건, 합 106 -> 4.24
        givenDistribution(
                0,
                0,
                3,
                13,
                9
        );

        // when & then
        assertThat(reviewService.getSummary(10L)
                .averageRating()).isEqualTo(4.2);
    }

    @Test
    void getSummary_returnsIntegerAverageAsOneDecimal() {
        // given: 4,4 -> 4.0
        givenDistribution(
                0,
                0,
                0,
                2,
                0
        );

        // when & then
        assertThat(reviewService.getSummary(10L)
                .averageRating()).isEqualTo(4.0);
    }

    @Test
    void getSummary_roundsHalfUpWithoutFloatingPointError() {
        // given: 20건, 합 83 -> 정확히 4.15 (double 나눗셈은 4.1499...로 내려갈 수 있음) -> 4.2
        // 3점 3건, 4점 11건, 5점 6건 = 9+44+30 = 83
        givenDistribution(
                0,
                0,
                3,
                11,
                6
        );

        // when & then
        assertThat(reviewService.getSummary(10L)
                .averageRating()).isEqualTo(4.2);
    }

    private void givenDistribution(long one, long two, long three, long four, long five) {
        given(productApi.existsById(10L)).willReturn(true);
        given(reviewRepository.countRatingsByProductId(10L)).willReturn(
                List.of(
                        new RatingCount(
                                1,
                                one
                        ),
                        new RatingCount(
                                2,
                                two
                        ),
                        new RatingCount(
                                3,
                                three
                        ),
                        new RatingCount(
                                4,
                                four
                        ),
                        new RatingCount(
                                5,
                                five
                        )
                )
        );
    }
}
