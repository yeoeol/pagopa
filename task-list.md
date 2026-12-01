# task-list.md
> Planner Agent가 관리. 상태: 🔲 대기 / 🔄 진행중 / ✅ 완료 / ❌ 블로킹
> 태스크 ID는 스프린트가 바뀌어도 이어서 매긴다 (스프린트마다 다시 001부터 시작하지 않음). **다음 ID: TASK-017**
> 종료된 스프린트의 상세 내용은 `docs/tasks/`에 있다 (AGENTS.md Planner "스프린트 종료" 참고).

## 현재 스프린트: (미정)
- 목표:
- 기한:
- 확정된 결정:
- 현재 코드에서 확인한 사실:

## 태스크 목록

(없음)

## 백로그 (지난 스프린트에서 분리만 하고 아직 등록하지 않은 태스크)
- 주문 취소 lost update 회귀 테스트 — `OrderService.cancelPendingOrder`가 잠금 전 status로 `validateCancelable` 판단. OSIV 비활성화로 함께 고쳐졌을 것으로 보지만 재현 테스트 없음 (출처: TASK-009 메모)
- 관리자 상품 상태 변경 API — pagopa-web `src/pages/admin/AdminProductsPage.js`가 `/admin/products/{productId}/status`에 `{status}` 바디를 보내지만 백엔드 엔드포인트 없음 (출처: TASK-008 메모)
- 상품 검색 쿼리 메모리 페이지네이션 개선 — 전체 테스트 시 `ProductRepositoryTest`에서 HHH90003004 경고 발생. 유력 원인: `catalog/infrastructure/persistence/ProductRepositoryCustomImpl.searchProducts`가 `product.images`를 `leftJoin(...).fetchJoin()` + `.distinct()` + offset/limit로 조회(약 150~170행). 경고 발생 위치를 실행으로 확정하진 않음. 후보: review와 같이 이미지 fetchJoin 제거 후 `default_batch_fetch_size`(100)에 맡기기. 참고: `findAllByCategoryOrAncestorCategoryIdAndStatusIn`은 category(ToOne)만 fetchJoin이라 해당 없음, `ProductJpaRepository.findByIdWithCategoryParentsAndSellerAndProductImages`는 페이징 없음 (출처: TASK-016 Critic 메모)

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

## 블로킹 이슈

(없음 — #1은 2026-11-30 해결, 내용은 [sprint-01](docs/tasks/sprint-01-delete-hide.md) 참고. #2는 2026-11-30 해결, 내용은 [sprint-02](docs/tasks/sprint-02-review-query.md) 참고)
