# task-list.md
> Planner Agent가 관리. 상태: 🔲 대기 / 🔄 진행중 / ✅ 완료 / ❌ 블로킹
> 태스크 ID는 스프린트가 바뀌어도 이어서 매긴다 (스프린트마다 다시 001부터 시작하지 않음). **다음 ID: TASK-020**
> 종료된 스프린트의 상세 내용은 `docs/tasks/`에 있다 (AGENTS.md Planner "스프린트 종료" 참고).

## 현재 스프린트: sprint-06 판매자 승급 요청 인가 수정 (브랜치 `sprint-06-seller-request-auth`)
- 목표: `POST /api/v1/sellers/request`(판매자 승급 요청)를 ROLE_USER가 호출할 수 있게 하고, 나머지 `/api/v1/sellers/**`는 기존대로 ROLE_SELLER만 허용한다.
- 기한: (미정)
- 확정된 결정 (사용자 승인):
  - 작업 트리의 `SellerSecurityConfig` 미커밋 변경(securityMatcher·authorize에 `/api/v1/sellers/**` 추가)은 HEAD(6f32164)로 되돌린다. Order 2 체인이 `/api/v1/sellers/request`까지 먼저 잡아 USER 규칙이 실행되지 않고, `/api/v1/sellers/**` 인증 실패가 401 JSON 대신 302 redirect가 되기 때문이다(`SellerProductHideAuthIntegrationTest` 4개 `expected 401 but was 302`).
  - `SecurityConfig`에서 `.requestMatchers(HttpMethod.POST, "/api/v1/sellers/request").hasRole("USER")`를 `.requestMatchers("/api/v1/sellers/**").hasRole("SELLER")`보다 **먼저** 선언한다. `/api/v1/sellers/**` SELLER 규칙은 지우지 않는다.
  - 403 응답 형태는 검증하지 않고 상태코드만 검증한다. `SecurityConfig`에 accessDeniedHandler가 없고, 응답 형식 개선은 별도로 점검 중이다.
  - 이미 SELLER인 사용자의 재요청 차단은 서비스 가드(`UserValidateApiService.validateRequestable` → `ROLE_ALREADY_EXISTS`)가 맡는다. 이번 스프린트에서 서비스 로직은 바꾸지 않는다.
