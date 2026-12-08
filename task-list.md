# task-list.md
> Planner Agent가 관리. 상태: 🔲 대기 / 🔄 진행중 / ✅ 완료 / ❌ 블로킹
> 태스크 ID는 스프린트가 바뀌어도 이어서 매긴다 (스프린트마다 다시 001부터 시작하지 않음). **다음 ID: TASK-023**
> 종료된 스프린트의 상세 내용은 `docs/tasks/`에 있다 (AGENTS.md Planner "스프린트 종료" 참고).

## 현재 스프린트: (미정)
- 목표:
- 기한:
- 확정된 결정:
- 현재 코드에서 확인한 사실:

## 태스크 목록

(없음)

## 백로그 (지난 스프린트에서 분리만 하고 아직 등록하지 않은 태스크)
- 관리자 상품 상태 변경 API — pagopa-web `src/pages/admin/AdminProductsPage.js`가 `/admin/products/{productId}/status`에 `{status}` 바디를 보내지만 백엔드 엔드포인트 없음 (출처: TASK-008 메모)
  - (Advisor 2026-12-02 확인) 같은 파일은 상태 변경 PATCH 외에도 목록 조회 `GET /admin/products?page&size`(20·48행)와 삭제 `DELETE /admin/products/{id}`(101행)를 호출하지만, 백엔드에는 `/admin/products` 경로가 전혀 없음
