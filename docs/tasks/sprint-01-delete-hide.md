# Sprint 01: 삭제 처리 및 위치 수정 (assistant / merchant / media)
> 기간: 2026-11-28 ~ 2026-11-30 · 태스크: TASK-001 ~ TASK-009 · 2026-11-30 task-list.md에서 아카이브 (내용 원문 그대로)

- 목표:
  - `DELETE /api/v1/assistant/conversations/{conversationId}/messages/{messageId}` — 본인 대화방의 본인(USER) 메시지 하드 삭제
  - `PATCH /api/v1/sellers/products/{productId}` — 상품을 등록한 판매자만 상품 상태를 HIDDEN으로 변경
  - `ImageCategory`를 `media.domain` → `media.api`로 이동
- 기한: 미정
- 확정된 결정 (2026-11-28 사용자 답변):
  - 메시지 삭제 방식: **하드 삭제**. "이미 삭제된 메시지 → 409" 요구사항은 **철회**하고, 재삭제 요청은 `ASSISTANT_MESSAGE_NOT_FOUND`(404)로 응답 (옵션 b)
  - "본인 메시지" 범위: **본인 대화방 + USER 역할 메시지만** (ASSISTANT 메시지는 삭제 불가)
  - **닫힌(CLOSED) 대화방의 메시지는 삭제 불가**
  - **다른 대화방 소속 메시지 삭제 요청은 403** (USER가 아닌 메시지와 같은 "본인 메시지 아님" 에러코드)
  - **이미 HIDDEN인 상품을 다시 숨기면 409**
  - 상품 PATCH 요청 바디: **없음** (호출하면 HIDDEN으로 변경)
  - ImageCategory 이동 위치: **`com.commerce.pagopa.media.api`**
- 엔드포인트 구현 순서 (Outside-in, 테스트 먼저):
  1. `*ControllerTest`(MockMvc, Service는 `@MockitoBean`) 작성 → 엔드포인트가 없으니 실패(red) 확인
  2. Controller 메서드 추가 + Service 메서드 시그니처만 추가 (본문은 `throw new UnsupportedOperationException()`) → Controller 테스트 통과(green)
  3. `*ServiceTest` 작성 → 시그니처만 있어서 실패(red) 확인
  4. Service/Repository/도메인 구현 → 통과(green)
- 현재 코드에서 확인한 사실:
  - `/api/v1/assistant/**`는 `authenticated()`, `/api/v1/sellers/**`는 `hasRole("SELLER")` (`identity/infrastructure/security/config/SecurityConfig.java`). 401은 기존 `ApiAuthenticationEntryPoint` + `ErrorCode.UNAUTHORIZED / INVALID_TOKEN / EXPIRED_TOKEN`이 처리
  - `@ControllerSliceTest`는 `addFilters = false`라서 슬라이스 테스트로는 401을 검증할 수 없음 → 별도 태스크(TASK-006)로 분리
  - merchant 모듈은 `catalog :: api`만 참조할 수 있음 (`merchant/package-info.java`) → 상품 상태 변경은 catalog의 `ProductApi`를 거쳐야 함
  - 기존 판매자 상품 API의 응답 DTO는 `catalog.api.ProductSummary`(record), 소유자 검증은 `@PreAuthorize("@sellerProductOwnerValidator.isOwner(#productId, principal.userId)")`
  - 닫힌 대화방에 대한 기존 에러코드: `ASSISTANT_CONVERSATION_CLOSED`(409, `ASSISTANT_004`) — `AssistantHistoryService.saveUserMessage`에서 이미 사용 중
  - `ImageCategory`를 쓰는 곳: `media/api/ImageUploadRequest`, `media/infrastructure/azure/AzureImageService`, `media/infrastructure/supabase/SupabaseImageService`, `media/presentation/ImageApiController` (테스트 코드에는 없음)

## 태스크 목록

### TASK-001: ImageCategory 패키지를 media.domain → media.api로 이동
- 상태: ✅
- 복잡도: LOW
- 의존: 없음
- verify: `./gradlew test --tests "com.commerce.pagopa.media.infrastructure.supabase.SupabaseImageServiceTest"` + `./gradlew test --tests "com.commerce.pagopa.ApplicationModulithTest"`
- 구현 범위:
  - src/main/java/com/commerce/pagopa/media/domain/ImageCategory.java → src/main/java/com/commerce/pagopa/media/api/ImageCategory.java (package 선언 변경, 내용 그대로)
  - src/main/java/com/commerce/pagopa/media/api/ImageUploadRequest.java (import 제거 — 같은 패키지가 됨)
  - src/main/java/com/commerce/pagopa/media/infrastructure/azure/AzureImageService.java (import 경로)
  - src/main/java/com/commerce/pagopa/media/infrastructure/supabase/SupabaseImageService.java (import 경로)
  - src/main/java/com/commerce/pagopa/media/presentation/ImageApiController.java (import 경로)
