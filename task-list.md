# task-list.md
> Planner Agent가 관리. 상태: 🔲 대기 / 🔄 진행중 / ✅ 완료 / ❌ 블로킹
> 태스크 ID는 스프린트가 바뀌어도 이어서 매긴다 (스프린트마다 다시 001부터 시작하지 않음). **다음 ID: TASK-023**
> 종료된 스프린트의 상세 내용은 `docs/tasks/`에 있다 (AGENTS.md Planner "스프린트 종료" 참고).

## 현재 스프린트: sprint-06 보안 필터 체인 인가·인증 실패 응답 정리 (브랜치 `sprint-06-seller-request-auth`)
- 목표: 보안 필터 체인의 인가 규칙과 인증·인가 실패 응답을 정리한다.
  - (TASK-019) `POST /api/v1/sellers/request`(판매자 승급 요청)를 ROLE_USER가 호출할 수 있게 하고, 나머지 `/api/v1/sellers/**`는 기존대로 ROLE_SELLER만 허용한다.
  - (TASK-020) API 체인(`SecurityConfig`)에서 URL 규칙으로 거부된 403을 `ApiResponse` JSON으로 통일한다.
  - (TASK-021) `/api/v1/admin/**`를 Admin 체인(세션·CSRF)에서 API 체인(stateless JWT)으로 옮긴다.
