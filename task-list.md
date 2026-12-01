# task-list.md
> Planner Agent가 관리. 상태: 🔲 대기 / 🔄 진행중 / ✅ 완료 / ❌ 블로킹
> 태스크 ID는 스프린트가 바뀌어도 이어서 매긴다 (스프린트마다 다시 001부터 시작하지 않음). **다음 ID: TASK-016**
> 종료된 스프린트의 상세 내용은 `docs/tasks/`에 있다 (AGENTS.md Planner "스프린트 종료" 참고).

## 현재 스프린트: sprint-02 리뷰 조회 API 2종
- 목표:
  - `GET /api/v1/reviews/me` — 로그인 사용자가 작성한 리뷰 목록 (offset 페이지네이션)
  - `GET /api/v1/reviews/products/{productId}/summary` — 상품 평점 요약 (평균·개수·1~5점 분포)
- 기한: 미정
- 확정된 결정 (사용자 제공):
  1. 내 리뷰 목록 응답은 새 DTO `MyReviewResponseDto`를 만든다. 기존 `ProductReviewResponseDto`는 수정하지 않는다
  2. 리뷰 0건이면 `averageRating = 0.0`. 평균은 소수 첫째 자리에서 반올림 (HALF_UP)
  3. pagopa-web 연동 안 함 (백엔드만)
  4. 보안 설정 현행 유지. `/api/v1/reviews/**`는 `authenticated()`, summary도 인증 필요. **SecurityConfig 수정 금지**
  5. (2026-11-30, 블로킹 이슈 #2 해결) 미인증 401은 통합 테스트로 검증한다 → TASK-015
  6. 테스트 조합 어노테이션 `src/test/java/com/commerce/pagopa/support/ControllerIntegrationTest.java` 신설: `@SpringBootTest` + `@AutoConfigureMockMvc`(`org.springframework.boot.webmvc.test.autoconfigure`) + `@MySqlIntegrationTest`(`support.testcontainers`). 메타 어노테이션 규약(`@Target(ElementType.TYPE)`, `@Retention(RetentionPolicy.RUNTIME)`)은 기존 `ControllerSliceTest`·`MySqlIntegrationTest`를 따른다 → TASK-014
  7. 기존 `support/ControllerSliceTest.java`는 `support/ControllerWithoutFilterSliceTest.java`로 이름만 변경(내용 동일). 사용처 `AssistantControllerTest`, `SellerProductControllerTest` 갱신 → TASK-014
  8. `@ControllerIntegrationTest` 적용 범위: 세 어노테이션을 직접 조합해 쓰던 기존 3개(`AssistantMessageDeleteAuthIntegrationTest`, `SellerProductHideAuthIntegrationTest`, `SellerProductStaleReadIntegrationTest`) 교체 + 새 리뷰 401 테스트(TASK-015). 기존 두 Auth 테스트의 주석 "ControllerSliceTest(addFilters = false)로는..."은 새 이름으로 갱신. 아카이브 `docs/tasks/sprint-01-delete-hide.md`는 수정하지 않는다
  9. `averageRating`은 소수 첫째 자리까지만 (HALF_UP, 4.25→4.3, 4.24→4.2). 응답 필드 타입은 `double` 유지, JSON 값도 소수 첫째 자리까지만 나와야 함 (예: `4.3`, `4.0`) → TASK-013
- 응답 형태 (확정):
  - `/me`: `ApiResponse<OffsetPageResponseDto<MyReviewResponseDto>>`, `MyReviewResponseDto(Long reviewId, Long productId, int rating, String content, List<ReviewImageResponseDto> images, LocalDateTime createdAt)`. 입력 userId + Pageable(기본 size 20 / page 0), 정렬 createdAt desc, id desc. 0건이면 빈 페이지 200. 다른 사용자 리뷰 제외
  - `/summary`: `ApiResponse<ReviewSummaryResponseDto>`, `ReviewSummaryResponseDto(Long productId, long reviewCount, double averageRating, Map<Integer, Long> ratingCounts)`. ratingCounts는 1~5 키 항상 존재(없는 점수 0). 0건이면 count 0, avg 0.0, 분포 전부 0. 상품 없으면 `PRODUCT_NOT_FOUND`(findAllByProduct와 같은 방식). **집계는 DB 쿼리(예: GROUP BY rating)로 하고, 엔티티 전체 로딩 후 메모리 계산 금지**
- 범위 밖: user_id 인덱스(Flyway 필요 → 백로그), 평점 요약 캐싱·비정규화, pagopa-web 연동, SecurityConfig 변경
- 엔드포인트 구현 순서 (sprint-01과 같은 Outside-in):
  1. `ReviewControllerTest` 케이스 작성 → red 확인
  2. Controller 메서드 + 응답 DTO + Service 메서드 **시그니처만** (본문 `throw new UnsupportedOperationException()`) → green
  3. Service/Repository 테스트 작성 → red 확인
  4. Service/Repository 구현 → green
- 실행 순서: **TASK-014 → TASK-010 → TASK-011 → TASK-012 → TASK-013 → TASK-015 순차** (병렬 없음). 014는 010이 `@ControllerWithoutFilterSliceTest`를 쓰기 전에 끝나야 하고, 010·012는 같은 `ReviewController`/`ReviewControllerTest`를, 011·013은 같은 `ReviewService`/`ReviewRepository`/`ReviewJpaRepository`를 수정하므로 병렬 실행하지 않는다 (논리적으로는 `/me` 흐름(010→011)과 `/summary` 흐름(012→013)이 서로 독립). 015는 두 엔드포인트와 `@ControllerIntegrationTest`가 모두 있어야 한다
- 현재 코드에서 확인한 사실:
  - `review/presentation/ReviewController.java`: `@RequestMapping("/api/v1/reviews")` 아래 `POST`, `PATCH /{reviewId}`, `DELETE /{reviewId}`, `GET /products/{productId}`만 있음. `GET /{reviewId}`가 없어 `/me`와 충돌 없음. userId는 `@AuthenticationPrincipal(expression = "userId") Long userId`. 목록은 `@ParameterObject @PageableDefault(size = 20, page = 0) Pageable`. path variable에 `@Positive`/`@Validated` 없음
  - `review/application/ReviewService.findAllByProduct`: `@Transactional(readOnly = true)`, `productApi.existsById(productId)`가 false면 `BusinessException(PRODUCT_NOT_FOUND)`, 결과는 `OffsetPageResponseDto.from(Page)`. 의존성: `ReviewRepository`, `ReviewAuthorQuery`, `ProductApi`, `OrderItemApi`, `ApplicationEventPublisher`
  - 저장소는 2단 구조: 도메인 인터페이스 `review/domain/ReviewRepository.java`(Service가 의존)에 메서드를 선언하고, `review/infrastructure/persistence/ReviewJpaRepository.java`(`extends JpaRepository<Review, Long>, ReviewRepository`)에서 `@Override @Query`로 구현. → 새 조회 메서드도 **두 파일 모두** 수정해야 함
  - `ReviewJpaRepository.findAllWithDetailsByProductId`: `LEFT JOIN FETCH r.images`, `ORDER BY r.createdAt desc, r.id desc`, countQuery 별도. `default_batch_fetch_size: 100` 설정 있음 (`application.yml`, `application-test.yml`)
  - `review/domain/Review.java`: `rating` Integer 1~5(`@JdbcTypeCode(TINYINT)`), `userId`·`productId`·`orderItemId` Long 컬럼, `images`는 `@OneToMany`. `createdAt`은 `global/entity/BaseTimeEntity`의 `@CreatedDate`(JPA Auditing). 삭제는 `ReviewService.delete` → `deleteById`(하드 삭제) → 집계 시 삭제 필터 불필요
  - 인덱스: `idx_review_product_id_created_at(product_id, created_at)`(`Review` `@Index`, `V12__create_review_index.sql`)만 있음. user_id 인덱스 없음. 마지막 Flyway 버전 V13
  - DB 제약(`B5__baseline_schema.sql`): review에 `fk_review_order_item`, `fk_review_product`, `fk_review_user` FK + `uq_review_order_item_id` + `chk_review_rating`. 테스트 프로필은 `flyway.enabled: true`, `ddl-auto: validate` → **Repository 통합 테스트는 실제 user·product·order_item 행을 먼저 저장해야 하고, 리뷰마다 order_item이 달라야 함**
  - review 모듈 테스트 없음 (`src/test/java/com/commerce/pagopa/review/` 없음). 재사용 가능: `support/ControllerSliceTest`(TASK-014 이후 `ControllerWithoutFilterSliceTest`), `support/fixture/ReviewFixture`(`aReview(productId, orderItemId, userId)`, `aReview(content, rating, ...)`), `support/fixture/{User,Product,Order,OrderItem,...}Fixture`, `support/testcontainers/MySqlIntegrationTest`. Repository 테스트 선례: `ordering/infrastructure/persistence/OrderRepositoryTest`(`@Transactional @SpringBootTest @MySqlIntegrationTest`)
  - `@ControllerSliceTest`는 `@WebMvcTest(excludeFilters = JwtAuthenticationFilter·CurrentUserArgumentResolver·WebConfig)` + `@AutoConfigureMockMvc(addFilters = false)` + `@AliasFor(WebMvcTest.controllers) value()`. `@Target(TYPE) @Retention(RUNTIME)`만 있고 `@Documented`/`@Inherited`는 없음 → **보안 필터 체인이 동작하지 않아 슬라이스 테스트로는 401을 검증할 수 없음** (블로킹 이슈 #2 → 통합 테스트로 결정, TASK-015). 인증 principal은 `AssistantControllerTest`처럼 `@BeforeEach`에서 `CustomUserDetails(userId, email, roles)`로 `SecurityContextHolder`에 직접 설정
  - 401 선례: `assistant/chat/presentation/AssistantMessageDeleteAuthIntegrationTest`(`@SpringBootTest @AutoConfigureMockMvc @MySqlIntegrationTest`, 서비스 `@MockitoBean` + `verifyNoInteractions`, 헤더 없음 → `AUTH_001`)
  - `support/testcontainers/MySqlIntegrationTest.java`: `@Target(TYPE) @Retention(RUNTIME) @Documented @Inherited @ActiveProfiles("test") @Import({MySqlTestcontainersConfig, DatabaseCleanupConfig, MockVectorStoreTestConfig})`
  - `@SpringBootTest` + `@AutoConfigureMockMvc` + `@MySqlIntegrationTest`를 셋 다 직접 붙인 클래스는 정확히 3개: `assistant/chat/presentation/AssistantMessageDeleteAuthIntegrationTest.java`(26~29행, 26행이 주석), `merchant/presentation/SellerProductHideAuthIntegrationTest.java`(26~29행, 같은 구성), `merchant/presentation/SellerProductStaleReadIntegrationTest.java`(50~52행, 위에 Javadoc). 셋 다 인자 없는 `@SpringBootTest`/`@AutoConfigureMockMvc`. 나머지 `@SpringBootTest`·`@MySqlIntegrationTest` 사용처(`OrderRepositoryTest`, `ProductRepositoryTest`, `StockConcurrencyTest`, `PagopaApplicationTests`, `AssistantKnowledgeVectorStoreIntegrationTest`(`@SpringBootTest(...)` 인자 있음) 등)는 `@AutoConfigureMockMvc`가 없어 적용 대상 아님
  - 문자열 `ControllerSliceTest`가 나오는 `src/` 위치: `support/ControllerSliceTest.java`(정의), `AssistantControllerTest.java` 30(import)·41(어노테이션)·61(주석 "ControllerSliceTest는 addFilters=false라..."), `SellerProductControllerTest.java` 28·37·62(같은 주석), `AssistantMessageDeleteAuthIntegrationTest.java` 26(주석), `SellerProductHideAuthIntegrationTest.java` 26(주석). `src/` 밖에서는 `task-list.md`, `docs/tasks/sprint-01-delete-hide.md`(아카이브, 수정 안 함)뿐. 새 이름 `ControllerWithoutFilterSliceTest`는 문자열 `ControllerSliceTest`를 포함하지 않으므로 이름 변경 후 `grep -rn "ControllerSliceTest" src/` 결과는 0건이어야 함
  - 테스트 수 기준값: `claude-progress.txt`의 "30 classes, 184 tests / 1 skipped"는 2026-11-29T16:37 실행 기록이다. `SellerProductStaleReadIntegrationTest`는 그 뒤 커밋 ddc0c37(2026-11-30 14:02)에서 추가되었으므로 **184는 현재 값과 다를 수 있음** → TASK-014는 변경 전 실제 실행 결과를 기준값으로 삼는다
  - `ErrorCode.PRODUCT_NOT_FOUND` = 404, `PRODUCT_001`. 예외는 `global/exception/handler/GlobalExceptionHandler`(`@RestControllerAdvice`)가 처리
  - review 모듈 허용 의존성: `identity :: api`, `catalog :: api`, `ordering :: api` (`review/package-info.java`)

## 태스크 목록

### TASK-014: 테스트 지원 어노테이션 정리 — ControllerSliceTest → ControllerWithoutFilterSliceTest 이름 변경 + ControllerIntegrationTest 신설·적용
- 상태: ✅
- 복잡도: LOW
- 의존: 없음 (**스프린트에서 가장 먼저 실행**)
- verify: `./gradlew test` (전체. 동작 변경 없는 테스트 코드 리팩터라 대상 클래스만으로는 부족). 보조 확인: `./gradlew test --tests "com.commerce.pagopa.assistant.chat.presentation.AssistantControllerTest"`, `--tests "com.commerce.pagopa.merchant.presentation.SellerProductControllerTest"`, `--tests "com.commerce.pagopa.assistant.chat.presentation.AssistantMessageDeleteAuthIntegrationTest"`, `--tests "com.commerce.pagopa.merchant.presentation.SellerProductHideAuthIntegrationTest"`, `--tests "com.commerce.pagopa.merchant.presentation.SellerProductStaleReadIntegrationTest"`
- 구현 범위 (테스트 소스만, `src/main` 변경 없음):
  - src/test/java/com/commerce/pagopa/support/ControllerSliceTest.java → src/test/java/com/commerce/pagopa/support/ControllerWithoutFilterSliceTest.java (이름 변경, 어노테이션 타입명 외 내용 동일. `git mv` 권장)
  - src/test/java/com/commerce/pagopa/support/ControllerIntegrationTest.java (신규: `@Target(ElementType.TYPE) @Retention(RetentionPolicy.RUNTIME) @SpringBootTest @AutoConfigureMockMvc @MySqlIntegrationTest`. `@AutoConfigureMockMvc`는 `org.springframework.boot.webmvc.test.autoconfigure` 패키지. 속성 없음)
  - src/test/java/com/commerce/pagopa/assistant/chat/presentation/AssistantControllerTest.java (import·`@ControllerWithoutFilterSliceTest(AssistantController.class)`·61행 주석의 이름 갱신)
  - src/test/java/com/commerce/pagopa/merchant/presentation/SellerProductControllerTest.java (import·`@ControllerWithoutFilterSliceTest(SellerProductController.class)`·62행 주석의 이름 갱신)
  - src/test/java/com/commerce/pagopa/assistant/chat/presentation/AssistantMessageDeleteAuthIntegrationTest.java (세 어노테이션 → `@ControllerIntegrationTest`, 26행 주석을 "ControllerWithoutFilterSliceTest(addFilters = false)로는..."로 갱신, 쓰지 않게 된 import 정리)
  - src/test/java/com/commerce/pagopa/merchant/presentation/SellerProductHideAuthIntegrationTest.java (위와 같음)
  - src/test/java/com/commerce/pagopa/merchant/presentation/SellerProductStaleReadIntegrationTest.java (세 어노테이션 → `@ControllerIntegrationTest`, Javadoc 주석은 그대로, 쓰지 않게 된 import 정리)
- 경계: 위 7개 파일(이름 변경 1 + 신규 1 + 수정 5) 외 수정 금지. 테스트 본문(메서드·필드·mock 설정) 변경 금지. `docs/tasks/sprint-01-delete-hide.md` 수정 금지. 다른 `@SpringBootTest`/`@MySqlIntegrationTest` 사용 클래스(MockMvc 미사용)는 대상 아님
- 완료 기준:
  - [x] 변경 **전** `./gradlew test`를 실행해 tests/failures/errors/skipped 수를 메모에 기록 (기준값. `claude-progress.txt`의 184 tests / 1 skipped는 ddc0c37 이전 기록이라 참고값)
  - [x] 변경 **후** `./gradlew test` 전체 통과 (ApplicationModulithTest 포함), tests·skipped 수가 기준값과 동일하고 메모에 기록
  - [x] `grep -rn "ControllerSliceTest" src/` 결과 0건 (`ControllerWithoutFilterSliceTest`는 이 문자열을 포함하지 않음)
  - [x] 기존 3개 통합 테스트(`AssistantMessageDeleteAuthIntegrationTest`, `SellerProductHideAuthIntegrationTest`, `SellerProductStaleReadIntegrationTest`)에 `@SpringBootTest`·`@AutoConfigureMockMvc`·`@MySqlIntegrationTest` 직접 사용 잔존 0건 (각 파일 grep으로 확인, 해당 import도 없음)
  - [x] `ControllerIntegrationTest`·`ControllerWithoutFilterSliceTest`가 `@Target(ElementType.TYPE)`, `@Retention(RetentionPolicy.RUNTIME)`을 가짐
  - [x] `./gradlew compileTestJava` 통과, `./gradlew spotlessCheck` 통과
  - [x] 문자열 입력 없음 → ""·"  " 케이스 해당 없음
  - [x] Critic APPROVE
- 메모:
  - 기존 `ControllerSliceTest`에는 `@Documented`/`@Inherited`가 없고 `MySqlIntegrationTest`에는 있다. 결정은 "`@Target TYPE`, `@Retention RUNTIME` 규약을 따른다"까지라 `ControllerIntegrationTest`에 `@Documented`/`@Inherited`를 붙일지는 정해지지 않음 — Coder는 붙이지 않는 쪽(ControllerSliceTest와 동일)을 기본으로 하고 메모에 기록
  - Docker 필요 (통합 테스트 3개가 Testcontainers MySQL 사용)
  - [Coder] 기준값(변경 전 `./gradlew test --rerun-tasks`): 30 classes, 184 tests, 1 skipped, 0 failures, 0 errors. 변경 후 동일 (184 tests / 1 skipped / 0 fail / 0 error, BUILD SUCCESSFUL). spotlessCheck 통과
  - [Coder] `ControllerIntegrationTest`에는 `@Documented`/`@Inherited`를 붙이지 않음 (ControllerWithoutFilterSliceTest와 동일)

### TASK-010: 내 리뷰 목록 — Controller `GET /me` + ControllerTest (테스트 먼저)
- 상태: ✅
- 복잡도: LOW
- 의존: TASK-014
- verify: `./gradlew test --tests "com.commerce.pagopa.review.presentation.ReviewControllerTest"`
- 구현 범위:
  - src/test/java/com/commerce/pagopa/review/presentation/ReviewControllerTest.java (신규, `@ControllerWithoutFilterSliceTest(ReviewController.class)`, `ReviewService`는 `@MockitoBean`. **먼저** 작성 → red 확인)
  - src/main/java/com/commerce/pagopa/review/application/dto/response/MyReviewResponseDto.java (신규 record, 필드는 확정 형태 그대로. `from(Review)` 정적 팩토리는 여기서 만들어도 되고 TASK-011에서 만들어도 됨)
  - src/main/java/com/commerce/pagopa/review/presentation/ReviewController.java (`@GetMapping("/me")` 추가, `@AuthenticationPrincipal(expression = "userId") Long userId` + `@ParameterObject @PageableDefault(size = 20, page = 0) Pageable`)
  - src/main/java/com/commerce/pagopa/review/application/ReviewService.java (`OffsetPageResponseDto<MyReviewResponseDto> findAllByUser(Long userId, Pageable pageable)` 같은 메서드 **시그니처만**, 본문 `throw new UnsupportedOperationException()` — 구현은 TASK-011. 메서드명은 Coder 판단)
- 경계: 이 태스크는 Controller·응답 DTO·Service 시그니처까지만. Repository(`ReviewRepository`/`ReviewJpaRepository`)는 건드리지 않는다
- 완료 기준:
  - [x] 엔드포인트를 추가하기 전에 테스트가 실패(red)하는 것을 확인하고 메모에 기록
  - [x] 정상: 200 + `success:true`, `data.content[]`에 `reviewId·productId·rating·content·images·createdAt`, 페이지 필드(`page·size·totalElements·totalPages·hasNext`) 검증
  - [x] 빈 목록: Service mock이 빈 페이지를 반환하면 200 + `data.content` 빈 배열, `totalElements = 0`
  - [x] SecurityContext의 principal userId가 Service에 그대로 전달되는지 `verify`로 확인
  - [x] 페이지 파라미터 생략 시 Service에 size 20 / page 0 Pageable이 전달되는지 확인
  - 미인증 401: TASK-015에서 검증 (슬라이스 테스트는 필터가 꺼져 있어 검증 불가. 이 태스크 완료 조건 아님)
  - [x] 문자열 입력 없음 → ""·"  " 케이스 해당 없음
  - [x] `./gradlew compileTestJava` 통과
  - [x] `./gradlew test` 전체 통과 (ApplicationModulithTest 포함)
  - [x] Critic APPROVE
- 메모:
  - `/me`는 리터럴 경로라 기존 `/{reviewId}`(PATCH/DELETE)와 메서드도 달라 매핑 충돌 없음
  - `createdAt`(LocalDateTime) JSON 직렬화 형식은 기존 Jackson 설정을 따른다. 테스트에서는 형식을 새로 정하지 말고 존재·값만 확인
  - [Coder] red 확인: 엔드포인트 추가 전 `ReviewControllerTest` 3 tests / 3 failed (AssertionError, `/me` 미매핑). 구현 후 3 pass
  - [Coder] 메서드명: Controller `getAllByUser`, Service `findAllByUser(Long userId, Pageable)` (본문 `UnsupportedOperationException`, TASK-011에서 구현). `MyReviewResponseDto`에 `from(Review)`는 미작성 (TASK-011)
  - [Coder] 테스트는 `@MockitoBean(name = "reviewOwnerValidator")`를 추가로 등록 (컨트롤러의 `@PreAuthorize` 참조 빈)

### TASK-011: 내 리뷰 목록 — Service·Repository 구현 + 테스트 (테스트 먼저)
- 상태: ✅
- 복잡도: MEDIUM
- 의존: TASK-010
- verify: `./gradlew test --tests "com.commerce.pagopa.review.infrastructure.persistence.ReviewRepositoryTest"` + `./gradlew test --tests "com.commerce.pagopa.review.application.ReviewServiceTest"`
- 구현 범위:
  - src/test/java/com/commerce/pagopa/review/infrastructure/persistence/ReviewRepositoryTest.java (신규, `OrderRepositoryTest` 패턴 `@Transactional @SpringBootTest @MySqlIntegrationTest`. **먼저** 작성 → red 확인)
  - src/test/java/com/commerce/pagopa/review/application/ReviewServiceTest.java (신규, Repository mock 단위 테스트. 필요 없으면 Coder가 이유를 메모에 남기고 생략 가능 — 핵심 검증은 Repository 테스트)
  - src/main/java/com/commerce/pagopa/review/domain/ReviewRepository.java (`Page<Review> findAllWithDetailsByUserId(Long userId, Pageable pageable)` 선언)
  - src/main/java/com/commerce/pagopa/review/infrastructure/persistence/ReviewJpaRepository.java (`@Override @Query` — 기존 `findAllWithDetailsByProductId`와 같은 형태: `LEFT JOIN FETCH r.images`, `WHERE r.userId = :userId`, `ORDER BY r.createdAt desc, r.id desc`, 별도 countQuery)
  - src/main/java/com/commerce/pagopa/review/application/ReviewService.java (TASK-010 시그니처 본문 구현, `@Transactional(readOnly = true)`)
  - src/main/java/com/commerce/pagopa/review/application/dto/response/MyReviewResponseDto.java (`from(Review)`가 TASK-010에서 없었다면 추가)
- 완료 기준:
  - [x] 다른 사용자 리뷰 제외: 사용자 A·B 리뷰를 섞어 저장 → A 조회 결과에 B 리뷰 없음, `totalElements`가 A 건수와 같음
  - [x] 정렬: createdAt desc, (createdAt이 같으면) id desc 순서 검증
  - [x] 0건 사용자 → 빈 페이지 (예외 아님)
  - [x] 이미지가 `ReviewImageResponseDto`로 매핑되고, 페이지 크기가 이미지 개수 때문에 틀어지지 않음 (리뷰 1건에 이미지 2장 이상 케이스 포함)
  - [x] OSIV 비활성 상태에서 트랜잭션 밖 지연 로딩 없음 (DTO 변환이 `@Transactional(readOnly = true)` 안에서 끝남)
  - [x] TASK-010의 `ReviewControllerTest` 계속 통과
  - [x] `./gradlew test` 전체 통과 (ApplicationModulithTest 포함)
  - [x] Critic APPROVE
- 메모:
  - review 테이블에 user·product·order_item FK와 `uq_review_order_item_id`가 있어 테스트 데이터는 실제 행을 먼저 만들어야 함 (리뷰마다 order_item 별도). 기존 Fixture 조합은 Coder가 확인
  - `createdAt`은 JPA Auditing이 채우므로 정렬 테스트에서 시각을 어떻게 다르게 만들지(저장 간격, `EntityManager` 네이티브 UPDATE 등)는 Coder 판단. createdAt 동일 시 id desc 검증도 포함
  - user_id 인덱스 없음 → 풀스캔 가능성. 인덱스 추가는 백로그(범위 밖)
  - `ReviewService` 생성자 의존성이 5개(`ReviewRepository`, `ReviewAuthorQuery`, `ProductApi`, `OrderItemApi`, `ApplicationEventPublisher`)라 ServiceTest에서는 모두 mock 필요
  - [Coder] red 확인: ReviewRepositoryTest 먼저 작성 후 compileTestJava → `findAllWithDetailsByUserId` cannot find symbol(컴파일 실패)로 red 확인, 이후 구현
  - [Coder] 정렬 테스트 데이터: 리뷰 4건 저장 후 `em.createQuery("update Review r set r.createdAt = ...")` bulk update로 createdAt 보정(2건은 동일 시각 → id desc 검증), flush+clear 후 조회. 리뷰마다 Order+OrderItem(addOrderItem + em.flush) 별도 생성
  - [Coder] HHH90003004 경고(firstResult/maxResults with collection fetch; applying in memory)가 ReviewRepositoryTest 실행 로그에 실제로 출력됨. 기존 findAllWithDetailsByProductId와 같은 구조라 설계 변경 없이 유지 — 리뷰·이미지가 많은 사용자에서 메모리 페이지네이션 위험, 개선(@BatchSize/2단계 조회)은 별도 백로그 후보
  - [Coder] ReviewServiceTest 작성(Repository mock, 매핑·빈 페이지 2건). 전체 ./gradlew test 193건 중 skipped 1, fail 0
  - [Coder] 정렬 테스트 수정(Critic 반려 대응): createdAt을 저장 순서와 역전(firstSaved=base+2d, 동률 2건=base+1d, lastSaved=base). ORDER BY를 `r.id desc`로 임시 변경 시 테스트 FAIL 확인 후 원복
  - [Advisor] 경과: 1차 Critic CONDITIONAL REJECT(정렬 테스트의 createdAt 순서가 id 순서와 같아 `ORDER BY r.id desc`만으로도 통과) → 위 정렬 테스트 수정 → 2차 Critic APPROVE (2026-12-01). 세션 중단·재개 있었음

### TASK-012: 평점 요약 — Controller `GET /products/{productId}/summary` + ControllerTest (테스트 먼저)
- 상태: ✅
- 복잡도: LOW
- 의존: TASK-011 (논리적으로는 독립. 같은 `ReviewController`/`ReviewControllerTest`/`ReviewService`를 수정하므로 순차 실행)
- verify: `./gradlew test --tests "com.commerce.pagopa.review.presentation.ReviewControllerTest"`
- 구현 범위:
  - src/test/java/com/commerce/pagopa/review/presentation/ReviewControllerTest.java (케이스 추가, **먼저** 작성 → red 확인)
  - src/main/java/com/commerce/pagopa/review/application/dto/response/ReviewSummaryResponseDto.java (신규 record, 확정 형태 `(Long productId, long reviewCount, double averageRating, Map<Integer, Long> ratingCounts)`)
  - src/main/java/com/commerce/pagopa/review/presentation/ReviewController.java (`@GetMapping("/products/{productId}/summary")` 추가)
  - src/main/java/com/commerce/pagopa/review/application/ReviewService.java (`ReviewSummaryResponseDto getSummary(Long productId)` 같은 메서드 **시그니처만**, 본문 `throw new UnsupportedOperationException()` — 구현은 TASK-013. 메서드명은 Coder 판단)
- 경계: Controller·응답 DTO·Service 시그니처까지만. 집계 쿼리·평균 계산·1~5 키 채우기는 TASK-013
- 완료 기준:
  - [x] 엔드포인트를 추가하기 전에 테스트가 실패(red)하는 것을 확인하고 메모에 기록
  - [x] 정상: 200 + `data.productId·reviewCount·averageRating·ratingCounts` 검증 (Map 키는 JSON에서 문자열 `"1"`~`"5"`로 직렬화되므로 jsonPath는 `$.data.ratingCounts['1']` 형태). mock 응답의 `averageRating`을 `4.3`으로 두고 `jsonPath("$.data.averageRating").value(4.3)`로 확인 (double 직렬화 형태 확인용)
  - [x] 0건: Service mock이 `(productId, 0, 0.0, {1..5 → 0})`을 반환 → 200, `averageRating = 0.0`, 분포 5개 키 모두 0
  - [x] 빠진 점수 0 채움: mock 응답에 일부 점수만 값이 있고 나머지 0인 경우 5개 키가 모두 응답에 존재
  - [x] 상품 없음: Service mock이 `BusinessException(PRODUCT_NOT_FOUND)` → 404 + `success:false`, `PRODUCT_001`
  - [x] 기존 `GET /products/{productId}`(상품별 리뷰 목록)와 매핑이 겹치지 않음 (기존 엔드포인트 테스트가 있다면 함께 통과)
  - 미인증 401: TASK-015에서 검증 (슬라이스 테스트는 필터가 꺼져 있어 검증 불가. 이 태스크 완료 조건 아님)
  - [x] 문자열 입력 없음 → ""·"  " 케이스 해당 없음
  - [x] `./gradlew test` 전체 통과 (ApplicationModulithTest 포함)
  - [x] Critic APPROVE
- 메모:
  - Controller 슬라이스 테스트는 Service를 mock하므로 "0 채움"·"0건" 케이스는 응답 직렬화 형태 검증이다. 실제 채움 로직 검증은 TASK-013
  - 기존 컨트롤러가 path variable에 `@Positive`를 쓰지 않으므로 이 태스크에서도 추가하지 않는다 (요구사항에 없음)
  - [Coder] red 확인: DTO·Service 시그니처(getSummary)만 먼저 만들고 Controller 매핑 없이 `ReviewControllerTest` 실행 → 8 tests 중 신규 5개 FAILED, 기존 3개 pass. 이후 `@GetMapping("/products/{productId}/summary") getSummary` 추가 → 8/8 pass. 전체 `./gradlew test` 198 tests / 0 fail / 1 skipped
  - [Coder] 메서드명: Service `getSummary(Long productId)`, Controller `getSummary`

### TASK-013: 평점 요약 — 집계 쿼리·Service 구현 + 테스트 (테스트 먼저)
- 상태: ✅
- 복잡도: MEDIUM
- 의존: TASK-012
- verify: `./gradlew test --tests "com.commerce.pagopa.review.infrastructure.persistence.ReviewRepositoryTest"` + `./gradlew test --tests "com.commerce.pagopa.review.application.ReviewServiceTest"`
- 구현 범위:
  - src/test/java/com/commerce/pagopa/review/infrastructure/persistence/ReviewRepositoryTest.java (집계 케이스 추가, **먼저** 작성 → red 확인)
  - src/test/java/com/commerce/pagopa/review/application/ReviewServiceTest.java (요약 케이스 추가 — 없으면 신규)
  - src/main/java/com/commerce/pagopa/review/domain/ReviewRepository.java (점수별 개수 집계 메서드 선언)
  - src/main/java/com/commerce/pagopa/review/infrastructure/persistence/ReviewJpaRepository.java (`@Override @Query` 집계 쿼리, 예: `WHERE r.productId = :productId GROUP BY r.rating`)
  - 집계 결과 타입이 필요하면 review 모듈 안에 projection(record/interface) 1개 추가 — 위치·이름은 Coder 판단 (예: `review/domain/` 아래)
  - src/main/java/com/commerce/pagopa/review/application/ReviewService.java (TASK-012 시그니처 본문 구현, `@Transactional(readOnly = true)`: `productApi.existsById` false → `PRODUCT_NOT_FOUND`, 1~5 키 0 채움, 개수·평균 계산)
  - src/main/java/com/commerce/pagopa/review/application/dto/response/ReviewSummaryResponseDto.java (정적 팩토리가 필요하면 추가)
- 완료 기준:
  - [x] 집계가 DB 쿼리로 수행됨 — `findAll`/`findAllWithDetailsByProductId` 등으로 엔티티를 전부 로딩해 메모리에서 세지 않음 (Critic이 코드로 확인)
  - [x] 집계 결과: 점수 분포가 섞인 리뷰를 저장 → 점수별 개수·총 개수·평균이 정확함. 다른 상품의 리뷰는 포함되지 않음
  - [x] 빠진 점수 0 채움: 예) 5점·3점만 있는 상품 → `ratingCounts`에 1~5 키 모두 있고 1·2·4점은 0
  - [x] 0건 상품 → `reviewCount = 0`, `averageRating = 0.0`, 분포 전부 0 (예외 아님, 0으로 나누기 없음)
  - [x] 상품 없음 → `BusinessException(PRODUCT_NOT_FOUND)`, 집계 쿼리 호출 안 함
  - [x] 평균 반올림 경계값 (HALF_UP, 소수 첫째 자리): **4.25 → 4.3**, **4.24 → 4.2** 테스트 존재·통과
  - [x] 소수 첫째 자리 검증은 **Service 결과 검증**으로 한다: `ReviewServiceTest`에서 Service가 반환한 `ReviewSummaryResponseDto.averageRating()`을 `isEqualTo(4.3)` / `isEqualTo(4.2)` / 정수 평균 케이스(예: 4,4 → `isEqualTo(4.0)`)로 **정확 일치** 비교 (`isCloseTo`·오차 허용 비교 금지 — 4.2999…나 4.25가 그대로 나오면 실패해야 함)
  - [x] 응답 필드 타입은 `double` 유지 (`ReviewSummaryResponseDto` 시그니처 변경 없음, BigDecimal·String으로 바꾸지 않음)
  - [x] 평균 값 타입 처리(DB AVG 결과 타입, Double/BigDecimal 변환, 또는 분포로부터 계산)는 구현 세부 — Coder가 선택하고 메모에 기록
  - [x] TASK-010~012 테스트 계속 통과
  - [x] `./gradlew test` 전체 통과 (ApplicationModulithTest 포함)
  - [x] Critic APPROVE
- 메모:
  - 경계값 산술 참고: 4.25는 리뷰 4건(예: 5,5,4,3 → 17/4)으로 만들 수 있지만, 4.24는 평균이 정확히 4.24가 되려면 최소 25건(합 106)이 필요하다. 경계값 테스트를 Repository 통합 테스트로 할지, 집계 결과를 mock한 ServiceTest로 할지는 Coder 판단 (두 경계 모두 어딘가에서 검증되어야 함)
  - `ratingCounts`의 Map 구현체·키 순서는 요구사항에 없음. 1~5 키 존재만 보장하면 됨
  - JSON 직렬화 형태(double `4.3` → JSON `4.3`)는 TASK-012 ControllerTest에서 확인한다. 이 태스크는 Service가 소수 첫째 자리로 반올림된 double을 만드는지만 책임진다
  - [Coder] 구현: `GROUP BY r.rating` 1회 쿼리(`RatingCount(rating, count)` projection, review/domain) → `ReviewSummaryResponseDto.of`에서 1~5 0 채움, 정수 합/개수를 `BigDecimal.divide(scale 1, HALF_UP)`로 평균 계산(DB AVG·double 나눗셈 미사용 → 4.15 같은 이진 오차 회피). 경계값(4.25/4.24/정수/4.15)은 ServiceTest에서 분포 mock으로 검증. red 확인: ServiceTest 7건 UnsupportedOperationException, RepositoryTest는 컴파일 red(RatingCount·메서드 없음)

### TASK-015: 리뷰 조회 API 미인증 401 통합 테스트 (토큰 없음 / 토큰 무효)
- 상태: ✅
- 복잡도: LOW
- 의존: TASK-014, TASK-011, TASK-013 (두 엔드포인트와 `@ControllerIntegrationTest`가 있어야 함)
- verify: `./gradlew test --tests "com.commerce.pagopa.review.presentation.ReviewQueryAuthIntegrationTest"` (**Docker 필요** — Testcontainers MySQL)
- 구현 범위:
  - src/test/java/com/commerce/pagopa/review/presentation/ReviewQueryAuthIntegrationTest.java (신규, 이름은 가칭. `@ControllerIntegrationTest`, `ReviewService`는 `@MockitoBean`. `assistant/chat/presentation/AssistantMessageDeleteAuthIntegrationTest` 패턴 참고)
- 경계: 테스트 파일 1개만 추가. 프로덕션 코드·SecurityConfig 변경 금지
- 완료 기준:
  - [x] `GET /api/v1/reviews/me` — Authorization 헤더 없음 → 401 + `AUTH_001`
  - [x] `GET /api/v1/reviews/me` — 잘못된 토큰 → 401 + `AUTH_003`
  - [x] `GET /api/v1/reviews/products/{productId}/summary` — Authorization 헤더 없음 → 401 + `AUTH_001`
  - [x] `GET /api/v1/reviews/products/{productId}/summary` — 잘못된 토큰 → 401 + `AUTH_003`
  - [x] 각 케이스에서 `ReviewService` 호출 없음 (`verifyNoInteractions`)
  - [x] 프로덕션 코드 변경 없음 (`git diff --stat -- src/main` 비어 있음)
  - [x] 문자열 입력 없음 → ""·"  " 케이스 해당 없음 (토큰 값은 요청 DTO 입력 검증 대상 아님)
  - [x] `./gradlew test` 전체 통과 (ApplicationModulithTest 포함)
  - [x] Critic APPROVE
- 메모:
  - "잘못된 토큰" 헤더 형태와 AUTH_001/AUTH_003 검증 방식은 `AssistantMessageDeleteAuthIntegrationTest`·`SellerProductHideAuthIntegrationTest`의 기존 케이스를 그대로 따른다 (sprint-01 TASK-006 선례)
  - [Coder] `ReviewQueryAuthIntegrationTest` 6 tests(2 엔드포인트 × 헤더 없음/형식 오류 토큰/다른 키 서명 토큰) 모두 pass, 프로덕션 변경 없음. 전체 `./gradlew test` 213 tests / 0 fail / 1 skipped


## 백로그 (지난 스프린트에서 분리만 하고 아직 등록하지 않은 태스크)
- 주문 취소 lost update 회귀 테스트 — `OrderService.cancelPendingOrder`가 잠금 전 status로 `validateCancelable` 판단. OSIV 비활성화로 함께 고쳐졌을 것으로 보지만 재현 테스트 없음 (출처: TASK-009 메모)
- 관리자 상품 상태 변경 API — pagopa-web `src/pages/admin/AdminProductsPage.js`가 `/admin/products/{productId}/status`에 `{status}` 바디를 보내지만 백엔드 엔드포인트 없음 (출처: TASK-008 메모)
- review `user_id` 인덱스 추가 — `GET /api/v1/reviews/me`(TASK-011)가 `WHERE user_id = ? ORDER BY created_at desc, id desc`로 조회하지만 user_id 인덱스가 없음(현재 `idx_review_product_id_created_at`만). 새 Flyway 마이그레이션(V14~) 필요 (출처: sprint-02 범위 밖)
- 리뷰 목록 쿼리 메모리 페이지네이션 개선 — `findAllWithDetailsByProductId`·`findAllWithDetailsByUserId`가 `LEFT JOIN FETCH r.images` + Pageable 조합이라 HHH90003004(collection fetch + firstResult/maxResults, 메모리에서 페이징) 경고가 실제로 발생. 후보: `@BatchSize`/`default_batch_fetch_size`, ID 먼저 페이징 후 2단계 조회. 사용자에게 옵션 제시 후 결정 (출처: TASK-011 메모)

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
| TASK-014 | 테스트 지원 어노테이션 정리 — ControllerSliceTest → ControllerWithoutFilterSliceTest 이름 변경 + ControllerIntegrationTest 신설·적용 | 2026-11-30 | APPROVE | - |
| TASK-010 | 내 리뷰 목록 — Controller `GET /me` + ControllerTest | 2026-11-30 | APPROVE | - |
| TASK-011 | 내 리뷰 목록 — Service·Repository 구현 + 테스트 | 2026-12-01 | APPROVE | - |
| TASK-012 | 평점 요약 — Controller `GET /products/{productId}/summary` + ControllerTest | 2026-12-01 | APPROVE | - |
| TASK-013 | 평점 요약 — 집계 쿼리·Service 구현 + 테스트 | 2026-12-01 | APPROVE | - |
| TASK-015 | 리뷰 조회 API 미인증 401 통합 테스트 (토큰 없음 / 토큰 무효) | 2026-12-01 | APPROVE | - |

## 블로킹 이슈

(#1은 2026-11-30 해결, 내용은 [sprint-01](docs/tasks/sprint-01-delete-hide.md) 참고)

### #2: 미인증 401을 `ReviewControllerTest`(@ControllerSliceTest)로 검증할 수 없음 (sprint-02, 2026-11-30 등록) — 해결됨 (2026-11-30)
- 해결: 사용자 결정 (a) 통합 테스트로 401 검증 — `@ControllerIntegrationTest` 신설(TASK-014) 후 TASK-015 `ReviewQueryAuthIntegrationTest`로 검증 (2026-11-30)
- 요구사항: "엔드포인트마다 `ReviewControllerTest`(@ControllerSliceTest) — 1번: 정상 200, 빈 목록 200, **미인증 401**"
- 사실: `src/test/java/com/commerce/pagopa/support/ControllerSliceTest.java`가 `@AutoConfigureMockMvc(addFilters = false)`이고 `JwtAuthenticationFilter`를 스캔에서 제외함 → 보안 필터 체인이 돌지 않아 401이 나오지 않음. sprint-01에서도 같은 이유로 401을 별도 통합 테스트(TASK-006, `AssistantMessageDeleteAuthIntegrationTest`)로 분리했음
