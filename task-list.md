# task-list.md
> Planner Agent가 관리. 상태: 🔲 대기 / 🔄 진행중 / ✅ 완료 / ❌ 블로킹
> 태스크 ID는 스프린트가 바뀌어도 이어서 매긴다 (스프린트마다 다시 001부터 시작하지 않음). **다음 ID: TASK-019**
> 종료된 스프린트의 상세 내용은 `docs/tasks/`에 있다 (AGENTS.md Planner "스프린트 종료" 참고).

## 현재 스프린트: Sprint 05 — 주문 취소 lost update 회귀 테스트
> 브랜치: `sprint-05-order-cancel-regression` (main 0e7b183에서 분기) · 종료 시 아카이브: `docs/tasks/sprint-05-order-cancel-regression.md`

- 목표: 주문 취소(`PATCH /api/v1/orders/{id}/cancel`)에서 소유권 검사(`@PreAuthorize`)가 주문을 잠금 없이 먼저 읽은 뒤 다른 트랜잭션이 주문 상태를 바꿔도, 취소 처리가 잠금 후 최신 status로 판단하는지 재현 테스트로 고정한다 (TASK-009 OSIV 비활성화의 주문 취소 경로 회귀 테스트)
- 기한: 미정
- 확정된 결정:
  1. (2026-12-02 사용자) 백로그 2건 중 이 항목만 진행. "관리자 상품 상태 변경 API"는 백로그에 그대로 둔다
  2. 프로덕션 코드 변경 없음 예상 — 테스트만 추가한다. 재현 결과 버그가 남아 있으면(현재 설정에서 green이 안 나오면) Coder는 프로덕션 코드를 고치지 말고 보고 후 멈춘다
  3. 재현 방식은 기존 회귀 테스트 `src/test/java/com/commerce/pagopa/merchant/presentation/SellerProductStaleReadIntegrationTest.java` 패턴을 따른다 (`@ControllerIntegrationTest` + MockMvc + 리포지토리 `@MockitoSpyBean` + `doAnswer`에서 별도 스레드 `JdbcTemplate` 자동 커밋 UPDATE)