- 기한: (미정)
- 확정된 결정 (사용자 승인):
  - 작업 트리의 `SellerSecurityConfig` 미커밋 변경(securityMatcher·authorize에 `/api/v1/sellers/**` 추가)은 HEAD(6f32164)로 되돌린다. Order 2 체인이 `/api/v1/sellers/request`까지 먼저 잡아 USER 규칙이 실행되지 않고, `/api/v1/sellers/**` 인증 실패가 401 JSON 대신 302 redirect가 되기 때문이다(`SellerProductHideAuthIntegrationTest` 4개 `expected 401 but was 302`).
  - `SecurityConfig`에서 `.requestMatchers(HttpMethod.POST, "/api/v1/sellers/request").hasRole("USER")`를 `.requestMatchers("/api/v1/sellers/**").hasRole("SELLER")`보다 **먼저** 선언한다. `/api/v1/sellers/**` SELLER 규칙은 지우지 않는다.
  - 403 응답 형태는 검증하지 않고 상태코드만 검증한다. `SecurityConfig`에 accessDeniedHandler가 없고, 응답 형식 개선은 별도로 점검 중이다.
  - 이미 SELLER인 사용자의 재요청 차단은 서비스 가드(`UserValidateApiService.validateRequestable` → `ROLE_ALREADY_EXISTS`)가 맡는다. 이번 스프린트에서 서비스 로직은 바꾸지 않는다.
  - (2026-12-08 추가, TASK-020·021) 필터 체인은 클라이언트 유형별로 유지한다: `AdminSecurityConfig`(@Order 1, Thymeleaf, 세션, CSRF), `SellerSecurityConfig`(@Order 2, Thymeleaf), `SecurityConfig`(@Order 3, catch-all, `/api/**` stateless JWT). 권한 검사는 각 체인의 `authorizeHttpRequests` `hasRole()`로 한다. 권한 검사용 커스텀 필터는 두지 않는다.
  - (2026-12-08 추가) pagopa-web(React)은 사용자 전용 화면이 된다. **이번 스프린트에서 pagopa-web은 수정하지 않는다**(pagopa-web 자체 지침 적용).
  - (2026-12-08 추가) 위 "403 응답 형태는 검증하지 않는다"는 TASK-019 한정이다. TASK-020부터 API 체인 403은 `ApiResponse` JSON(`ErrorCode.ACCESS_DENIED`)으로 검증한다.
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
  - (2026-12-08 추가, TASK-020·021 분해 시 확인, HEAD 945ee10)
    - `SecurityConfig.java`: `exceptionHandling`은 `authenticationEntryPoint(apiAuthenticationEntryPoint)`만 등록, accessDeniedHandler 없음. `csrf(AbstractHttpConfigurer::disable)`, `@EnableMethodSecurity`. 규칙 순서는 `/actuator/**` ADMIN → `/api/v1/roles/**` ADMIN → `POST /api/v1/sellers/request` USER → `/api/v1/sellers/**` SELLER → … → `anyRequest().authenticated()`.
    - `src/main/java/com/commerce/pagopa/identity/infrastructure/security/config/AdminSecurityConfig.java`: `@Order(1)`, `csrf(Customizer.withDefaults())`, 세션 `IF_REQUIRED`, `accessDeniedPage("/admin/access-denied")`. securityMatcher 마지막 항목이 `"/api/v1/admin/**"`, authorize에 `.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")`가 있다. JWT 필터·cors 설정 없음.
    - `src/main/java/com/commerce/pagopa/global/exception/handler/GlobalExceptionHandler.java` `handleAccessDenied`: `AccessDeniedException` → `ErrorCode.ACCESS_DENIED`로 `ApiResponse.error` 응답.
    - `src/main/java/com/commerce/pagopa/global/response/ErrorCode.java`: `ACCESS_DENIED(HttpStatus.FORBIDDEN, "COMMON_005", "접근이 거부되었습니다.")`(COMMON 그룹), `FORBIDDEN(HttpStatus.FORBIDDEN, "AUTH_002", "접근 권한이 없습니다.")`(AUTH 그룹). `ErrorCode.ACCESS_DENIED`는 `GlobalExceptionHandler`와 `src/test/java/com/commerce/pagopa/merchant/presentation/SellerProductControllerTest.java`(120·215행 `$.error.code` 검증)에서 쓰이고, `ErrorCode.FORBIDDEN`은 src/main·src/test 어디서도 참조되지 않는다.
    - `src/main/java/com/commerce/pagopa/identity/infrastructure/handler/`에는 `ApiAuthenticationEntryPoint.java`만 있다. 스타일: `@Slf4j @Component @RequiredArgsConstructor`, `tools.jackson.databind.json.JsonMapper` 주입, `response.isCommitted()`면 return, `log.warn("[AuthenticationEntryPoint] path={}, errorCode={}, message={}", ...)`, `setContentType("application/json;charset=UTF-8")`, `getWriter().write(jsonMapper.writeValueAsString(ApiResponse.error(errorCode)))`.
    - 단위 테스트 예시: `src/test/java/com/commerce/pagopa/identity/infrastructure/handler/ApiAuthenticationEntryPointTest.java`(`new JsonMapper()`로 직접 생성, `MockHttpServletRequest/Response`, status·contentType·`success`·`error.code`·`error.message` 검증).
    - `src/test/java/com/commerce/pagopa/merchant/presentation/SellerUserRequestAuthIntegrationTest.java`: 403 케이스 3개(`requestSeller_roleAdminOnly_forbidden`, `requestSeller_roleSellerOnly_forbidden`, `hideProduct_roleUser_forbidden`)는 현재 `status().isForbidden()`만 검증. `@MockitoBean JwtAuthenticationService.loadActiveUser`가 `AuthenticatedUser(USER_ID, EMAIL, Set.of(roleCode))`를 반환하게 하고 `JwtTokenProvider.generateAccessToken`으로 토큰 생성.
    - `src/main/java/com/commerce/pagopa/assistant/knowledge/presentation/admin/AssistantKnowledgeAdminController.java`: `@Hidden @RestController @RequestMapping("/api/v1/admin/assistant/knowledge")`, `POST /sync` → `assistantKnowledgeSyncService.syncAll()`, `POST /{sourceId}/sync` → `sync(sourceId)`. **둘 다 `ResponseEntity.noContent()`로 204를 반환한다(200 아님).** `AssistantKnowledgeSyncService`(`assistant/knowledge/application/`)는 public class.
    - `/api/v1/admin/**` 컨트롤러는 위 하나뿐. src/main/resources·src/test에서 `api/v1/admin` grep 결과 없음 → 이 컨트롤러를 호출하는 기존 백엔드 테스트 없음. `src/test/java/com/commerce/pagopa/assistant/knowledge/`에는 `application/`만 있다.
    - pagopa-web `src/api/assistantApi.js`(156·163행)가 `/admin/assistant/knowledge/sync`, `/admin/assistant/knowledge/{sourceId}/sync`를 호출한다(읽기만 함, 이번 스프린트 수정 대상 아님).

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

