package com.commerce.pagopa.review.infrastructure.persistence;

import java.time.LocalDateTime;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.commerce.pagopa.catalog.domain.Category;
import com.commerce.pagopa.catalog.domain.CategoryRepository;
import com.commerce.pagopa.catalog.domain.Product;
import com.commerce.pagopa.catalog.domain.ProductRepository;
import com.commerce.pagopa.identity.domain.User;
import com.commerce.pagopa.identity.domain.UserRepository;
import com.commerce.pagopa.merchant.domain.Seller;
import com.commerce.pagopa.merchant.domain.SellerRepository;
import com.commerce.pagopa.ordering.domain.order.Order;
import com.commerce.pagopa.ordering.domain.order.OrderItem;
import com.commerce.pagopa.ordering.domain.order.OrderRepository;
import com.commerce.pagopa.review.application.dto.response.ProductReviewResponseDto;
import com.commerce.pagopa.review.application.dto.response.ReviewImageResponseDto;
import com.commerce.pagopa.review.domain.RatingCount;
import com.commerce.pagopa.review.domain.Review;
import com.commerce.pagopa.review.domain.ReviewImage;
import com.commerce.pagopa.review.domain.ReviewRepository;
import com.commerce.pagopa.support.fixture.CategoryFixture;
import com.commerce.pagopa.support.fixture.OrderFixture;
import com.commerce.pagopa.support.fixture.OrderItemFixture;
import com.commerce.pagopa.support.fixture.ProductFixture;
import com.commerce.pagopa.support.fixture.ReviewFixture;
import com.commerce.pagopa.support.fixture.SellerFixture;
import com.commerce.pagopa.support.fixture.UserFixture;
import com.commerce.pagopa.support.testcontainers.MySqlIntegrationTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@Transactional
@SpringBootTest
@MySqlIntegrationTest
class ReviewRepositoryTest {

    @Autowired
    ReviewRepository reviewRepository;
    @Autowired
    UserRepository userRepository;
    @Autowired
    SellerRepository sellerRepository;
    @Autowired
    CategoryRepository categoryRepository;
    @Autowired
    ProductRepository productRepository;
    @Autowired
    OrderRepository orderRepository;
    @PersistenceContext
    EntityManager em;

    private User userA;
    private User userB;
    private Product product;

    @BeforeEach
    void setUp() {
        userA = userRepository.save(UserFixture.aUser("review-repo-a"));
        userB = userRepository.save(UserFixture.aUser("review-repo-b"));
        Seller seller = sellerRepository.save(SellerFixture.aSeller(userB.getId()));
        Category root = CategoryFixture.aTree()
                .root();
        categoryRepository.save(root);
        product = productRepository.save(
                ProductFixture.aProduct(
                        root,
                        seller.getId()
                )
        );
    }

    @Test
    void findAllWithDetailsByUserId_excludesOtherUsersReviews() {
        // given
        Review mine1 = persistReview(
                userA,
                0
        );
        Review mine2 = persistReview(
                userA,
                0
        );
        persistReview(
                userB,
                0
        );
        flushAndClear();

        // when
        Page<Review> result = reviewRepository.findAllWithDetailsByUserId(
                userA.getId(),
                PageRequest.of(
                        0,
                        10
                )
        );

        // then
        assertThat(result.getContent()).extracting(Review::getId)
                .containsExactlyInAnyOrder(
                        mine1.getId(),
                        mine2.getId()
                );
        assertThat(result.getTotalElements()).isEqualTo(2);
    }

    @Test
    void findAllWithDetailsByUserId_ordersByCreatedAtDescThenIdDesc() {
        // given: 저장 순서(id 오름차순)와 createdAt 순서가 다르도록 bulk update로 보정 (firstSaved=base+2d 최신, 동률 2건=base+1d, lastSaved=base 가장 오래됨)
        LocalDateTime base = LocalDateTime.parse("2024-01-01T00:00:00");
        Review firstSaved = persistReview(
                userA,
                0
        );
        Review sameTimeLowId = persistReview(
                userA,
                0
        );
        Review sameTimeHighId = persistReview(
                userA,
                0
        );
        Review lastSaved = persistReview(
                userA,
                0
        );
        setCreatedAt(
                lastSaved,
                base
        );
        setCreatedAt(
                sameTimeLowId,
                base.plusDays(1)
        );
        setCreatedAt(
                sameTimeHighId,
                base.plusDays(1)
        );
        setCreatedAt(
                firstSaved,
                base.plusDays(2)
        );
        flushAndClear();

        // when
        Page<Review> result = reviewRepository.findAllWithDetailsByUserId(
                userA.getId(),
                PageRequest.of(
                        0,
                        10
                )
        );

        // then: createdAt desc, 같으면 id desc
        assertThat(result.getContent()).extracting(Review::getId)
                .containsExactly(
                        firstSaved.getId(),
                        sameTimeHighId.getId(),
                        sameTimeLowId.getId(),
                        lastSaved.getId()
                );
    }