- 완료 기준:
  - [x] `media.domain`에서 `ImageCategory`를 참조하는 곳이 하나도 없음 (grep)
  - [x] `./gradlew compileTestJava` 통과
  - [x] SupabaseImageServiceTest, ApplicationModulithTest 통과
  - [x] Critic APPROVE
- 메모:
  - enum 상수 이름(PROFILE/PRODUCT/REVIEW)과 `directory` 값은 그대로 둔다 → `ImageApiController`의 `{category}` path 바인딩과 pagopa-web 호출부에는 영향 없음
  - `media/domain/` 패키지에 다른 클래스가 없어 빈 디렉터리가 남으면 삭제 여부를 보고만 한다 (CLAUDE.md §4)
  - `AzureImageServiceIntegrationTest`는 외부 스토리지 연동이라 verify 대상에서 뺐다. 3단계 전체 테스트에서 실패하면 원인만 보고

### TASK-002: 메시지 삭제 — Controller DELETE 엔드포인트 + ControllerTest (테스트 먼저)
- 상태: ✅
- 복잡도: LOW
- 의존: 없음
- verify: `./gradlew test --tests "com.commerce.pagopa.assistant.chat.presentation.AssistantControllerTest"`
- 구현 범위:
  - src/test/java/com/commerce/pagopa/assistant/chat/presentation/AssistantControllerTest.java (**먼저** 케이스 추가 → red 확인)
  - src/main/java/com/commerce/pagopa/assistant/chat/presentation/AssistantController.java (`@DeleteMapping("/{conversationId}/messages/{messageId}")` 추가)
  - src/main/java/com/commerce/pagopa/assistant/chat/application/AssistantHistoryService.java (`delete(userId, conversationId, messageId)` **시그니처만**, 본문은 `UnsupportedOperationException` — TASK-003에서 구현)
- 완료 기준:
  - [x] 엔드포인트를 추가하기 전에 테스트가 실패(red)하는 것을 확인하고 기록
  - [x] 성공 시 200 + `ApiResponse.ok()` → `{"success": true}` (data 생략, `@JsonInclude(NON_NULL)`)
  - [x] 실패 시 `@RestControllerAdvice`가 `ApiResponse.error(...)` → `{"success": false, "error": {...}}` — 응답은 성공/실패 두 형태뿐
  - [x] 입력 검증: `conversationId`, `messageId`에 `@Positive` → 0, -1은 400 / "abc"처럼 타입이 안 맞으면 400 (기존 `close_nonPositiveId_badRequest`, `close_invalidTypeId_badRequest` 패턴 재사용)
  - [x] Service mock이 던지는 예외별 응답 검증: 404(대화방/메시지 없음), 403(본인 메시지 아님), 409(닫힌 대화방)
  - [x] Critic APPROVE
- 메모:
  - DELETE는 요청 바디가 없어서 "요청 DTO 검증"은 path variable 검증으로 대신한다 → 블로킹 이슈 #1 참고
  - 401은 이 슬라이스 테스트로 검증할 수 없음(`addFilters = false`) → TASK-006
  - 403에 쓸 에러코드(예: `ASSISTANT_MESSAGE_NOT_OWNER`)는 이 태스크에서 `ErrorCode`에 추가한다. 기존 `NOT_PRODUCT_OWNER`(403)와 같은 형태
  - [Coder 기록 2026-11-28] red 확인: `@DeleteMapping` 추가 전 신규 14케이스 전부 FAILED (매핑 없음 → 기대 200/400, 실제 404), 기존 8케이스는 통과. 매핑 추가 후 22/22 통과
  - [Coder 기록] 추가한 에러코드: `ASSISTANT_MESSAGE_NOT_OWNER`(403, `ASSISTANT_006`)

### TASK-003: 메시지 삭제 — Service·Repository 구현 + ServiceTest (테스트 먼저)
- 상태: ✅
- 복잡도: MEDIUM
- 의존: TASK-002
- verify: `./gradlew test --tests "com.commerce.pagopa.assistant.chat.application.AssistantHistoryServiceTest"`
- 구현 범위:
  - src/test/java/com/commerce/pagopa/assistant/chat/application/AssistantHistoryServiceTest.java (신규, **먼저** 작성 → red 확인)
  - src/main/java/com/commerce/pagopa/assistant/chat/domain/AssistantMessageRepository.java (삭제 메서드 선언 — JPA 구현은 `AssistantMessageJpaRepository`가 `JpaRepository`에서 상속)
  - src/main/java/com/commerce/pagopa/assistant/chat/application/AssistantHistoryService.java (`delete` 본문 구현)
- 완료 기준:
  - [x] 본인 대화방(`findByIdAndUserId`)이 아니면 `ASSISTANT_CONVERSATION_NOT_FOUND`(404)
  - [x] 대화방이 CLOSED면 `ASSISTANT_CONVERSATION_CLOSED`(409)
  - [x] 메시지가 없으면(이미 삭제된 경우 포함) `ASSISTANT_MESSAGE_NOT_FOUND`(404)
  - [x] 메시지가 다른 대화방 소속이면 403 (TASK-002에서 추가한 "본인 메시지 아님" 에러코드)
  - [x] 메시지 role이 ASSISTANT면 403 (같은 에러코드)
  - [x] 정상 케이스에서 repository 삭제 호출 검증
  - [x] Critic APPROVE