- 현재 코드에서 확인한 사실:
  - `src/main/java/com/commerce/pagopa/merchant/presentation/SellerUserController.java`: `@RequestMapping("/api/v1/sellers")` + `@PostMapping("/request")`, `SellerUserService.request(userId)` 호출 후 `ApiResponse.ok()` 200 반환. 이 컨트롤러의 테스트 파일(`*ControllerTest`, 통합 테스트)은 `src/test/java/com/commerce/pagopa/merchant/presentation/`에 없다.
  - `src/main/java/com/commerce/pagopa/identity/infrastructure/security/config/SecurityConfig.java` (HEAD): `@Order(3)`, securityMatcher 없음, STATELESS, `authenticationEntryPoint(apiAuthenticationEntryPoint)`만 있고 accessDeniedHandler 없음. `/api/v1/roles/**` ADMIN 다음에 `.requestMatchers("/api/v1/sellers/**").hasRole("SELLER")`. `HttpMethod` import는 현재 없다.
  - 작업 트리(미커밋) `SecurityConfig.java`: `/api/v1/sellers/**` SELLER 규칙이 `.requestMatchers("/api/v1/sellers/request").hasRole("USER")`로 **대체**되어 있다(메서드 지정 없음, SELLER 규칙 삭제됨). 확정안과 다르므로 확정안대로 고쳐야 한다.
  - 작업 트리(미커밋) `SellerSecurityConfig.java`: securityMatcher에 `"/api/v1/sellers/**"`, authorize에 `.requestMatchers("/api/v1/sellers/**").hasRole("SELLER")` 추가됨. HEAD의 `@Order(2)` 체인은 `/seller`, `/seller/**`, `/seller-assets/**`, seller oauth2 경로만 매칭하고 엔트리포인트는 `LoginUrlAuthenticationEntryPoint("/seller/login")`.
  - `src/main/java/com/commerce/pagopa/identity/infrastructure/jwt/JwtAuthenticationFilter.java`: 토큰이 유효하면 `jwtAuthenticationService.loadActiveUser(userId)`로 DB에서 사용자를 다시 로드하고, 권한은 `AuthenticatedUser.roleCodes()`(`jwt/AuthenticatedUser.java`: `UserRole`의 Role 중 `isEnabled`인 것의 code)에서 만든다. **토큰 claim의 roles 목록은 인가에 쓰이지 않는다.** 따라서 "USER 없는 토큰" 케이스는 DB에 ROLE_USER 없는 사용자를 만들어야 한다. 사용자를 못 찾거나 비활성이면 `USER_NOT_ACTIVE`로 401.
  - `src/main/java/com/commerce/pagopa/identity/infrastructure/handler/ApiAuthenticationEntryPoint.java`: 요청 속성 `authErrorCode`가 없으면 `ErrorCode.UNAUTHORIZED`로 401 JSON(`ApiResponse.error`) 응답.
  - `src/main/java/com/commerce/pagopa/identity/application/UserValidateApiService.java` `validateRequestable`: ROLE_SELLER 보유 시 `ROLE_ALREADY_EXISTS`(ErrorCode: CONFLICT, `ROLE_001`), ACTIVE 아니면 `USER_NOT_ACTIVE`.
  - 테스트 지원: `src/test/java/com/commerce/pagopa/support/ControllerIntegrationTest.java`(`@SpringBootTest` + `@AutoConfigureMockMvc` + `@MySqlIntegrationTest`), `support/testcontainers/DatabaseCleaner.java`, `support/fixture/RoleFixture`(`aRoleUser`/`aRoleSeller`/`aRoleAdmin`), `UserFixture.aUser(String)`, `UserRoleFixture.aUserRole(user, role)`.
  - 실제 사용자 토큰 예시: `src/test/java/com/commerce/pagopa/ordering/presentation/OrderCancelStaleReadIntegrationTest.java`(`@BeforeEach`에서 `databaseCleaner.clean()` 후 Role·User 저장, `jwtTokenProvider.generateAccessToken(id, email, roles)`). 이 테스트의 판매자 사용자는 ROLE_USER + ROLE_SELLER를 둘 다 가진다.
  - 401 패턴 예시: `src/test/java/com/commerce/pagopa/merchant/presentation/SellerProductHideAuthIntegrationTest.java`(`@MockitoBean SellerProductService`, `PATCH /api/v1/sellers/products/{productId}`, `$.success=false`, `$.error.code`).

## 태스크 목록

### TASK-019 ✅ 판매자 승급 요청 인가 수정 — SecurityConfig 규칙 순서 + SellerSecurityConfig 원복 + 인가 통합 테스트
- 복잡도: 낮음~중간 (설정 2파일 + 통합 테스트 1파일)
- 의존: 없음
- 한 태스크로 둔 근거: 설정 변경과 그 인가 동작을 검증하는 테스트가 서로 떼어 낼 수 없고(테스트만 먼저 넣으면 USER 200 케이스가 실패, 설정만 먼저 바꾸면 검증 없는 인가 변경), 합쳐도 2시간 이내 크기다.
- 구현 범위:
  - `src/main/java/com/commerce/pagopa/identity/infrastructure/security/config/SellerSecurityConfig.java` — HEAD(6f32164) 내용으로 원복 (작업 트리의 `/api/v1/sellers/**` 추가 2곳 제거). 원복 후 `git diff HEAD -- <이 파일>`이 비어 있어야 한다.
  - `src/main/java/com/commerce/pagopa/identity/infrastructure/security/config/SecurityConfig.java` — `.requestMatchers(HttpMethod.POST, "/api/v1/sellers/request").hasRole("USER")`를 `.requestMatchers("/api/v1/sellers/**").hasRole("SELLER")` **바로 앞**에 선언. SELLER 규칙은 HEAD대로 유지. 다른 규칙은 건드리지 않는다.
  - (신규) `src/test/java/com/commerce/pagopa/merchant/presentation/SellerUserRequestAuthIntegrationTest.java` — `@ControllerIntegrationTest`, 실제 보안 필터 체인 사용.
    - `SellerUserService`는 `@MockitoBean`으로 막아 인가만 검증한다(서비스 가드는 이 태스크 범위 밖).
    - JWT 필터가 `JwtAuthenticationService.loadActiveUser`로 사용자·역할을 다시 읽으므로, 이 서비스를 `@MockitoBean`으로 두고 원하는 `AuthenticatedUser`(역할)를 반환하게 한 뒤 `JwtTokenProvider`로 토큰을 만든다. (Advisor 2026-12-08 변경: 계획의 DB 픽스처 방식보다 단순해 채택)
    - 테스트 케이스:
      1. ROLE_USER 사용자 토큰 → `POST /api/v1/sellers/request` 200, `sellerUserService.request(userId)` 1회 호출
      2. Authorization 헤더 없음 → 401, `$.success=false`, `$.error.code=AUTH_001`(`ErrorCode.UNAUTHORIZED`), 서비스 호출 없음
      3. ROLE_ADMIN만 가진 사용자 토큰 → 403 (상태코드만 검증), 서비스 호출 없음
      4. ROLE_SELLER만 가진 사용자 토큰 → 403 (상태코드만 검증), 서비스 호출 없음
      5. 회귀: ROLE_USER만 가진 사용자 토큰으로 `/api/v1/sellers/products/**` 호출(예: `PATCH /api/v1/sellers/products/{productId}`) → 403 (상태코드만 검증)
    - 403 응답 본문 형식은 검증하지 않는다(accessDeniedHandler 없음, 응답 형식 개선은 별도 점검 중).
    - 회귀 케이스(5)에서 `SellerProductService`가 컨텍스트에 필요하면 `@MockitoBean`으로 두고 `verifyNoInteractions`를 검증해도 된다.