### TASK-020 ✅ API 체인 403 응답을 ApiResponse JSON으로 통일 — ApiAccessDeniedHandler 추가 + SecurityConfig 등록
- 복잡도: 낮음 (신규 핸들러 1 + 설정 1곳 + 테스트 2파일)
- 의존: TASK-019 (✅, 945ee10)
- 구현 범위:
  - (신규) `src/main/java/com/commerce/pagopa/identity/infrastructure/handler/ApiAccessDeniedHandler.java` — `AccessDeniedHandler` 구현. `ApiAuthenticationEntryPoint`와 같은 스타일(`@Slf4j @Component @RequiredArgsConstructor`, `JsonMapper` 주입, `response.isCommitted()`면 return, `log.warn`으로 path·errorCode·message 기록, `application/json;charset=UTF-8`, status `ErrorCode.ACCESS_DENIED.getHttpStatus()`, 본문 `ApiResponse.error(ErrorCode.ACCESS_DENIED)`).
  - `src/main/java/com/commerce/pagopa/identity/infrastructure/security/config/SecurityConfig.java` — `ApiAccessDeniedHandler` 필드 주입, `exceptionHandling`에 `.accessDeniedHandler(apiAccessDeniedHandler)` 추가. 다른 규칙·설정은 건드리지 않는다.
  - (신규) `src/test/java/com/commerce/pagopa/identity/infrastructure/handler/ApiAccessDeniedHandlerTest.java` — `ApiAuthenticationEntryPointTest`와 같은 방식(`new JsonMapper()`, Mock request/response). 케이스:
    1. 403, contentType `application/json;charset=UTF-8`, `success=false`, `error.code=COMMON_005`, `error.message`=`ErrorCode.ACCESS_DENIED.getMessage()`
    2. 이미 커밋된 응답이면 아무것도 쓰지 않는다(예: `response.setCommitted(true)` 후 호출 → 본문 비어 있음)
  - `src/test/java/com/commerce/pagopa/merchant/presentation/SellerUserRequestAuthIntegrationTest.java` — 403 케이스 3개(`requestSeller_roleAdminOnly_forbidden`, `requestSeller_roleSellerOnly_forbidden`, `hideProduct_roleUser_forbidden`)에 `jsonPath("$.success").value(false)`, `jsonPath("$.error.code").value(ErrorCode.ACCESS_DENIED.getCode())` 추가. 다른 케이스는 건드리지 않는다.
  - `AdminSecurityConfig`·`SellerSecurityConfig`의 403 처리는 건드리지 않는다.
- verify:
  - `./gradlew test --tests "com.commerce.pagopa.identity.infrastructure.handler.ApiAccessDeniedHandlerTest"`
  - `./gradlew test --tests "com.commerce.pagopa.merchant.presentation.SellerUserRequestAuthIntegrationTest"`
  - `./gradlew test --tests "com.commerce.pagopa.merchant.presentation.SellerProductControllerTest"` (기존 @PreAuthorize 경로 `ACCESS_DENIED` 검증 유지 확인)
  - `./gradlew test`
- 완료 기준:
  - [x] `ApiAccessDeniedHandler`가 `ErrorCode.ACCESS_DENIED`로 `ApiResponse.error` JSON 403을 쓰고, 커밋된 응답에는 쓰지 않는다
  - [x] `SecurityConfig` `exceptionHandling`에 accessDeniedHandler 등록, `AdminSecurityConfig`·`SellerSecurityConfig`는 `git diff`에 변경 없음
  - [x] `ApiAccessDeniedHandlerTest` 2개 케이스 통과
  - [x] `SellerUserRequestAuthIntegrationTest` 5개 케이스 통과, 403 케이스 3개가 `$.success=false`·`$.error.code=COMMON_005` 검증
  - [x] `./gradlew test` 전체 통과 (ApplicationModulithTest 포함)
  - [x] Critic APPROVE