- 범위 밖: 프로덕션 코드(`OrderService`, `OrderOwnerValidator`, `Order`, `application*.yml`) 변경, 결제 후 취소(`cancelAfterPayment`) 경로, `StockConcurrencyTest` 수정, 응답 DTO·Flyway 마이그레이션, pagopa-web
- 실행 순서: TASK-018 단일 태스크
- 현재 코드에서 확인한 사실:
  - `src/main/java/com/commerce/pagopa/ordering/presentation/OrderController.java`: 43행 `@RequestMapping("/api/v1/orders")`, 134~143행 `@PatchMapping("/{id}/cancel")` + `@PreAuthorize("@orderOwnerValidator.isOwner(#orderId, principal.userId)")` → `orderService.cancelPendingOrder(orderId)` → `ResponseEntity.ok(ApiResponse.ok(...))`
  - `src/main/java/com/commerce/pagopa/ordering/application/OrderService.java` 128~148행 `cancelPendingOrder`(`@Transactional`): `orderRepository.findByIdForUpdateOrThrow(orderId)` → `order.cancelBeforePayment(LocalDateTime.now())` → `orderStockRestorer.restore(order)` → `productApi.findAllByIds(...)` → `OrderStockResponseDto.from(order, summary)`
  - `src/main/java/com/commerce/pagopa/ordering/presentation/security/OrderOwnerValidator.java`: `findResource`가 `orderRepository.findById(orderId)`로 `Order` 엔티티를 잠금 없이 로드, `extractOwnerId`는 `order.getUserId()`만 읽음 (리포지토리 추가 호출 없음). 부모 `src/main/java/com/commerce/pagopa/global/validator/OwnerValidator.java`의 `isOwner`는 `@Transactional(readOnly = true)`
  - 위 사실에 따른 차이: `SellerProductStaleReadIntegrationTest`는 `extractOwnerId`가 호출하는 `SellerRepository.findByIdOrThrow`에 끼어들지만, 주문 경로에는 그런 후속 호출이 없다. 따라서 끼어드는 지점은 `OrderRepository.findById` 자체이며, `doAnswer`에서 **먼저 `invocation.callRealMethod()`로 주문을 로드한 뒤** 다른 트랜잭션 UPDATE를 실행하고 로드 결과를 반환해야 "로드 후 변경"이 재현된다
  - `src/main/java/com/commerce/pagopa/ordering/domain/order/OrderRepository.java`: 도메인 인터페이스. `findById`, `findByIdForUpdate`, default `findByIdOrThrow`(내부에서 `findById` 호출), default `findByIdForUpdateOrThrow`. 구현은 `ordering/infrastructure/persistence/OrderJpaRepository.java` (`JpaRepository<Order, Long>, OrderRepository, OrderRepositoryCustom` 확장, `findByIdForUpdate`는 `@Lock(PESSIMISTIC_WRITE)` JPQL). `SellerRepository`도 같은 구조(`SellerJpaRepository extends JpaRepository<Seller, Long>, SellerRepository`)이고 기존 테스트에서 `@MockitoSpyBean`으로 spy가 동작함
  - `src/main/java/com/commerce/pagopa/ordering/domain/order/OrderStatus.java`: `PENDING_PAYMENT`, `CONFIRMED`, `COMPLETED`, `CANCELED`. **`PAID`는 없음** — 결제 확정은 `Order.confirmPayment`가 `CONFIRMED`로 바꿈
  - `src/main/java/com/commerce/pagopa/ordering/domain/order/Order.java`: 테이블 `orders`, 컬럼 `order_id`, `status`(EnumType.STRING), `ordered_at`, `canceled_at`, `user_id`. `cancelBeforePayment` → `validateCancelable()`(status != `PENDING_PAYMENT`이면 `BusinessException(ORDER_CANNOT_CANCEL)`) → `changeToCanceled`(status `CANCELED`, `canceledAt` 설정). `Order.init(userId)`는 `PENDING_PAYMENT` + `orderedAt=now`. `orderItems`는 `@OneToMany(mappedBy="order", cascade=PERSIST)`, `addOrderItem(OrderItem)`
  - `src/main/java/com/commerce/pagopa/global/response/ErrorCode.java` 82~84행: `ORDER_CANNOT_CANCEL(HttpStatus.BAD_REQUEST, "ORDER_003", "취소할 수 없는 주문 상태입니다.")`
  - `src/main/java/com/commerce/pagopa/ordering/application/OrderStockRestorer.java`: `order.getOrderItems()`의 `(productId, orderQuantity)`로 `productStockApi.restoreStocks(...)` 호출 → 잘못 취소되면 상품 `stock_quantity`가 늘어남 (이중 복구 검출 지점)
  - `src/main/resources/application.yml` 13행: `open-in-view: false` (TASK-009 결과)
  - 테스트 지원: `src/test/java/com/commerce/pagopa/support/ControllerIntegrationTest.java` = `@SpringBootTest @AutoConfigureMockMvc @MySqlIntegrationTest` (Docker 필요). 픽스처 `support/fixture/OrderFixture.anOrder(buyerId)`(= `Order.init`), `OrderItemFixture.anOrderItem(productName, price, productId, order)`(수량 1), `ProductFixture.aProduct(leaf, sellerId, stock)`, `UserFixture`, `RoleFixture`, `UserRoleFixture`, `SellerFixture`, `CategoryFixture`. `support/testcontainers/DatabaseCleaner`
  - `src/test/java/com/commerce/pagopa/ordering/` 아래에는 `application/StockConcurrencyTest.java`, `infrastructure/persistence/OrderRepositoryTest.java`만 있고 `presentation/` 테스트는 없음. `StockConcurrencyTest.동시_주문취소하면_정확히_1번만_성공`(340행~)은 `orderService`를 직접 호출하므로 `@PreAuthorize` 선로드 경로를 타지 않음
  - sprint-01 TASK-009 기록(`docs/tasks/sprint-01-delete-hide.md` 237행 버그 경로, 270~272행 메모): Hibernate는 이미 관리 중인 인스턴스를 `FOR UPDATE` 조회로 갱신하지 않음 — OSIV가 켜져 있으면 소유권 검사가 로드한 잠금 전 인스턴스로 판단
  - 확인하지 못한 것: 에러 응답 바디의 에러 코드 필드명(`ApiResponse`/`@RestControllerAdvice` 구조) → Coder가 읽고 맞춘다

