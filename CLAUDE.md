# CLAUDE.md — Agent Harness Constitution

> 이 파일은 프롬프트가 아니다. 에이전트 실행 환경의 헌법이다.
> 매 세션 시작 시 가장 먼저 읽힌다.

## 1. Tech Stack
- Runtime: Java 25 이상
- Build: Gradle (반드시 Wrapper `./gradlew` 사용, 전역 `gradle` 명령 사용 금지)
- 구조: Spring Boot + Spring Modulith 기반 모듈형 아키텍처 (버전은 `pagopa-api/build.gradle` 기준)
- pagopa-api/: Spring Web MVC, Bean Validation(`spring-boot-starter-validation`) 검증, 데이터는 in-memory, local DB·ORM(JPA)
- pagopa-web/: React
- Test: JUnit 5 + Spring Boot Test(MockMvc) + AssertJ (pagopa-api/)
- Lint/Format: Spotless (pagopa-api/)
- Package Manager: Gradle (pagopa-api/), npm (pagopa-web/)

## 2. Think Before Coding
- 가정을 명시한다. 불확실하면 먼저 질문한다.
- 여러 해석 가능하면 옵션을 제시한다.
- 더 단순한 방법이 있으면 먼저 말한다.

## 3. Simplicity First
- 요청된 것만 구현. "나중에 쓸지도"의 추상화 금지 (불필요한 interface/impl 분리, 제네릭 베이스 클래스 등).
- 100줄이 30줄로 가능하면 다시 쓴다.
- 외부 패키지나 의존성 추가 전, JDK 표준 라이브러리나 이미 포함된 Spring 기능으로 가능한지 먼저 확인.

## 4. Surgical Changes
- 기존 네이밍/구조를 임의 리팩토링 금지.
- 내 변경이 만든 unused import만 정리.
- 기존 dead code는 언급만 하고 삭제 X.

## 5. Goal-Driven Execution
- "[단계] → verify: [확인법]" 형식.
- 멀티스텝은 계획 먼저:
    1. DTO + Controller 정의 → verify: `./gradlew compileJava` OK
    2. Service/Repository 구현 → verify: 단위 테스트 통과
    3. 통합 테스트 → verify: MockMvc 200 OK

### 자기검증 루프 (모든 구현 작업에 적용)

"완료" 선언 전 반드시:

1단계: 컴파일 확인
- `./gradlew compileTestJava` (main + test 소스 함께 컴파일)
- pagopa-web/ 수정 시: `npm --prefix web run build`
  → 통과 못 하면 수정 후 재시도

2단계: 단위 테스트
- `./gradlew test --tests "<수정한 클래스의 테스트 FQCN>"`
  예: `./gradlew test --tests "com.commerce.pagopa.identity.presentation.UserControllerTest"`
  → 실패 시 원인 파악 후 수정. 통과까지 반복.

3단계: 전체 테스트 + 모듈 구조 검증
- `./gradlew test` (ModularityTest 포함)
  → 기존 테스트 깨지면 내 변경이 원인인지 확인.
  원인이면 수정, 기존 버그면 보고만.

4단계: 검증 완료 보고
---검증 완료 보고---
구현 내용: [한 줄]
컴파일: ✅
단위 테스트: ✅ N pass / 0 fail
전체 테스트: ✅ N pass / 0 fail
모듈 검증(ModularityTest): ✅
추가된 테스트: [파일 + 케이스]
변경된 파일: [목록]

### 입력 검증 테스트 규칙
- 문자열 필드를 추가·수정할 때는 빈 문자열("")과 공백만 있는 값("  ") 케이스 테스트를 함께 작성한다. 필수 문자열은 `@NotEmpty`가 아니라 `@NotBlank`를 쓴다. (근거: 1fa4e49 빈 phone 검증 버그)
---

## 6. 프로젝트 구조
Gradle(pagopa-api/) + npm(pagopa-web/) 모노레포. **pagopa-api/(백엔드)와 pagopa-web/(프론트)는 분리된 프로젝트**이며, 공유 코드·공유 타입은 없다.