- 메모:
  - 검사 순서: 대화방 소유 → CLOSED 여부 → 메시지 존재 → 대화방 소속 → role
  - [Coder 기록 2026-11-28] red 확인: (1) Repository `delete` 선언 전 컴파일 실패 (2) 선언 후 `UnsupportedOperationException`으로 6/6 FAILED. 구현 후 6/6 통과
  - [Coder 기록] Mockito mock은 인터페이스 default 메서드(`findByIdOrThrow`)를 실행하지 않아 테스트에서 `willCallRealMethod()`로 설정함
  - [Coder 기록] 동시성: 대화방 조회를 `findByIdAndUserIdForUpdate`(비관적 쓰기 락)로 해서 종료(close)와 직렬화함 — `saveUserMessage`와 같은 방식. `AssistantConversationConcurrencyTest.delete_waitsForClose_thenFailsWithClosed` 추가: 락 없는 조회로 돌렸을 때 FAILED(red) 확인 후 락 조회로 통과. 전체 122 tests / 0 fail

### TASK-004: 상품 숨김 — Controller PATCH 엔드포인트 + ControllerTest (테스트 먼저)
- 상태: ✅
- 복잡도: MEDIUM
- 의존: 없음
- verify: `./gradlew test --tests "com.commerce.pagopa.merchant.presentation.SellerProductControllerTest"`
- 구현 범위:
  - src/test/java/com/commerce/pagopa/merchant/presentation/SellerProductControllerTest.java (신규, **먼저** 작성 → red 확인)
  - src/main/java/com/commerce/pagopa/merchant/presentation/SellerProductController.java (`@PatchMapping("/{productId}")` + 기존 `@PreAuthorize("@sellerProductOwnerValidator.isOwner(#productId, principal.userId)")` 재사용, 요청 바디 없음)
  - src/main/java/com/commerce/pagopa/merchant/application/SellerProductService.java (`hide(productId)` **시그니처만** — TASK-005에서 구현)
- 완료 기준:
  - [x] 엔드포인트를 추가하기 전에 테스트가 실패(red)하는 것을 확인하고 기록
  - [x] 성공 시 200 + `ApiResponse<ProductSummary>` (status = "HIDDEN")
  - [x] 상품을 등록한 판매자가 아니면 403
  - [x] 입력 검증: `productId` `@Positive` → 0, -1은 400 / 타입 불일치는 400
  - [x] 상품 없음 404
  - [x] 이미 HIDDEN인 상품 → 409 (Service mock이 던지는 예외로 검증)
  - [x] 단위 테스트 통과 (`SellerProductControllerTest` 9/9)
  - [x] Critic APPROVE
- 메모:
  - 응답 DTO는 기존 판매자 상품 API와 같은 `ProductSummary`를 쓴다 (새 DTO를 만들지 않음)
  - 기존 `PATCH /{productId}/stock`와 경로가 겹치지 않음
  - `@ControllerSliceTest`(`addFilters = false`)에서 `@PreAuthorize`가 동작하는지는 아직 확인 안 됨 (`SellerProductController` 테스트가 하나도 없음). 동작하지 않으면 403 케이스를 TASK-006 통합 테스트로 옮기고 보고
  - 요청 바디를 받지 않기로 해서 "요청 DTO 검증"은 path variable 검증으로 대신한다 → 블로킹 이슈 #1 참고
  - 상품 이미지 삭제나 장바구니·추천 노출 제외 같은 후속 처리는 요구사항에 없어서 범위에서 뺐다
  - [Coder 기록 2026-11-29] red 확인: (1) `hide` 시그니처 추가 전 컴파일 실패 (2) 시그니처 추가 후 `@PatchMapping` 추가 전 8/8 FAILED (405 — 같은 경로에 GET만 있음). 매핑 추가 후 통과
  - [Coder 기록] `@ControllerSliceTest`에는 `SecurityConfig`(`@EnableMethodSecurity`)가 로드되지 않아 `@PreAuthorize`가 동작하지 않음(403/404 케이스가 200) → 테스트 클래스 안에 `@TestConfiguration @EnableMethodSecurity`를 `@Import`해서 켬. `sellerProductOwnerValidator`는 `@MockitoBean(name=...)`으로 등록. 403 케이스는 TASK-006으로 옮기지 않음
  - [Coder 기록] 메서드 보안을 켜니 판매자 아님이 **401**(`ACCESS_DENIED`가 `HttpStatus.UNAUTHORIZED`)로 나옴 → 사용자 승인(2026-11-29)을 받아 `ErrorCode.ACCESS_DENIED`를 **403**으로 변경. 코드(`COMMON_005`)·메시지는 그대로. 영향: `@PreAuthorize`를 쓰는 기존 엔드포인트 전체의 거부 응답이 401 → 403 (pagopa-web은 401에서만 토큰 refresh를 시도하므로 거부 시 불필요한 refresh가 사라짐)
  - [Coder 기록] 사용자 승인(2026-11-29)으로 TASK-005 범위였던 `PRODUCT_ALREADY_HIDDEN`(409, `PRODUCT_007`)을 이 태스크에서 `ErrorCode`에 추가함 (TASK-002 전례). TASK-005에서는 추가할 필요 없음
  - [Coder 기록] 404는 실제 흐름상 `@PreAuthorize`의 `isOwner` → `productApi.get()`에서 `PRODUCT_NOT_FOUND`가 나므로, validator mock이 예외를 던지게 해서 검증함 (`BusinessException`이 그대로 전파되어 404 확인)