## 태스크 목록

### TASK-018: 주문 취소 stale read 회귀 테스트 — 소유권 검사 후 다른 트랜잭션이 바꾼 주문 상태로 취소 가능 여부 판단
- 상태: ✅
- 복잡도: LOW (테스트 1개 클래스, 프로덕션 코드 변경 없음)
- 의존: 없음
- verify: `./gradlew test --tests "com.commerce.pagopa.ordering.presentation.OrderCancelStaleReadIntegrationTest"` 그리고 전체 `./gradlew test` (Docker 켠 상태)
- 구현 범위:
  - src/test/java/com/commerce/pagopa/ordering/presentation/OrderCancelStaleReadIntegrationTest.java (신규. `SellerProductStaleReadIntegrationTest`를 참고 패턴으로 삼는다)
- 경계: 위 1개 파일 외 수정 금지. 특히 `OrderService`, `OrderOwnerValidator`, `Order`, `OrderRepository`/`OrderJpaRepository`, `application*.yml`, `StockConcurrencyTest`, 픽스처 클래스는 수정하지 않는다 (픽스처가 부족하면 테스트 클래스 안 private 헬퍼로 해결)
- 재현 방식 (가안 — 세부는 Coder가 정하되 아래 핵심은 지킨다):
  - `@ControllerIntegrationTest` + `MockMvc` + 구매자(`ROLE_USER`) JWT(`JwtTokenProvider.generateAccessToken`)로 `PATCH /api/v1/orders/{id}/cancel` 호출
  - `@MockitoSpyBean OrderRepository`의 `findById`를 `doAnswer`로 감싸서: (1) `callRealMethod()`로 주문 로드 → (2) `CompletableFuture.runAsync(...).join()`으로 별도 스레드·자동 커밋 `JdbcTemplate` UPDATE 실행 → (3) (1)의 결과 반환. stub은 데이터 저장이 끝난 뒤 테스트 본문에서 건다
  - 데이터: `PENDING_PAYMENT` 주문 1건 + 주문 항목(상품 재고 기준값 기록). 주문 생성은 픽스처(`OrderFixture` + `OrderItemFixture` + `addOrderItem`, cascade PERSIST) 또는 `OrderService.order` 중 택1 — 선택 이유를 메모에 기록
- 시나리오 (각각 테스트 메서드, `@DisplayName` 한국어):
  1. 결제 확정 끼어들기: 소유권 검사 직후 다른 트랜잭션이 `orders.status`를 `CONFIRMED`로 변경 → 응답 400 + `ORDER_003`(`ORDER_CANNOT_CANCEL`), DB `orders.status` = `CONFIRMED` 유지, `canceled_at` NULL, 상품 `stock_quantity` 기준값 그대로 (재고 복구 없음)
  2. 다른 취소 끼어들기: 소유권 검사 직후 다른 트랜잭션이 `status='CANCELED'`, `canceled_at` 설정 → 응답 400 + `ORDER_003`, DB status `CANCELED`, 상품 `stock_quantity` 기준값 그대로 (이중 재고 복구 없음)
- red 확인 (일시 변경, **커밋하지 않음**):
  - 테스트 작성 후 일시적으로 OSIV를 켠 상태(예: 테스트 클래스에 임시 `@TestPropertySource(properties = "spring.jpa.open-in-view=true")`)로 실행해 두 시나리오가 실패(red)하는지 확인 → 원복 후 green 확인. 실패 내용(받은 상태 코드, DB status·재고 값)을 메모에 기록
  - OSIV를 켜도 red가 나오지 않으면 테스트가 선로드 경로를 타지 않는 것일 수 있으므로(예: spy가 `findById`에 걸리지 않음) 원인을 확인해 고치고, 그래도 재현이 안 되면 보고 후 멈춘다
  - OSIV를 끈 원래 상태에서 green이 안 나오면(= 버그 잔존) **프로덕션 코드를 고치지 말고** 실패 내용을 메모에 기록하고 보고 후 멈춘다
