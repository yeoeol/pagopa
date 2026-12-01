# task-list.md
> Planner Agent가 관리. 상태: 🔲 대기 / 🔄 진행중 / ✅ 완료 / ❌ 블로킹
> 태스크 ID는 스프린트가 바뀌어도 이어서 매긴다 (스프린트마다 다시 001부터 시작하지 않음). **다음 ID: TASK-017**
> 종료된 스프린트의 상세 내용은 `docs/tasks/`에 있다 (AGENTS.md Planner "스프린트 종료" 참고).

## 현재 스프린트: sprint-03 리뷰 목록 쿼리 메모리 페이지네이션 제거
- 목표: 리뷰 목록 조회 2종(`findAllWithDetailsByProductId`, `findAllWithDetailsByUserId`)이 collection fetch join + Pageable 조합 때문에 메모리에서 페이징하는 문제(HHH90003004 경고)를 없앤다. 페이징은 DB(limit/offset)에서, 이미지는 batch fetch로 로딩
- 기한: 미정
- 확정된 결정 (사용자 제공):
  1. 옵션 A: `ReviewJpaRepository`의 두 `@Query`에서 `LEFT JOIN FETCH r.images ri` 한 줄만 제거한다. 이미지 로딩은 기존 전역 설정 `hibernate.default_batch_fetch_size: 100`에 맡긴다 (`@BatchSize` 추가·2단계 조회 안 함)
  2. 메서드 이름(`WithDetails`)은 그대로 둔다 (기존 네이밍 리팩토링 금지)
  3. countQuery, ORDER BY, 응답 DTO, Flyway 마이그레이션은 변경 없음
  4. review `user_id` 인덱스는 다루지 않는다 (백로그에서 삭제됨, MySQL FK 자동 인덱스 존재)
- 범위 밖: `@BatchSize`/설정 변경, ID 선페이징 2단계 조회, 메서드 이름 변경, 인덱스·마이그레이션, pagopa-web
- 실행 순서: TASK-016 단일 태스크
- 현재 코드에서 확인한 사실:
  - `src/main/java/com/commerce/pagopa/review/infrastructure/persistence/ReviewJpaRepository.java`: 두 쿼리 모두 `SELECT r FROM Review r LEFT JOIN FETCH r.images ri WHERE r.productId|r.userId = :... ORDER BY r.createdAt desc, r.id desc` + 별도 countQuery(`SELECT count(r) FROM Review r WHERE ...`, join 없음). 별칭 `ri`는 쿼리 안 다른 곳에서 쓰이지 않음. 도메인 인터페이스 `review/domain/ReviewRepository.java`는 시그니처만 선언 → 이번 변경에서 수정 불필요
  - `src/main/resources/application.yml` 20행 `default_batch_fetch_size: 100`, `src/test/resources/application-test.yml` 14행에도 같은 값 → 테스트 프로필에서도 batch fetch 적용
  - `review/domain/Review.java`: `images`는 `@OneToMany(mappedBy = "review", cascade = {PERSIST, REMOVE}, orphanRemoval = true)` `List<ReviewImage>`, `@OrderBy` 없음 → join fetch 때도 batch fetch 때도 이미지 순서는 보장되지 않음
  - 호출부 `review/application/ReviewService.java`: `findAllByProduct`(115~140행, 124행에서 조회 → `ProductReviewResponseDto.from(review, author)`), `findAllByUser`(142~154행, `MyReviewResponseDto::from`). 둘 다 `@Transactional(readOnly = true)` 안에서 DTO 변환하며, 두 DTO 모두 `review.getImages()`를 순회해 `ReviewImageResponseDto(imageUrl, displayOrder)`로 변환. OSIV 비활성화 상태 → 트랜잭션 안 lazy 로딩은 동작
  - `src/test/java/com/commerce/pagopa/review/infrastructure/persistence/ReviewRepositoryTest.java`: `@Transactional @SpringBootTest @MySqlIntegrationTest`. `findAllWithDetailsByUserId_*` 4개(다른 사용자 제외, 정렬, 빈 페이지, 이미지 수가 page size/total에 영향 없음) + `countRatingsByProductId_*` 2개. `findAllWithDetailsByProductId` 테스트는 없음. `setUp`은 상품 1개(`product` 필드)만 만듦. 헬퍼 `persistReview(User, int imageCount)`는 `product` 필드에 고정, `persistReviewWithRating(User, Product, int)`는 상품 지정 가능하나 이미지 없음, `flushAndClear()` 있음
  - `ReviewServiceTest`는 `@ExtendWith(MockitoExtension.class)` 단위 테스트 → batch fetch 동작 검증에는 쓸 수 없음
  - `src/test/resources/logback-test.xml`: root INFO + CONSOLE. 현재 `build/test-results/`에는 `ReviewControllerTest` 결과만 남아 있어 HHH90003004 문자열 grep 결과 0건(Repository 테스트 결과 파일 없음) → 변경 전 경고 발생은 TASK-011 메모 기록 기준, 이번에 재확인 필요

## 태스크 목록