- JWT 쿠키 인증 + CSRF 비활성화로 인한 CSRF 노출 (2026-12-08 Advisor 기록, 해결 방향 사용자 결정 필요)
  - `src/main/java/com/commerce/pagopa/identity/infrastructure/jwt/resolver/CookieTokenResolver.java`가 `@Order(1)`로 헤더보다 먼저 쿠키에서 토큰을 읽는다.
  - `SecurityConfig`·`SellerSecurityConfig` 모두 `csrf(AbstractHttpConfigurer::disable)`.
  - `src/main/java/com/commerce/pagopa/identity/infrastructure/jwt/JwtCookieFactory.java`에 SameSite 미설정(`// TODO: setSecure() -> HTTPS, setSameSite() -> CSRF 적용` 주석).
  - 근거: [Spring Security CSRF — When stateless](https://docs.spring.io/spring-security/reference/features/exploits/csrf.html#csrf-when-stateless), SameSite는 단독 방어가 아니라 defense in depth([SameSite Attribute](https://docs.spring.io/spring-security/reference/features/exploits/csrf.html#csrf-protection-ssa)).
- 관리자 지식 동기화를 Thymeleaf 관리자 화면(`/admin/**` 컨트롤러, 세션)으로 제공할지 — pagopa-web이 사용자 전용이 되므로. pagopa-web 쪽 버튼(`src/api/assistantApi.js` 호출부) 제거는 pagopa-web 지침에 따라 별도. (출처: TASK-021 메모)

## 완료된 태스크

| ID | 태스크명 | 완료일 | Critic 판정 | 상세 |
|----|---------|--------|------------|------|
| TASK-001 | ImageCategory 패키지를 media.domain → media.api로 이동 | 2026-11-28 | APPROVE | [sprint-01](docs/tasks/sprint-01-delete-hide.md) |
| TASK-002 | 메시지 삭제 — Controller DELETE 엔드포인트 + ControllerTest | 2026-11-28 | APPROVE | [sprint-01](docs/tasks/sprint-01-delete-hide.md) |
| TASK-003 | 메시지 삭제 — Service·Repository 구현 + ServiceTest | 2026-11-28 | APPROVE | [sprint-01](docs/tasks/sprint-01-delete-hide.md) |
| TASK-004 | 상품 숨김 — Controller PATCH 엔드포인트 + ControllerTest | 2026-11-29 | APPROVE | [sprint-01](docs/tasks/sprint-01-delete-hide.md) |
| TASK-005 | 상품 숨김 — catalog ProductApi.hide 구현 + SellerProductService 연결 | 2026-11-29 | APPROVE | [sprint-01](docs/tasks/sprint-01-delete-hide.md) |
| TASK-006 | 두 엔드포인트 401 통합 테스트 (토큰 없음 / 토큰 무효) | 2026-11-29 | APPROVE | [sprint-01](docs/tasks/sprint-01-delete-hide.md) |
| TASK-007 | 재고 차감·복구 시 상품 상태 자동 변경 제한 | 2026-11-29 | APPROVE | [sprint-01](docs/tasks/sprint-01-delete-hide.md) |
| TASK-008 | 품절 해제 API (SOLD_OUT → ACTIVE) | 2026-11-29 | APPROVE | [sprint-01](docs/tasks/sprint-01-delete-hide.md) |
| TASK-009 | OSIV 비활성화 — 숨김 처리가 잠금 전 재고 값을 덮어쓰는 버그 (lost update) | 2026-11-30 | APPROVE | [sprint-01](docs/tasks/sprint-01-delete-hide.md) |
| TASK-014 | 테스트 지원 어노테이션 정리 — ControllerSliceTest → ControllerWithoutFilterSliceTest 이름 변경 + ControllerIntegrationTest 신설·적용 | 2026-11-30 | APPROVE | [sprint-02](docs/tasks/sprint-02-review-query.md) |
| TASK-010 | 내 리뷰 목록 — Controller `GET /me` + ControllerTest | 2026-11-30 | APPROVE | [sprint-02](docs/tasks/sprint-02-review-query.md) |
| TASK-011 | 내 리뷰 목록 — Service·Repository 구현 + 테스트 | 2026-12-01 | APPROVE | [sprint-02](docs/tasks/sprint-02-review-query.md) |
| TASK-012 | 평점 요약 — Controller `GET /products/{productId}/summary` + ControllerTest | 2026-12-01 | APPROVE | [sprint-02](docs/tasks/sprint-02-review-query.md) |
| TASK-013 | 평점 요약 — 집계 쿼리·Service 구현 + 테스트 | 2026-12-01 | APPROVE | [sprint-02](docs/tasks/sprint-02-review-query.md) |
| TASK-015 | 리뷰 조회 API 미인증 401 통합 테스트 (토큰 없음 / 토큰 무효) | 2026-12-01 | APPROVE | [sprint-02](docs/tasks/sprint-02-review-query.md) |
| TASK-016 | 리뷰 목록 쿼리 collection fetch join 제거 — batch fetch로 이미지 로딩 + productId 쿼리 Repository 테스트 추가 | 2026-12-01 | APPROVE | [sprint-03](docs/tasks/sprint-03-review-list-pagination.md) |
| TASK-017 | 상품 검색 쿼리 collection fetch join 제거 — batch fetch로 이미지 로딩 + searchProducts 페이징·이미지 Repository 테스트 추가 | 2026-12-02 | APPROVE | [sprint-04](docs/tasks/sprint-04-product-search-pagination.md) |
| TASK-018 | 주문 취소 stale read 회귀 테스트 — 소유권 검사 후 다른 트랜잭션이 바꾼 주문 상태로 취소 가능 여부 판단 | 2026-12-02 | APPROVE | [sprint-05](docs/tasks/sprint-05-order-cancel-regression.md) |
| TASK-019 | 판매자 승급 요청 인가 수정 — SecurityConfig 규칙 순서 + SellerSecurityConfig 원복 + 인가 통합 테스트 | 2026-12-08 | APPROVE | [sprint-06](docs/tasks/sprint-06-seller-request-auth.md) |
| TASK-020 | API 체인 403 응답을 ApiResponse JSON으로 통일 — ApiAccessDeniedHandler 추가 + SecurityConfig 등록 | 2026-12-08 | APPROVE | [sprint-06](docs/tasks/sprint-06-seller-request-auth.md) |
| TASK-021 | `/api/v1/admin/**`를 Admin 체인에서 API 체인으로 이동 + 관리자 지식 동기화 인가 통합 테스트 | 2026-12-08 | APPROVE | [sprint-06](docs/tasks/sprint-06-seller-request-auth.md) |
| TASK-022 | 비로그인 검색 기록 API 500 수정 — `@AuthenticationPrincipal` → `@CurrentUser UserIdentity` | 2026-12-08 | APPROVE | [sprint-06](docs/tasks/sprint-06-seller-request-auth.md) |

## 블로킹 이슈

(없음 — #1은 2026-11-30 해결, 내용은 [sprint-01](docs/tasks/sprint-01-delete-hide.md) 참고. #2는 2026-11-30 해결, 내용은 [sprint-02](docs/tasks/sprint-02-review-query.md) 참고)