- verify:
  - `./gradlew test --tests "com.commerce.pagopa.merchant.presentation.SellerUserRequestAuthIntegrationTest"`
  - `./gradlew test --tests "com.commerce.pagopa.merchant.presentation.SellerProductHideAuthIntegrationTest"`
  - `./gradlew test`
- 완료 기준:
  - [x] `SellerSecurityConfig.java`가 HEAD와 동일 (`git diff HEAD`에 변경 없음)
  - [x] `SecurityConfig.java`에서 `POST /api/v1/sellers/request` USER 규칙이 `/api/v1/sellers/**` SELLER 규칙보다 먼저 선언되고, SELLER 규칙은 유지됨
  - [x] `SellerUserRequestAuthIntegrationTest` 5개 케이스(USER 200 / 토큰 없음 401 AUTH_001 / ADMIN만 403 / SELLER만 403 / USER로 sellers/products 403) 통과
  - [x] `SellerProductHideAuthIntegrationTest` 4개 케이스 통과 (401 JSON 유지, 302 아님)
  - [x] `./gradlew test` 전체 통과 (ApplicationModulithTest 포함)
  - [x] Critic APPROVE
- 메모:
  - 이 엔드포인트는 문자열 요청 바디가 없어 ""·"  " 케이스는 해당 없음.
  - 이 태스크는 응답 DTO·API 시그니처를 바꾸지 않는다(인가 규칙만 변경).

## 백로그 (지난 스프린트에서 분리만 하고 아직 등록하지 않은 태스크)
- 관리자 상품 상태 변경 API — pagopa-web `src/pages/admin/AdminProductsPage.js`가 `/admin/products/{productId}/status`에 `{status}` 바디를 보내지만 백엔드 엔드포인트 없음 (출처: TASK-008 메모)
  - (Advisor 2026-12-02 확인) 같은 파일은 상태 변경 PATCH 외에도 목록 조회 `GET /admin/products?page&size`(20·48행)와 삭제 `DELETE /admin/products/{id}`(101행)를 호출하지만, 백엔드에는 `/admin/products` 경로가 전혀 없음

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
| TASK-019 | 판매자 승급 요청 인가 수정 — SecurityConfig 규칙 순서 + SellerSecurityConfig 원복 + 인가 통합 테스트 | 2026-12-08 | APPROVE | (스프린트 진행 중) |

## 블로킹 이슈

(없음 — #1은 2026-11-30 해결, 내용은 [sprint-01](docs/tasks/sprint-01-delete-hide.md) 참고. #2는 2026-11-30 해결, 내용은 [sprint-02](docs/tasks/sprint-02-review-query.md) 참고)