### TASK-005: 상품 숨김 — catalog ProductApi.hide 구현 + SellerProductService 연결 (테스트 먼저)
- 상태: ✅
- 복잡도: MEDIUM
- 의존: TASK-004
- verify: `./gradlew test --tests "com.commerce.pagopa.catalog.application.ProductApiServiceTest"`
- 구현 범위:
  - src/test/java/com/commerce/pagopa/catalog/application/ProductApiServiceTest.java (신규, **먼저** 작성 → red 확인)
  - src/main/java/com/commerce/pagopa/catalog/domain/Product.java (`hide()` 같은 상태 변경 메서드 → `ProductStatus.HIDDEN`)
  - src/main/java/com/commerce/pagopa/catalog/api/ProductApi.java (예: `ProductSummary hide(Long productId)` 메서드 추가)
  - src/main/java/com/commerce/pagopa/catalog/application/ProductApiService.java (구현, `@Transactional`)
  - src/main/java/com/commerce/pagopa/merchant/application/SellerProductService.java (`hide` 본문: `productApi.hide(productId)` 위임)
  - src/main/java/com/commerce/pagopa/global/response/ErrorCode.java (이미 HIDDEN일 때 쓸 409 에러코드 추가, 예: `PRODUCT_ALREADY_HIDDEN` — 기존 PRODUCT_00x 번호 체계를 따름)
- 완료 기준:
  - [x] 호출 후 상품 status가 HIDDEN이고, 반환된 `ProductSummary.status`에 반영됨
  - [x] 상품이 없으면 `PRODUCT_NOT_FOUND`(404)
  - [x] 이미 HIDDEN인 상품이면 409 (`Product.hide()`에서 판정 — 기존 `AssistantMessage.fail()`처럼 도메인 메서드가 예외를 던지는 패턴)
  - [x] ApplicationModulithTest 통과 (`catalog :: api` 경계 유지)
  - [x] 단위 테스트 통과 (`ProductApiServiceTest` 3/3)
  - [x] Critic APPROVE
- 메모:
  - merchant가 catalog 내부를 직접 참조하면 STOP 트리거라서, 상태 변경은 반드시 catalog의 공개 API를 거친다
  - `ProductApi` 인터페이스에 메서드를 추가하는 것은 HTTP 응답 시그니처 변경이 아니지만, `ProductApi`를 구현하거나 mock하는 다른 테스트가 컴파일되는지 3단계에서 확인
  - [Coder 기록 2026-11-29] red 확인: (1) `hide` 선언 전 컴파일 실패 (2) 시그니처만 추가(`UnsupportedOperationException`) 후 3/3 FAILED. 구현 후 3/3 통과. 전체 134 tests / 0 fail / 1 skipped
  - [Coder 기록] `ErrorCode.PRODUCT_ALREADY_HIDDEN`은 TASK-004에서 이미 추가돼 있어 `ErrorCode.java`는 수정하지 않음
  - [Coder 기록] 상품 조회는 `findByIdForUpdateOrThrow`(비관적 락) 사용 — 재고 차감·복구(`ProductStockApiService`)와 같은 락으로 직렬화해 status lost update를 막음
  - [Coder 기록] 범위 밖 관찰(수정 X): HIDDEN 상품도 `decreaseStock`에서 재고가 0이 되면 SOLD_OUT으로 바뀔 수 있음. `SellerProductService.hide`의 한 줄 위임은 별도 단위 테스트 없음

### TASK-006: 두 엔드포인트 401 통합 테스트 (토큰 없음 / 토큰 무효)
- 상태: ✅
- 복잡도: MEDIUM
- 의존: TASK-003, TASK-005
- verify: `./gradlew test --tests "com.commerce.pagopa.assistant.chat.presentation.AssistantMessageDeleteAuthIntegrationTest"` + `./gradlew test --tests "com.commerce.pagopa.merchant.presentation.SellerProductHideAuthIntegrationTest"`
- 구현 범위:
  - src/test/java/com/commerce/pagopa/assistant/chat/presentation/AssistantMessageDeleteAuthIntegrationTest.java (신규, 보안 필터 활성화)
  - src/test/java/com/commerce/pagopa/merchant/presentation/SellerProductHideAuthIntegrationTest.java (신규, 보안 필터 활성화)
  - 기반: src/test/java/com/commerce/pagopa/support/testcontainers/MySqlIntegrationTest.java 재사용 여부는 Coder가 확인
