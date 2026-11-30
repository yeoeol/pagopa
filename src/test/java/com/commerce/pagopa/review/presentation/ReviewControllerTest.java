package com.commerce.pagopa.review.presentation;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.commerce.pagopa.global.response.OffsetPageResponseDto;
import com.commerce.pagopa.identity.domain.RoleCode;
import com.commerce.pagopa.identity.infrastructure.security.CustomUserDetails;
import com.commerce.pagopa.review.application.ReviewService;
import com.commerce.pagopa.review.application.dto.response.MyReviewResponseDto;
import com.commerce.pagopa.review.application.dto.response.ReviewImageResponseDto;
import com.commerce.pagopa.review.presentation.security.ReviewOwnerValidator;
import com.commerce.pagopa.support.ControllerWithoutFilterSliceTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ControllerWithoutFilterSliceTest(ReviewController.class)
class ReviewControllerTest {

    private static final Long USER_ID = 1L;
    private static final String MY_REVIEWS_URL = "/api/v1/reviews/me";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ReviewService reviewService;

    // @PreAuthorize("@reviewOwnerValidator...")가 참조하는 빈. 슬라이스 테스트에는 로드되지 않아 mock으로 등록한다.
    @MockitoBean(name = "reviewOwnerValidator")
    private ReviewOwnerValidator reviewOwnerValidator;

    // ControllerWithoutFilterSliceTest는 addFilters=false라 보안 필터가 SecurityContext를 채우지 않으므로 직접 설정한다.
    @BeforeEach
    void setUpAuthentication() {
        CustomUserDetails principal = new CustomUserDetails(
                USER_ID,
                "user@test.com",
                Set.of(RoleCode.ROLE_USER)
        );
        SecurityContextHolder.getContext()
                .setAuthentication(
                        new UsernamePasswordAuthenticationToken(
                                principal,
                                null,
                                principal.getAuthorities()
                        )
                );
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("내 리뷰 목록 조회 성공 시 200과 리뷰 필드, 페이지 필드를 반환한다")
    void getAllByUser_success() throws Exception {
        MyReviewResponseDto review = new MyReviewResponseDto(
                100L,
                10L,
                5,
                "좋아요",
                List.of(new ReviewImageResponseDto("https://img/1.png", 1)),
                LocalDateTime.of(2026, 1, 2, 3, 4, 5)
        );
        PageRequest pageRequest = PageRequest.of(1, 5);
        given(reviewService.findAllByUser(eq(USER_ID), any(Pageable.class)))
                .willReturn(OffsetPageResponseDto.from(new PageImpl<>(List.of(review), pageRequest, 11)));

        mockMvc.perform(get(MY_REVIEWS_URL).param("page", "1")
                        .param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].reviewId").value(100))
                .andExpect(jsonPath("$.data.content[0].productId").value(10))
                .andExpect(jsonPath("$.data.content[0].rating").value(5))
                .andExpect(jsonPath("$.data.content[0].content").value("좋아요"))
                .andExpect(jsonPath("$.data.content[0].images.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].images[0].imageUrl").value("https://img/1.png"))
                .andExpect(jsonPath("$.data.content[0].images[0].displayOrder").value(1))
                .andExpect(jsonPath("$.data.content[0].createdAt").exists())
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(5))
                .andExpect(jsonPath("$.data.totalElements").value(11))
                .andExpect(jsonPath("$.data.totalPages").value(3))
                .andExpect(jsonPath("$.data.hasNext").value(true));
    }

    @Test
    @DisplayName("내 리뷰가 없으면 200과 빈 content, totalElements 0을 반환한다")
    void getAllByUser_empty() throws Exception {
        given(reviewService.findAllByUser(eq(USER_ID), any(Pageable.class)))
                .willReturn(OffsetPageResponseDto.from(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0)));

        mockMvc.perform(get(MY_REVIEWS_URL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content.length()").value(0))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    @DisplayName("principal의 userId와 기본 페이지(page 0, size 20)가 서비스에 전달된다")
    void getAllByUser_passesUserIdAndDefaultPageable() throws Exception {
        given(reviewService.findAllByUser(eq(USER_ID), any(Pageable.class)))
                .willReturn(OffsetPageResponseDto.from(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0)));

        mockMvc.perform(get(MY_REVIEWS_URL))
                .andExpect(status().isOk());

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(reviewService).findAllByUser(eq(USER_ID), captor.capture());
        assertThat(captor.getValue()
                .getPageNumber()).isZero();
        assertThat(captor.getValue()
                .getPageSize()).isEqualTo(20);
    }
}