- 메모:
  - ErrorCode 선택 근거: `ACCESS_DENIED`(COMMON_005)와 `FORBIDDEN`(AUTH_002)은 둘 다 HTTP 403이다. `@PreAuthorize` 거부는 이미 `GlobalExceptionHandler.handleAccessDenied`가 `ACCESS_DENIED`로 응답하고 `SellerProductControllerTest`가 그 코드를 검증한다. URL 규칙 거부와 메서드 보안 거부는 같은 "권한 부족" 상황이므로 클라이언트가 같은 코드를 받도록 `ACCESS_DENIED`를 쓴다(Advisor 선호와 일치). `FORBIDDEN`은 현재 어디서도 참조되지 않는다 — 삭제하지 않고 언급만 한다(CLAUDE.md 4).
  - 응답 DTO·시그니처 변경 아님. 바디 없던 403이 기존 `ApiResponse` 에러 형식을 갖게 되는 변화다.
  - 문자열 요청 바디 없음 → ""·"  " 케이스 해당 없음.

### TASK-021 ✅ `/api/v1/admin/**`를 Admin 체인에서 API 체인으로 이동 + 관리자 지식 동기화 인가 통합 테스트
- 복잡도: 낮음~중간 (설정 2파일 + 통합 테스트 1파일)
- 의존: TASK-020 (USER 403 케이스가 `$.error.code=COMMON_005`를 검증하므로)
- 순서(테스트 먼저): 통합 테스트를 먼저 작성해 현재 동작(Admin 체인: 무토큰 302 `/admin/login`, POST는 CSRF 403)으로 실패하는 것을 확인한 뒤 설정을 바꾼다.
- 구현 범위:
  - (신규) `src/test/java/com/commerce/pagopa/assistant/knowledge/presentation/admin/AssistantKnowledgeAdminAuthIntegrationTest.java` — `@ControllerIntegrationTest`, `@MockitoBean JwtAuthenticationService`(TASK-019 테스트와 같은 토큰 주입 방식), `@MockitoBean AssistantKnowledgeSyncService`. 대상 `POST /api/v1/admin/assistant/knowledge/sync`. 케이스:
    1. 토큰 없음 → 401, `$.success=false`, `$.error.code=AUTH_001`, 서비스 호출 없음
    2. ROLE_USER 토큰 → 403, `$.success=false`, `$.error.code=COMMON_005`(`ErrorCode.ACCESS_DENIED`), 서비스 호출 없음
    3. ROLE_ADMIN 토큰 → **204**(컨트롤러가 `noContent()` 반환), `syncAll()` 1회 호출
    4. ROLE_ADMIN 토큰 + CSRF 토큰 없음(`csrf()` post-processor 미사용) → 204. 3과 요청이 같으면 3의 DisplayName에 "CSRF 토큰 없이"를 드러내는 것으로 합쳐도 된다.
  - `src/main/java/com/commerce/pagopa/identity/infrastructure/security/config/AdminSecurityConfig.java` — securityMatcher의 `"/api/v1/admin/**"`와 authorize의 `.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")` 제거. 그 외 변경 없음.
  - `src/main/java/com/commerce/pagopa/identity/infrastructure/security/config/SecurityConfig.java` — `.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")`를 `/api/v1/roles/**` ADMIN 규칙 바로 뒤에 추가(`anyRequest` 앞). 다른 규칙 순서는 건드리지 않는다.
- verify:
  - `./gradlew test --tests "com.commerce.pagopa.assistant.knowledge.presentation.admin.AssistantKnowledgeAdminAuthIntegrationTest"`
  - `./gradlew test --tests "com.commerce.pagopa.merchant.presentation.SellerUserRequestAuthIntegrationTest"`
  - `./gradlew test`
- 완료 기준:
  - [x] `AdminSecurityConfig`에 `/api/v1/admin/**`가 남아 있지 않고, Thymeleaf 관리자 경로(`/admin`, `/admin/**`, `/admin-assets/**`, google-admin oauth2) 설정은 그대로
  - [x] `SecurityConfig`에 `/api/v1/admin/**` ADMIN 규칙이 `anyRequest` 앞에 있음
  - [x] `AssistantKnowledgeAdminAuthIntegrationTest` 케이스(무토큰 401 AUTH_001 / USER 403 COMMON_005 / ADMIN 204 + `syncAll` 호출 / CSRF 토큰 없이 ADMIN 204) 통과
  - [x] `./gradlew test` 전체 통과 (ApplicationModulithTest 포함)
  - [x] Critic APPROVE