### TASK-016: 리뷰 목록 쿼리 collection fetch join 제거 — batch fetch로 이미지 로딩 + productId 쿼리 Repository 테스트 추가
- 상태: ✅
- 진행 메모(Coder): review.* 기준 HHH90003004 변경 전 5건(ReviewRepositoryTest.xml) → 변경 후 0건. 전체 `./gradlew test` 후에는 catalog ProductRepositoryTest.xml에 별도 경고 존재(범위 밖, review 무관)
- 복잡도: LOW
- 의존: 없음
- verify: `./gradlew test --tests "com.commerce.pagopa.review.*"` 그리고 전체 `./gradlew test`
- 구현 범위:
  - src/main/java/com/commerce/pagopa/review/infrastructure/persistence/ReviewJpaRepository.java (`findAllWithDetailsByProductId`, `findAllWithDetailsByUserId`의 `value` 쿼리에서 `LEFT JOIN FETCH r.images ri` 줄만 삭제. countQuery·ORDER BY·메서드명·파라미터 변경 금지)
  - src/test/java/com/commerce/pagopa/review/infrastructure/persistence/ReviewRepositoryTest.java (`findAllWithDetailsByProductId_*` 테스트 추가. 필요하면 상품을 지정할 수 있는 이미지 포함 헬퍼 추가 가능 — 기존 헬퍼·기존 테스트 본문은 수정하지 않는다)
- 경계: 위 2개 파일 외 수정 금지. `ReviewRepository`(도메인 인터페이스), `ReviewService`, 응답 DTO, `application*.yml`, `Review`/`ReviewImage` 엔티티, Flyway 마이그레이션 변경 금지
- 진행 순서:
  1. 변경 **전** `./gradlew test --tests "com.commerce.pagopa.review.*" --rerun-tasks` 실행 → `build/test-results/test/*.xml`에서 `HHH90003004` grep, 건수 메모에 기록 (기준값)
  2. `findAllWithDetailsByProductId_*` 테스트 추가 → 현재 쿼리(join fetch)로도 통과하는지 확인 (동작 보존용 테스트라 red가 아니어도 됨)
  3. 두 쿼리에서 join fetch 줄 삭제 → 전체 green + 경고 0건 확인
- 완료 기준:
  - [x] 두 `@Query`의 `value`에 `JOIN FETCH`가 없음 (`grep -n "JOIN FETCH" ReviewJpaRepository.java` 0건). countQuery·`ORDER BY r.createdAt desc, r.id desc`·메서드 시그니처는 변경 전과 동일
  - [x] `ReviewRepositoryTest`에 `findAllWithDetailsByProductId` 테스트 추가 (최소):
    - 다른 상품의 리뷰 제외 (상품 2개, 각 리뷰 저장 → 대상 상품 리뷰만, totalElements 일치)
    - 이미지 수가 page size/total에 영향 없음 (예: 리뷰 3건·이미지 3/2/0장, size 2 → 첫 페이지 2건·total 3·totalPages 2, 둘째 페이지 1건)
    - 이미지가 DTO 변환 시 정상 로딩: `flushAndClear()` 후 조회한 페이지를 `ProductReviewResponseDto.from(review, null)`(또는 동등한 DTO 변환)으로 바꿨을 때 리뷰별 `images` 개수와 `imageUrl`·`displayOrder` 값이 저장한 것과 일치. `@OrderBy`가 없으므로 이미지 순서는 단정하지 않는다(`containsExactlyInAnyOrder` 등)
  - [x] 기존 `findAllWithDetailsByUserId_*` 4개 테스트가 수정 없이 통과
  - [x] 테스트 실행 로그에 HHH90003004 경고가 더 이상 나오지 않음: `./gradlew test --tests "com.commerce.pagopa.review.*" --rerun-tasks` 후 `grep -rl "HHH90003004" build/test-results/test/` 0건. 변경 전 기준값(1단계)과 함께 메모에 기록
  - [x] `./gradlew test --tests "com.commerce.pagopa.review.*"` 통과
  - [x] `./gradlew test` 전체 통과 (ApplicationModulithTest 포함)
  - [x] `./gradlew compileTestJava`, `./gradlew spotlessCheck` 통과
  - [x] 새 엔드포인트·문자열 입력 없음 → ""·"  " 케이스 해당 없음
  - [x] Critic APPROVE
- 메모:
  - Docker 필요 (`ReviewRepositoryTest`가 Testcontainers MySQL 사용)
  - 리뷰마다 order_item이 달라야 함(`uq_review_order_item_id`), user·product·order_item FK 때문에 실제 행을 먼저 저장해야 함 (sprint-02 사실 그대로)
  - 쿼리 수(batch fetch로 IN 1회)까지 단정하는 테스트는 결정 범위 밖 → 요구하지 않음. 필요하면 Coder가 메모로 제안만

## 백로그 (지난 스프린트에서 분리만 하고 아직 등록하지 않은 태스크)
- 주문 취소 lost update 회귀 테스트 — `OrderService.cancelPendingOrder`가 잠금 전 status로 `validateCancelable` 판단. OSIV 비활성화로 함께 고쳐졌을 것으로 보지만 재현 테스트 없음 (출처: TASK-009 메모)
- 관리자 상품 상태 변경 API — pagopa-web `src/pages/admin/AdminProductsPage.js`가 `/admin/products/{productId}/status`에 `{status}` 바디를 보내지만 백엔드 엔드포인트 없음 (출처: TASK-008 메모)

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
| TASK-016 | 리뷰 목록 쿼리 collection fetch join 제거 — batch fetch로 이미지 로딩 + productId 쿼리 Repository 테스트 추가 | 2026-12-01 | APPROVE | sprint-03 (task-list.md, 스프린트 종료 시 docs/tasks/로 이동) |

## 블로킹 이슈

(없음 — #1은 2026-11-30 해결, 내용은 [sprint-01](docs/tasks/sprint-01-delete-hide.md) 참고. #2는 2026-11-30 해결, 내용은 [sprint-02](docs/tasks/sprint-02-review-query.md) 참고)