- 완료 기준:
  - [x] Authorization 헤더 없음 → 401 + `success:false`, `AUTH_001`
  - [x] 잘못된 토큰 → 401 + `AUTH_003` (만료 토큰 → `AUTH_004`는 만들 수 있으면 추가)
  - [x] (TASK-004에서 옮겨왔다면) 판매자가 아닌 사용자 → 403 — 해당 없음 (TASK-004에서 옮겨오지 않음, Critic 확인)
  - [x] 단위 테스트 통과 (`AssistantMessageDeleteAuthIntegrationTest` 4/4, `SellerProductHideAuthIntegrationTest` 4/4)
  - [x] Critic APPROVE
- 메모:
  - 요구사항의 "로그인 실패"는 이 엔드포인트들 기준으로 인증 실패(미인증)로 해석했다. OAuth2 로그인 플로우 자체의 실패를 뜻한다면 범위를 다시 정해야 함
  - 401 처리는 기존 보안 설정이 이미 하고 있으므로 프로덕션 코드 변경은 예상하지 않는다. 테스트가 실패하면 원인을 보고만 한다
  - Testcontainers 기반이면 Docker가 필요함
  - 테스트 클래스 이름은 가안. 기존 통합 테스트 명명 패턴이 있으면 Coder가 거기에 맞춘다
  - [Coder 기록 2026-11-29] `@SpringBootTest` + `@AutoConfigureMockMvc`(필터 활성) + `@MySqlIntegrationTest` 재사용. 서비스는 `@MockitoBean`으로 두고 `verifyNoInteractions`로 요청이 서비스까지 가지 않았음을 확인
  - [Coder 기록] 케이스(클래스별 4개): 헤더 없음 → `AUTH_001` / 형식 오류 토큰 → `AUTH_003` / 다른 키로 서명한 토큰 → `AUTH_003` / 만료 토큰(`JwtTokenProvider`에 음수 만료 시간) → `AUTH_004`
  - [Coder 기록] 403(판매자 아님)은 TASK-004에서 슬라이스 테스트로 검증해 옮겨오지 않았으므로 이 태스크에서는 해당 없음
  - [Coder 기록] red 단계 없음: 401 처리는 기존 보안 설정이 하고 있어 프로덕션 코드 변경 없이 처음부터 통과. 전체 160 tests / 0 fail / 1 skipped (Docker 켠 상태)

### TASK-007: 재고 차감·복구 시 상품 상태 자동 변경 제한 (숨김 상품 재노출 버그)
- 상태: ✅
- 복잡도: LOW
- 의존: 없음
- verify: `./gradlew test --tests "com.commerce.pagopa.catalog.domain.ProductTest"`
- 확정된 결정 (2026-11-29 사용자 답변):
  - 상품 상태 변경은 **명시적 API로만** 한다. 예외는 재고 0 → `SOLD_OUT` 하나뿐
  - 재고 복구 시 `SOLD_OUT → ACTIVE` 자동 전환도 **제거** (옵션 A). 품절 해제는 TASK-008 API로 한다
- 구현 범위:
  - src/test/java/com/commerce/pagopa/catalog/domain/ProductTest.java (신규, **먼저** 작성 → red 확인)
  - src/main/java/com/commerce/pagopa/catalog/domain/Product.java (`increaseStock`, `decreaseStock`)
- 완료 기준:
  - [x] `decreaseStock`: 재고가 0이 될 때 `ACTIVE`일 때만 `SOLD_OUT`. `HIDDEN`·`INACTIVE`는 유지
  - [x] `increaseStock`: 재고 수량만 변경하고 상태는 바꾸지 않음
  - [x] 단위 테스트 통과 (`ProductTest` 11/11)
  - [x] 전체 테스트 통과 (Docker 켠 상태)
  - [x] Critic APPROVE
- 메모:
  - 버그 경로: `HIDDEN` → 주문으로 재고 0 → `SOLD_OUT`(숨김 정보 사라짐) → 주문 취소로 재고 복구 → `ACTIVE`(재노출)
  - `increaseStock`은 `ProductStockApiService.restoreStocks`를 거쳐 **주문 취소**와 **판매자 재고 추가**(`PATCH /api/v1/sellers/products/{productId}/stock`, `POST /seller/products/{productId}/stock`)가 함께 사용함 → 판매자가 재고를 추가해도 품절이 풀리지 않음
  - [Coder 기록 2026-11-29] red 확인: 구현 전 11개 중 6개 FAILED (버그 경로만). 구현 후 11/11 통과
  - [Coder 기록] 전체 테스트: 151개 중 49개 FAILED — Docker가 꺼져 있어 Testcontainers 기반 통합 테스트(컨텍스트 로드)가 실패함 (`Could not find a valid Docker environment`). Docker를 켜고 다시 돌려야 함. `ApplicationModulithTest` 통과. 상품 상태를 검증하는 기존 테스트는 없음 (`StockConcurrencyTest`는 재고 수량만 검증)
  - [최종 테스트 2026-11-29] Docker를 켜고 `./gradlew test --rerun-tasks` 재실행 → 29 classes, 160 tests / 0 fail / 1 skipped. `ProductTest` 11/11, `ApplicationModulithTest` 통과
  - [Critic 2026-11-29] APPROVE — `decreaseStock`은 `ACTIVE`일 때만 `SOLD_OUT`, `increaseStock`은 수량만 변경. `ProductTest`가 4개 상태 전부와 버그 경로(감소→복구)를 덮음. `increaseStock` 호출부는 `ProductStockApiService` 한 곳이고, 재고 복구 후 `ACTIVE` 복귀를 기대하는 코드·테스트는 없음(grep). TASK-005 메모의 "HIDDEN 상품이 SOLD_OUT으로 바뀔 수 있음" 관찰도 이 태스크로 해소됨