- 메모:
  - **인증 방식 변경**: 이 API는 세션(Admin 체인, CSRF 필요) → JWT(API 체인, stateless, CSRF 비활성)로 바뀐다. 응답 DTO·시그니처 변경은 아니다. 관리자 Thymeleaf 화면은 세션 그대로.
  - 이 컨트롤러를 호출하는 기존 백엔드 테스트는 없다(src/test grep 결과 없음) → 깨질 기존 테스트 없음.
  - pagopa-web `src/api/assistantApi.js`가 이 경로를 호출하지만 이번 스프린트에서 수정하지 않는다. 화면 제공 방식은 백로그 참고.
  - Advisor 브리프는 ADMIN 케이스를 200으로 적었으나 컨트롤러가 204를 반환하므로 204로 검증한다(응답 코드는 바꾸지 않는다).
  - 문자열 요청 바디 없음(`{sourceId}` path variable 엔드포인트는 이번 테스트 대상 아님) → ""·"  " 케이스 해당 없음.

### TASK-022 ✅ 비로그인 검색 기록 API 500 수정 — `@AuthenticationPrincipal` → `@CurrentUser UserIdentity`
- 등록: Advisor 2026-12-08 (사용자 요청으로 TASK-021과 병렬 진행, worktree `task-022-anonymous-principal`에서 구현 후 cherry-pick. planner 분해 생략 — 범위가 작음)
- 원인: `/api/v1/search-histories/**`는 permitAll이라 비로그인 principal이 문자열 "anonymousUser"이고, `@AuthenticationPrincipal(expression = "userId")`가 SpEL `EL1008E`(String에 userId 없음)로 500. Critic이 수정 전 코드로 재현 확인.
- 구현: `discovery/presentation/SearchHistoryController` 3개 메서드를 `@Parameter(hidden = true) @CurrentUser UserIdentity user`로 교체(ProductController.search와 같은 방식), 쓰지 않게 된 HttpServletRequest/Response·GuestSessionCookieFactory 정리. URL·메서드·응답 DTO 불변.
- 부수효과: 로그인 사용자에게는 이 API에서 게스트 세션 쿠키를 만들지 않는다. SearchHistoryService가 userId를 우선 사용하므로 동작 영향 없음.
- 테스트: `discovery/presentation/SearchHistoryAnonymousIntegrationTest` — 비로그인 GET / DELETE 단건 / DELETE 전체 200(userId null, sessionId non-blank), USER GET 200(getHistories(1L, null)).
- 범위 밖: 다른 컨트롤러의 `@AuthenticationPrincipal`은 모두 authenticated 경로라 변경하지 않음.
- 완료 기준:
  - [x] 새 테스트 4건 수정 전 실패·수정 후 통과
  - [x] `./gradlew test` 전체 통과 (231 tests, 0 fail, 1 skip — Critic 실행), ApplicationModulithTest 포함
  - [x] Critic APPROVE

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
| TASK-019 | 판매자 승급 요청 인가 수정 — SecurityConfig 규칙 순서 + SellerSecurityConfig 원복 + 인가 통합 테스트 | 2026-12-08 | APPROVE | (스프린트 진행 중) |
| TASK-020 | API 체인 403 응답을 ApiResponse JSON으로 통일 — ApiAccessDeniedHandler 추가 + SecurityConfig 등록 | 2026-12-08 | APPROVE | (스프린트 진행 중) |
| TASK-021 | `/api/v1/admin/**`를 Admin 체인에서 API 체인으로 이동 + 관리자 지식 동기화 인가 통합 테스트 | 2026-12-08 | APPROVE | (스프린트 진행 중) |
| TASK-022 | 비로그인 검색 기록 API 500 수정 — `@AuthenticationPrincipal` → `@CurrentUser UserIdentity` | 2026-12-08 | APPROVE | (스프린트 진행 중) |

## 블로킹 이슈

(없음 — #1은 2026-11-30 해결, 내용은 [sprint-01](docs/tasks/sprint-01-delete-hide.md) 참고. #2는 2026-11-30 해결, 내용은 [sprint-02](docs/tasks/sprint-02-review-query.md) 참고)