```
pagopa/
├── pagopa-api/                  # Spring Boot 백엔드 — Gradle 명령어는 여기서 실행
│   ├── CLAUDE.md, AGENTS.md     # 에이전트 헌법 (이 파일)
│   ├── .claude/                 # 하네스 문서 (failure-audit.md, skills/ ...)
│   ├── .github/                 # workflows/ci.yml, dependabot.yml
│   ├── build.gradle, settings.gradle, gradlew, gradlew.bat, gradle/wrapper/
│   ├── config/                  # application-dev/local.yml, checkstyle/, spotless/
│   ├── docker-compose.yml, prometheus.yml, fluentd/   # 로컬 인프라·모니터링
│   ├── docs/, k6/               # 문서, 부하 테스트 스크립트
│   └── src/
│       ├── main/
│       │   ├── java/com/commerce/pagopa/
│       │   │   ├── PagopaApplication.java
│       │   │   ├── global/      # config, exception, response, util, validator ...
│       │   │   ├── identity/    # Modulith 모듈 (아래 레이어 구조 공통)
│       │   │   │   ├── package-info.java
│       │   │   │   ├── api/             # 다른 모듈에 공개하는 타입
│       │   │   │   ├── application/     # 서비스, dto/request·response
│       │   │   │   ├── domain/
│       │   │   │   ├── event/
│       │   │   │   ├── infrastructure/  # persistence, jwt, oauth, security ...
│       │   │   │   └── presentation/    # Controller (admin/ 포함)
│       │   │   └── assistant/, basket/, catalog/, discovery/, media/, merchant/,
│       │   │       ordering/, payment/, recommendation/, review/
│       │   └── resources/
│       │       ├── application.yml      # 환경변수는 ${ENV_NAME} 형태로 참조
│       │       ├── db/migration/        # Flyway V*__*.sql ...
│       │       ├── templates/           # admin/, seller/ (서버 렌더링 화면)
│       │       ├── static/              # admin-assets/, seller-assets/, images/
│       │       ├── assistant/knowledge/ # faq/, policy/
│       │       └── logback-spring.xml, messages*.properties
│       └── test/
│           ├── java/com/commerce/pagopa/
│           │   ├── ApplicationModulithTest.java  # 모듈 구조 검증
│           │   ├── PagopaApplicationTests.java
│           │   ├── support/             # fixture/, testcontainers/
│           │   └── <모듈>/ ...           # 모듈별 테스트
│           └── resources/               # application-test.yml, logback-test.xml
└── pagopa-web/                  # React(react-scripts) 프론트
    ├── src/
    │   ├── index.js, App.js     # 진입점, 라우팅
    │   ├── api/                 # API 호출
    │   ├── components/          # admin/, layout/, product/, seller/, ui/ ...
    │   ├── pages/               # admin/, seller/ ...
    │   └── config/, hooks/, styles/, utils/
    ├── public/                  # index.html, favicon 등 정적 파일
    └── package.json, package-lock.json
```

원칙:
- 필드·API 변경이 양쪽에 걸치면 **pagopa-api/와 pagopa-web/을 함께 수정**한다 (한쪽만 고치고 끝내지 않는다).
- API 응답은 반드시 Response DTO(record)로 변환해서 반환한다. 도메인 객체·Entity를 직접 반환하지 않는다.
- 요청은 Request DTO + `@Valid`로 검증한다. 검증 실패 응답은 `@RestControllerAdvice`에서 일관되게 처리한다.
- 계층: Controller는 Service만 호출, Service만 Repository로 데이터에 접근한다.
- Modulith 모듈 간에는 모듈 루트 패키지에 공개된 타입만 참조한다. 다른 모듈의 하위(internal) 패키지를 직접 참조하지 않는다. (예외로 다른 모듈의 api 패키지는 참조 가능)
- 새 엔드포인트를 작성하는 API를 개발할 때는 테스트 먼저 작성한 후 구현

## 7. ⛔ 절대 금지 트리거 (STOP)
다음 행동을 하려 할 때 즉시 멈추고 사용자에게 확인을 요청한다:

STOP: .env, .env.*, application-local.yml, application-secret.yml, *.jks, *.p12, *credentials.json, *.pem, service-account.json 커밋
STOP: Entity/도메인 객체를 API 응답에 직접 반환 (Response DTO 변환 필수)
STOP: Controller 엔드포인트를 테스트 없이 추가 (*Test.java 동반)
STOP: 비밀값(secret, token, password, api-key) 로그 출력 또는 System.out.println
STOP: 빈 catch 블록 또는 catch에서 예외 삼키기 (log.error + rethrow 또는 @RestControllerAdvice에서 명시 처리)
STOP: DB 마이그레이션 파일(Flyway V*__*.sql 등) 수정/삭제 (새 마이그레이션 추가만)
STOP: main 브랜치 직접 push (PR 경유)
STOP: gradle/wrapper/ 파일 또는 pagopa-web/package-lock.json 임의 수정·삭제 (빌드·의존성 잠금 파괴)
STOP: build.gradle에 의존성을 사용자 확인 없이 추가 (추가 전에 옵션 제시)
STOP: 다른 Modulith 모듈의 internal 패키지 직접 참조
STOP: 기존 API 응답 시그니처 예고 없이 수정 (DTO 수정 시 보고 후 승인)
STOP: 수정 승인 전, 코드 직접 수정 시도

## 8. 작업 전 체크리스트
- [ ] 새 엔드포인트인가? → 테스트 먼저 작성
- [ ] 설정값/환경변수 추가? → application.yml에 `${ENV_NAME}`로 추가하고 README/.env.example에 목록 갱신
- [ ] 의존성 추가? → 정말 필요한가 다시 확인
- [ ] 응답 DTO 변경? → pagopa-web/ 호출부 동기화, 변경사항 있다면 출력 후 보고

## 9. 빌드 & 테스트 명령어 (모두 프로젝트 루트에서, Windows는 `gradlew.bat`)
- API 실행: `./gradlew bootRun` (http://localhost:8080)
- 테스트: `./gradlew test` (pagopa-api/ JUnit 전체)
- 관련 테스트만: `./gradlew test --tests "<테스트 클래스 FQCN>"`
- 린트(검사): `./gradlew spotlessCheck`
- 포맷(적용): `./gradlew spotlessApply`
- 전체 빌드: `./gradlew build` (컴파일 + 테스트 + spotlessCheck)

## 10. 네이밍 컨벤션
| 종류 | 패턴 | 예시                                      |
|------|------|-------------------------------------------|
| 클래스 / 파일명 | PascalCase (클래스명 = 파일명) | `UserService.java`                        |
| 패키지 | 소문자, 모듈 단위 | `com.commerce.pagopa.identity`            |
| 메서드 | camelCase | `getUserById`                             |
| 상수 | UPPER_SNAKE (`static final`) | `MAX_RETRY`                               |
| 컨트롤러 메서드 | `<verb><Resource>` | `createUser`                              |
| DTO | `<Resource><Action>Request` / `<Resource>Response` | `UserCreateRequestDto`, `UserResponseDto` |
| 테스트 클래스 | `<대상클래스>Test` | `UserControllerTest`                      |
| 내부 커맨드 | `<대상>Command` | `UserCreateRequestCommand`                |

## 11. 누적된 실패 패턴
> 같은 실수 두 번이면 즉시 여기 추가. "다음엔 잘 해줘"는 없다.

| 날짜 | 실패 패턴 | 방지 규칙 |
|------|-----------|-----------|
| 2026-11-25 | 요청 DTO의 구조 예시를 무시(웹 검색 자료 빈약) | 요구사항을 만족할 수 없을 때 임시방편으로 해결하지 않고 대안을 제시하거나 수정 요청 |

## 12. 세션 시작 시 에이전트 행동
1. `git log --oneline -10` 확인
2. README.md 또는 `claude-progress.txt`가 있으면 읽기
3. 위 STOP 트리거 목록 재확인
4. 작업 전 계획 먼저 제시