    @Test
    void findAllWithDetailsByUserId_returnsEmptyPageWhenUserHasNoReviews() {
        // given: 다른 사용자 리뷰만 존재
        persistReview(
                userB,
                0
        );
        flushAndClear();

        // when
        Page<Review> result = reviewRepository.findAllWithDetailsByUserId(
                userA.getId(),
                PageRequest.of(
                        0,
                        10
                )
        );

        // then
        assertThat(result.getContent()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
    }

    @Test
    void findAllWithDetailsByUserId_pageSizeAndTotalNotAffectedByImageCount() {
        // given: 리뷰 3건, 이미지 각 3/2/0장
        Review r1 = persistReview(
                userA,
                3
        );
        Review r2 = persistReview(
                userA,
                2
        );
        Review r3 = persistReview(
                userA,
                0
        );
        flushAndClear();

        // when
        Page<Review> first = reviewRepository.findAllWithDetailsByUserId(
                userA.getId(),
                PageRequest.of(
                        0,
                        2
                )
        );
        Page<Review> second = reviewRepository.findAllWithDetailsByUserId(
                userA.getId(),
                PageRequest.of(
                        1,
                        2
                )
        );

        // then: 이미지 행 수(5행)가 아니라 리뷰 수 기준
        assertThat(first.getContent()).extracting(Review::getId)
                .containsExactly(
                        r3.getId(),
                        r2.getId()
                );
        assertThat(first.getTotalElements()).isEqualTo(3);
        assertThat(first.getTotalPages()).isEqualTo(2);
        assertThat(second.getContent()).extracting(Review::getId)
                .containsExactly(r1.getId());
        assertThat(second.getContent()
                .getFirst()
                .getImages()).hasSize(3);
        assertThat(first.getContent()
                .get(1)
                .getImages()).hasSize(2);
    }

    @Test
    void findAllWithDetailsByProductId_excludesOtherProductsReviews() {
        // given
        Review mine1 = persistReviewWithRating(
                userA,
                product,
                5
        );
        Review mine2 = persistReviewWithRating(
                userB,
                product,
                4
        );
        Product other = productRepository.save(
                ProductFixture.aProduct(
                        product.getCategory(),
                        product.getSellerId()
                )
        );
        persistReviewWithRating(
                userA,
                other,
                3
        );
        flushAndClear();

        // when
        Page<Review> result = reviewRepository.findAllWithDetailsByProductId(
                product.getId(),
                PageRequest.of(
                        0,
                        10
                )
        );

        // then
        assertThat(result.getContent()).extracting(Review::getId)
                .containsExactlyInAnyOrder(
                        mine1.getId(),
                        mine2.getId()
                );
        assertThat(result.getTotalElements()).isEqualTo(2);
    }

    @Test
    void findAllWithDetailsByProductId_pageSizeAndTotalNotAffectedByImageCount() {
        // given: 리뷰 3건, 이미지 각 3/2/0장
        Review r1 = persistReviewWithImages(
                userA,
                product,
                3
        );
        Review r2 = persistReviewWithImages(
                userA,
                product,
                2
        );
        Review r3 = persistReviewWithImages(
                userA,
                product,
                0
        );
        flushAndClear();

        // when
        Page<Review> first = reviewRepository.findAllWithDetailsByProductId(
                product.getId(),
                PageRequest.of(
                        0,
                        2
                )
        );
        Page<Review> second = reviewRepository.findAllWithDetailsByProductId(
                product.getId(),
                PageRequest.of(
                        1,
                        2
                )
        );

        // then: 이미지 행 수(5행)가 아니라 리뷰 수 기준
        assertThat(first.getContent()).extracting(Review::getId)
                .containsExactly(
                        r3.getId(),
                        r2.getId()
                );
        assertThat(first.getTotalElements()).isEqualTo(3);
        assertThat(first.getTotalPages()).isEqualTo(2);
        assertThat(second.getContent()).extracting(Review::getId)
                .containsExactly(r1.getId());
    }

    @Test
    void findAllWithDetailsByProductId_loadsImagesAfterClear() {
        // given: 이미지 3/2/0장. 저장값은 persistReviewWithImages 규칙(url=/i.png, displayOrder=i+1)
        Review r1 = persistReviewWithImages(
                userA,
                product,
                3
        );
        Review r2 = persistReviewWithImages(
                userA,
                product,
                2
        );
        Review r3 = persistReviewWithImages(
                userA,
                product,
                0
        );
        Long id1 = r1.getId();
        Long id2 = r2.getId();
        Long id3 = r3.getId();
        flushAndClear();

        // when
        Page<Review> result = reviewRepository.findAllWithDetailsByProductId(
                product.getId(),
                PageRequest.of(
                        0,
                        10
                )
        );

        // then
        assertThat(result.getContent()).hasSize(3);
        for (Review review : result.getContent()) {
            ProductReviewResponseDto dto = ProductReviewResponseDto.from(
                    review,
                    null
            );
            if (review.getId().equals(id1)) {
                assertThat(dto.images()).extracting(
                        ReviewImageResponseDto::imageUrl,
                        ReviewImageResponseDto::displayOrder
                )
                        .containsExactlyInAnyOrder(
                                tuple(
                                        "https://img.test/0.png",
                                        1
                                ),
                                tuple(
                                        "https://img.test/1.png",
                                        2
                                ),
                                tuple(
                                        "https://img.test/2.png",
                                        3
                                )
                        );
            } else if (review.getId().equals(id2)) {
                assertThat(dto.images()).extracting(
                        ReviewImageResponseDto::imageUrl,
                        ReviewImageResponseDto::displayOrder
                )
                        .containsExactlyInAnyOrder(
                                tuple(
                                        "https://img.test/0.png",
                                        1
                                ),
                                tuple(
                                        "https://img.test/1.png",
                                        2
                                )
                        );
            } else {
                assertThat(review.getId()).isEqualTo(id3);
                assertThat(dto.images()).isEmpty();
            }
        }
    }

    @Test
    void countRatingsByProductId_groupsByRatingAndExcludesOtherProducts() {
        // given: 이 상품 5점 2건, 3점 1건 + 다른 상품 1점 1건
        persistReviewWithRating(
                userA,
                product,
                5
        );
        persistReviewWithRating(
                userA,
                product,
                5
        );
        persistReviewWithRating(
                userA,
                product,
                3
        );
        Product other = productRepository.save(
                ProductFixture.aProduct(
                        product.getCategory(),
                        product.getSellerId()
                )
        );
        persistReviewWithRating(
                userB,
                other,
                1
        );
        flushAndClear();

        // when
        List<RatingCount> result = reviewRepository.countRatingsByProductId(product.getId());

        // then: 없는 점수(1·2·4)는 행이 없음
        assertThat(result).containsExactlyInAnyOrder(
                new RatingCount(
                        5,
                        2L
                ),
                new RatingCount(
                        3,
                        1L
                )
        );
    }

    @Test
    void countRatingsByProductId_returnsEmptyWhenNoReviews() {
        // given: 다른 상품 리뷰만 존재
        Product other = productRepository.save(
                ProductFixture.aProduct(
                        product.getCategory(),
                        product.getSellerId()
                )
        );
        persistReviewWithRating(
                userB,
                other,
                4
        );
        flushAndClear();

        // when
        List<RatingCount> result = reviewRepository.countRatingsByProductId(product.getId());

        // then
        assertThat(result).isEmpty();
    }

    private Review persistReviewWithRating(User author, Product target, int rating) {
        Order order = orderRepository.save(OrderFixture.anOrder(author.getId()));
        OrderItem orderItem = OrderItemFixture.anOrderItem(
                "test-product",
                1000,
                target.getId(),
                order
        );
        order.addOrderItem(orderItem);
        em.flush();

        return reviewRepository.save(
                ReviewFixture.aReview(
                        "내용",
                        rating,
                        target.getId(),
                        orderItem.getId(),
                        author.getId()
                )
        );
    }

    private Review persistReviewWithImages(User author, Product target, int imageCount) {
        Order order = orderRepository.save(OrderFixture.anOrder(author.getId()));
        OrderItem orderItem = OrderItemFixture.anOrderItem(
                "test-product",
                1000,
                target.getId(),
                order
        );
        order.addOrderItem(orderItem);
        em.flush();

        Review review = ReviewFixture.aReview(
                target.getId(),
                orderItem.getId(),
                author.getId()
        );
        for (int i = 0; i < imageCount; i++) {
            review.addImage(
                    ReviewImage.create(
                            "https://img.test/" + i + ".png",
                            i + 1,
                            review
                    )
            );
        }
        return reviewRepository.save(review);
    }

    private Review persistReview(User author, int imageCount) {
        Order order = orderRepository.save(OrderFixture.anOrder(author.getId()));
        OrderItem orderItem = OrderItemFixture.anOrderItem(
                "test-product",
                1000,
                product.getId(),
                order
        );
        order.addOrderItem(orderItem);
        em.flush();

        Review review = ReviewFixture.aReview(
                product.getId(),
                orderItem.getId(),
                author.getId()
        );
        for (int i = 0; i < imageCount; i++) {
            review.addImage(
                    ReviewImage.create(
                            "https://img.test/" + i + ".png",
                            i + 1,
                            review
                    )
            );
        }
        return reviewRepository.save(review);
    }

    private void setCreatedAt(Review review, LocalDateTime createdAt) {
        // createdAt은 @CreatedDate라 영속 시 now로 채워지므로 bulk update로 보정
        em.createQuery("update Review r set r.createdAt = :createdAt where r.id = :id")
                .setParameter(
                        "createdAt",
                        createdAt
                )
                .setParameter(
                        "id",
                        review.getId()
                )
                .executeUpdate();
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }
}