- 완료 기준:
  - [x] 시나리오 1·2 테스트가 현재 코드(`open-in-view: false`)에서 green
  - [x] 일시적 `open-in-view=true`에서 두 시나리오 red 확인 기록 (일시 변경은 원복, 커밋 diff에 없음)
  - [x] 변경 파일은 `OrderCancelStaleReadIntegrationTest.java` 1개뿐 (task-list.md 제외, `git status`로 확인)
  - [x] `./gradlew test --tests "com.commerce.pagopa.ordering.presentation.OrderCancelStaleReadIntegrationTest"` 통과
  - [x] `./gradlew test` 전체 통과 (Docker 켠 상태, `ApplicationModulithTest` 포함)
  - [x] `./gradlew spotlessCheck` 통과
  - [x] Critic APPROVE
- 메모:
  - 브리프 가안의 "결제 확정 PAID"는 실제 enum 기준 `CONFIRMED`로 바꿔 적음 (`OrderStatus.java` 확인)
  - [Coder 2026-12-02] 주문 생성 방식: 픽스처(`OrderFixture`+`OrderItemFixture`+`addOrderItem`, cascade PERSIST) 선택. `OrderService.order`는 재고를 차감하고 결제 흐름을 타 기준 재고를 직접 통제하기 어렵고 이 테스트의 관심사(취소 경로)와 무관
  - [Coder] 가안 변경: `@MockitoSpyBean OrderRepository`(JPA 프록시 spy)에서 `callRealMethod()`는 "Cannot call abstract real method" 예외(500)라 불가. 대신 doAnswer 안에서 같은 트랜잭션의 공유 `EntityManager.find(Order.class, id)`로 로드해 `Optional`로 반환 → 별도 스레드 UPDATE(AtomicBoolean으로 1회) 순서 유지
  - [Coder] red 확인: 임시 `@TestPropertySource(properties="spring.jpa.open-in-view=true")` 시 두 시나리오 모두 FAIL, 응답 `Status expected:<400> but was:<200>` (취소가 성공 처리됨). 상태코드 단언에서 먼저 실패해 DB status·재고 값은 미측정. 확인 후 어노테이션 원복(파일에 TestPropertySource 없음)
  - [Coder] 원래 설정(open-in-view=false): 두 시나리오 green, spotlessCheck 통과(spotlessApply로 포맷), 전체 `./gradlew test` 220 tests / 0 fail
  - 새 엔드포인트·문자열 입력 없음 → ""·"  " 케이스 해당 없음. 응답 DTO 변경 없음 → pagopa-web 수정 없음

## 백로그 (지난 스프린트에서 분리만 하고 아직 등록하지 않은 태스크)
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
| TASK-016 | 리뷰 목록 쿼리 collection fetch join 제거 — batch fetch로 이미지 로딩 + productId 쿼리 Repository 테스트 추가 | 2026-12-01 | APPROVE | [sprint-03](docs/tasks/sprint-03-review-list-pagination.md) |
| TASK-017 | 상품 검색 쿼리 collection fetch join 제거 — batch fetch로 이미지 로딩 + searchProducts 페이징·이미지 Repository 테스트 추가 | 2026-12-02 | APPROVE | [sprint-04](docs/tasks/sprint-04-product-search-pagination.md) |
| TASK-018 | 주문 취소 stale read 회귀 테스트 — 소유권 검사 후 다른 트랜잭션이 바꾼 주문 상태로 취소 가능 여부 판단 | 2026-12-02 | APPROVE | [sprint-05](docs/tasks/sprint-05-order-cancel-regression.md) |

## 블로킹 이슈

(없음 — #1은 2026-11-30 해결, 내용은 [sprint-01](docs/tasks/sprint-01-delete-hide.md) 참고. #2는 2026-11-30 해결, 내용은 [sprint-02](docs/tasks/sprint-02-review-query.md) 참고)