### TASK-008: 품절 해제 API (SOLD_OUT → ACTIVE)
- 상태: ✅
- 복잡도: MEDIUM
- 의존: TASK-007
- verify: `./gradlew test --tests "com.commerce.pagopa.merchant.presentation.SellerProductControllerTest" --tests "com.commerce.pagopa.catalog.application.ProductApiServiceTest" --tests "com.commerce.pagopa.catalog.domain.ProductTest"`
- 배경: TASK-007에서 재고 복구 시 자동으로 `ACTIVE`로 바꾸는 로직을 없앴기 때문에, 품절된 상품은 재고가 복구되어도 이 API를 부르기 전까지 `SOLD_OUT`으로 남는다
- 구현 범위 (가안 — TASK-004/005 패턴):
  - merchant: `SellerProductController`에 엔드포인트 추가 + `SellerProductControllerTest` (**테스트 먼저**)
  - catalog: `ProductApi`에 메서드 추가 → `ProductApiService` 구현 (`findByIdForUpdateOrThrow` 락 사용) → `Product` 도메인 메서드
  - `ErrorCode`: 품절 상태가 아닐 때 / 재고가 0일 때 쓸 에러코드
- 완료 기준 (가안):
  - [x] `SOLD_OUT`이고 재고가 1 이상이면 `ACTIVE`로 변경, `ProductSummary` 반환
  - [x] `SOLD_OUT`이 아니면 409
  - [x] 재고가 0이면 해제 불가 (409 또는 400)
  - [x] 상품을 등록한 판매자만 호출 가능 (403), 상품 없음 404, `productId` `@Positive`
  - [x] 단위 테스트 통과 (`SellerProductControllerTest` 19/19, `ProductApiServiceTest` 6/6, `ProductTest` 19/19)
  - [x] Critic APPROVE
- 결정 필요 (구현 전 사용자 확인):
  - 엔드포인트 경로·메서드: 기존 `PATCH /api/v1/sellers/products/{productId}`는 바디 없이 HIDDEN으로 바꾸는 데 쓰고 있음 → 별도 경로(예: `PATCH /{productId}/resume`)로 할지, 상태 바디를 받는 방식으로 바꿀지 (블로킹 이슈 #1과 연결)
  - 호출 주체: 판매자만인지, 관리자도 포함인지
  - 해제 가능한 상태: `SOLD_OUT`만인지, `HIDDEN`·`INACTIVE` 해제(숨김 해제)까지 포함할지
- 메모:
  - pagopa-web `src/pages/admin/AdminProductsPage.js:76`이 `/admin/products/{productId}/status`에 `{status}` 바디를 보내고 있지만 **백엔드에 이 엔드포인트가 없음** (2026-11-29 grep 기준). 관리자 상태 변경 API로 이 태스크와 합칠지 정해야 함
  - [Coder 기록 2026-11-29] 결정 사항 — 사용자가 "실무에서 주로 쓰는 방식으로" 진행하라고 위임함. 업계에서 주로 쓰는 방식인지는 출처로 확인하지 못해서 프로젝트 일관성을 기준으로 정함:
    - 엔드포인트: `PATCH /api/v1/sellers/products/{productId}/resume` (바디 없음, `@Positive`). 기존 hide API 시그니처는 그대로 둠. 참고로 Google AIP-216과 Stripe(`POST /v1/subscriptions/{id}/resume`)는 상태 전이에 POST를 씀. 이 프로젝트는 상태 변경에 PATCH를 쓰기로 했으므로(hide, 사용자 피드백) PATCH로 함
    - 호출 주체: 판매자만 (`@PreAuthorize` 소유자 검증). 관리자 `/admin/products/{productId}/status`는 범위에서 뺌 (별도 태스크 필요)
    - 해제 가능한 상태: `SOLD_OUT`만. 상태를 먼저 검사 → 아니면 409 `PRODUCT_NOT_SOLD_OUT`(신규, `PRODUCT_008`). 재고가 0이면 409 `PRODUCT_OUT_OF_STOCK`(기존 `PRODUCT_002` 재사용)
  - [Coder 기록] red 확인: (1) Controller 테스트 추가 직후 컴파일 실패 (2) 시그니처 추가 후, 매핑 추가 전 신규 10개 전부 FAILED, 기존 9개 통과 → 매핑 추가 후 19/19 (3) `ProductApiServiceTest`·`ProductTest` 신규 11개 전부 FAILED(`UnsupportedOperationException`), 기존 14개 통과 → 구현 후 통과
  - [Coder 기록] 전체 테스트: 29 classes, 181 tests / 0 fail / 1 skipped. `ApplicationModulithTest` 통과, `spotlessCheck` 통과
  - [Coder 기록] pagopa-web은 판매자 상품 hide API도 호출하지 않음 (`src/api/sellerApi.js` grep) → 수정할 곳 없음
  - [Critic 2026-11-29] APPROVE — `Product.resumeSale`은 상태(SOLD_OUT) → 재고(>0) 순서로 검사하고, 위반하면 각각 409 `PRODUCT_NOT_SOLD_OUT`(신규 `PRODUCT_008`, grep 결과 중복 없음) / 409 `PRODUCT_OUT_OF_STOCK`을 던짐. Controller는 `SellerProductService`만 호출하고, merchant는 `catalog.api.ProductApi`만 참조하며, 응답은 `ProductSummary` record. 재실행 결과 `SellerProductControllerTest` 19/19, `ProductApiServiceTest` 6/6, `ProductTest` 19/19, `ApplicationModulithTest` 통과
  - [Critic 참고, 비차단] `ErrorCode`의 PRODUCT 구간에서 기존 5개 항목 줄바꿈이 함께 정리됨(값 변경 없음). `resume`도 `hide`와 같은 OSIV lost update 경로(소유권 검사가 잠금 전에 로드 → `findByIdForUpdate`가 캐시된 인스턴스 반환)를 거치므로 재고 검사가 잠금 전 값으로 이뤄질 수 있음 → TASK-009 회귀 테스트 범위에 `resume`도 포함하길 권장

### TASK-009: OSIV 비활성화 — 숨김 처리가 잠금 전 재고 값을 덮어쓰는 버그 (lost update)
- 상태: ✅
- 복잡도: MEDIUM (설정은 한 줄, 영향 범위는 앱 전체)
- 의존: 없음 (**새 브랜치**에서 작업, 예: `fix/disable-open-in-view`)
- verify: `./gradlew test` 전체 (Docker 켠 상태) + 신규 회귀 테스트
- 확정된 결정 (2026-11-29 사용자 답변):
  - 해결 방법: **`spring.jpa.open-in-view=false`** (옵션 B). `@DynamicUpdate`는 쓰지 않음
  - 검토했지만 채택하지 않은 안: 잠금 후 `refresh`, 소유권 검사를 스칼라 조회로 분리, 잠금 안에서 소유권 검사(`CartItemService` 패턴), `@Version`, `status`만 바꾸는 JPQL UPDATE
- 버그 경로:
  1. `open-in-view` 설정이 없음 → 기본값 `true` → 요청 전체가 영속성 컨텍스트 하나를 공유
  2. `@PreAuthorize("@sellerProductOwnerValidator.isOwner(...)")` → `productApi.get()`이 `Product`를 잠금 없이 로드 (재고 = 잠금 전 값)
  3. `ProductApiService.hide` → `findByIdForUpdateOrThrow`가 `SELECT ... FOR UPDATE`로 행은 잠그지만, Hibernate는 이미 관리 중인 인스턴스를 반환하고 상태를 갱신하지 않음
  4. 2~3 사이에 주문으로 재고가 차감·커밋되면, 숨김 처리 시 전체 컬럼 UPDATE에 잠금 전 `stock_quantity`가 기록됨
- 구현 범위:
  - src/test/java/... 회귀 테스트 (신규, **먼저** 작성 → red 확인). 가안: 같은 요청 안에서 소유권 검사로 상품을 먼저 로드 → 다른 트랜잭션에서 재고 차감·커밋 → 숨김 호출 → DB의 `stock_quantity`가 차감된 값인지 검증. 위치·방식(MockMvc 통합 테스트 vs 서비스 수준)은 Coder가 기존 통합 테스트 패턴을 보고 정함
  - src/main/resources/application.yml (`spring.jpa.open-in-view: false`)
  - config/application-dev.yml, config/application-local.yml, src/test/resources/application-test.yml — 프로필별로 값을 덮어쓰는지 확인하고 일관성을 맞춤 (application-local.yml은 커밋 금지 대상인지 먼저 확인, CLAUDE.md §7)
- 영향 점검 (OSIV를 끄면 트랜잭션 밖 지연 로딩에서 `LazyInitializationException` 발생):
  - [x] 지연 연관관계가 있는 엔티티: `AssistantMessage`, `Cart`, `CartItem`, `Category`, `Product`, `ProductImage`, `RefreshToken`, `User`, `UserRole`, `Delivery`, `Order`, `OrderItem`, `Review`, `ReviewImage`
  - [x] 보안 계층에서 `User` 엔티티를 다루는 곳: `CustomOAuth2UserService`, `CustomOAuth2User`, `AuthenticatedUser`, `CustomUserDetails`, OAuth2 성공 핸들러 → 트랜잭션 밖에서 `roles` 같은 지연 연관을 읽는지 확인
  - [x] `OwnerValidator` 구현체 3개: `SellerProductOwnerValidator`(ProductSummary DTO), `OrderOwnerValidator`(`Order` 엔티티), `ReviewOwnerValidator`(`Review` 엔티티) → `extractOwnerId`가 트랜잭션 안에서 끝나는지 확인
  - [x] 서버 렌더링 화면(templates/admin, templates/seller): Model에 엔티티가 아니라 DTO가 들어가는지 확인
  - [x] SSE/스트리밍 경로: `AssistantController`, `AssistantChatService`, `SpringAiAnswerGenerator` → 응답 스트림 중 엔티티 지연 로딩이 있는지 확인
  - [x] 이벤트 리스너(`SearchHistoryEventListener`, `ImageEventListener`, `PaymentApprovalEventListener`, `PaymentCancellationEventListener`, `RecommendationEventListener`) → 트랜잭션 경계 확인
- 완료 기준:
  - [x] 회귀 테스트가 수정 전 red, 수정 후 green
  - [x] 기동 로그에 `spring.jpa.open-in-view is enabled by default` 경고가 없음
  - [x] `./gradlew test` 전체 통과 (Docker 켠 상태, `ApplicationModulithTest` 포함)
  - [x] 위 영향 점검 목록에서 깨지는 곳이 있으면 서비스 계층에서 fetch join이나 DTO 변환으로 고침 (범위가 커지면 보고 후 별도 태스크로 분리)
  - [x] Critic APPROVE
- 메모:
  - 근거: 이미 로드된 엔티티는 잠금 쿼리를 해도 갱신되지 않음 — [Hibernate Discourse](https://discourse.hibernate.org/t/hibernate-l1-cache-pessimistic-write-lock-question/5355), [Vlad Mihalcea](https://vladmihalcea.com/hibernate-application-level-repeatable-reads/). OSIV 기본값 경고 — [Baeldung](https://www.baeldung.com/spring-open-session-in-view)
  - `OrderOwnerValidator`도 `Order` 엔티티를 미리 로드하므로, 주문 취소 경로에 같은 문제가 있을 수 있음 (미확인). OSIV를 끄면 함께 해결되는지 점검 목록에서 확인
  - (2026-11-30 Coder) 사용자 결정: 회귀 테스트 범위에 재고 추가(`PATCH /{productId}/stock`)를 포함하고, 주문 취소(`OrderService.cancelPendingOrder`가 잠금 전 status로 `validateCancelable` 판단) 회귀 테스트는 별도 태스크로 분리. 설정 변경으로 취소 경로도 함께 고쳐질 것으로 보지만 재현 테스트는 아직 없음
  - API 응답 DTO 변경 없음 예상 → pagopa-web 수정 없음 예상

## 완료된 태스크

| ID | 태스크명 | 완료일 | Critic 판정 |
|----|---------|--------|------------|
| TASK-001 | ImageCategory 패키지를 media.domain → media.api로 이동 | 2026-11-28 | APPROVE |
| TASK-002 | 메시지 삭제 — Controller DELETE 엔드포인트 + ControllerTest | 2026-11-28 | APPROVE |
| TASK-003 | 메시지 삭제 — Service·Repository 구현 + ServiceTest | 2026-11-28 | APPROVE |
| TASK-004 | 상품 숨김 — Controller PATCH 엔드포인트 + ControllerTest | 2026-11-29 | APPROVE |
| TASK-005 | 상품 숨김 — catalog ProductApi.hide 구현 + SellerProductService 연결 | 2026-11-29 | APPROVE |
| TASK-006 | 두 엔드포인트 401 통합 테스트 (토큰 없음 / 토큰 무효) | 2026-11-29 | APPROVE |
| TASK-007 | 재고 차감·복구 시 상품 상태 자동 변경 제한 | 2026-11-29 | APPROVE |
| TASK-008 | 품절 해제 API (SOLD_OUT → ACTIVE) | 2026-11-29 | APPROVE |
| TASK-009 | OSIV 비활성화 — 숨김 처리가 잠금 전 재고 값을 덮어쓰는 버그 (lost update) | 2026-11-30 | APPROVE |

## 블로킹 이슈

| 이슈 | 태스크 | 원인 | 해결 |
|------|--------|------|------|
| #1 "요청 DTO에 검증 추가" 대상이 되는 요청 DTO가 없음 | TASK-002, TASK-004 | DELETE는 바디가 없고, 상품 PATCH는 바디 없음으로 결정됨 | 현재 계획은 path variable `@Positive` 검증으로 대신함. 요청 DTO가 꼭 필요하면 상품 PATCH에 `{status}` 바디 DTO(`@NotNull`, HIDDEN만 허용)를 다시 검토 |

> #1: 2026-11-30 해결 (사용자 확인). 아카이브 이후 추가한 메모
