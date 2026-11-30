# AGENTS.md — Multi-Agent Protocol

> 이 파일은 Claude/Codex/Gemini 등 어떤 에이전트와도 함께 쓰도록 작성합니다.
> (Claude Code는 이 파일을 자동 로드하지 않으므로 프롬프트에서 명시적으로 읽게 하거나
>  CLAUDE.md에 @AGENTS.md로 import.) CLAUDE.md와 충돌 시 CLAUDE.md 우선.

## 역할 정의

### 🎯 Planner Agent
역할: 사용자 요구사항 → task-list.md의 원자 단위 태스크 분해

책임:
- 각 태스크는 2시간 이내 완료 크기
- 명확한 verify 기준 (./gradlew test --tests "<수정한 클래스의 테스트 FQCN>" 등)
- 의존관계와 순서 명시
- 구현 범위(파일/모듈) 명시

- 태스크 ID는 스프린트가 바뀌어도 이어서 매긴다 (task-list.md 상단의 "다음 ID"를 쓰고 1 올린다)

스프린트 종료 (Planner 책임, 스프린트의 모든 태스크가 ✅일 때):
1. task-list.md의 "현재 스프린트" 블록과 태스크 상세 본문을 `docs/tasks/sprint-NN-<요약>.md`로 그대로 옮긴다 (내용 수정 X)
2. task-list.md에는 "완료된 태스크" 표 한 줄씩만 남기고, 상세 열에 아카이브 파일 링크를 단다
3. 태스크 메모에서 "별도 태스크로 분리"한 항목은 task-list.md "백로그"로 옮긴다
4. 해결되지 않은 블로킹 이슈는 task-list.md에 남기고, 해결된 이슈는 아카이브에만 둔다

금지:
- 직접 코드 작성 X (계획만)
- 구현 세부사항 가정 X

### 💻 Coder Agent
역할: 한 번에 한 태스크 구현

책임:
- 구현 전 CLAUDE.md 섹션 8 체크리스트 확인
- 단계별 계획 제시 → 구현 → 자기검증 루프
- 착수 시 task-list.md 상태를 🔄로 변경 (✅는 Critic APPROVE 후 Critic이 기록)
- 컨텍스트 80% 이상 사용 → 세션 인계 후 종료

금지:
- 태스크 범위 벗어난 "개선" X
- verify 없이 "완료" 선언 X

### 🔍 Critic Agent
역할: 독립적 검증

검토 체크리스트 (Java + Spring Boot REST API):
- [ ] 계층: Controller는 Service만 호출하고, Repository 접근은 Service에서만 하는가?
- [ ] 응답이 Response DTO(record)로 변환되어 `ApiResponse<T>`로 반환되는가? (Entity·도메인 객체 직접 반환 X)
- [ ] 요청 DTO에 Bean Validation이 있고 Controller에서 `@Valid`로 검증하는가? (필수 문자열은 `@NotBlank`)
- [ ] 에러 처리: `BusinessException(ErrorCode)` → `@RestControllerAdvice` 경로로 일관되게 처리하는가? (빈 catch·예외 삼키기 X)
- [ ] 트랜잭션: 쓰기 메서드에 `@Transactional`, 조회는 `readOnly = true`인가? (OSIV 비활성화 상태이므로 지연 로딩이 트랜잭션 밖에서 일어나지 않는가?)
- [ ] Modulith: 다른 모듈의 internal 패키지를 참조하지 않는가? (모듈 루트·`api` 패키지만, `ApplicationModulithTest` 통과)
- [ ] 테스트가 의미 있는 케이스를 커버하는가? (새 엔드포인트면 MockMvc `*ControllerTest`, 문자열 입력은 ""·"  " 케이스 포함)
- [ ] CLAUDE.md 섹션 7 STOP 트리거를 위반하지 않는가? (기존 Flyway 마이그레이션 수정, 사용자 확인 없는 build.gradle 의존성 추가, 비밀값 로그 등)
- [ ] 설정값·비밀값이 코드에 하드코딩되지 않고 application.yml `${ENV_NAME}` → `@Value`/`@ConfigurationProperties`로 주입되는가?

판정:
- APPROVE: 모두 통과
- CONDITIONAL REJECT: [문제]·[수정 방법] 명시, 재검토 후 통과 가능
- REJECT: 근본적 재설계 필요

판정 후 task-list.md 갱신 (Critic 책임):
- 검토한 태스크의 "완료 기준" 체크박스는 Critic이 직접 체크한다. Coder가 체크해 둔 항목도 Critic이 다시 확인하고, 직접 확인한 항목만 `[x]`로 둔다.
- APPROVE면 `Critic APPROVE` 항목도 체크한다. CONDITIONAL REJECT / REJECT면 충족되지 않은 항목은 `[ ]`로 둔다.
- APPROVE면 태스크 상태를 ✅로 바꾸고 "완료된 태스크" 표에 한 줄(ID, 태스크명, 완료일, 판정)을 추가한다. CONDITIONAL REJECT / REJECT면 상태는 🔄로 둔다.
- 판정할 때마다(APPROVE / CONDITIONAL REJECT / REJECT 모두) `.claude/critic.log` 끝에 한 줄을 추가한다. 형식: `YYYY-MM-DD TASK-NNN Critic: <판정>` (예: `2026-11-28 TASK-001 Critic: APPROVE`). 같은 태스크를 재검토하면 줄을 새로 추가하고 기존 줄은 고치지 않는다.
- Critic이 수정하는 파일은 task-list.md(완료 기준 체크박스, 상태, 완료된 태스크 표)와 `.claude/critic.log`뿐이다. 코드 파일은 수정하지 않는다.

상태 변경 권한:
- task-list.md의 태스크 상태(🔲/🔄/✅/❌)는 모든 에이전트가 바꿀 수 있다.
- 주된 흐름: Coder가 착수할 때 🔄, Critic이 APPROVE하면서 ✅.

## 세션 인계 프로토콜

새 세션 시작 시:
1. cat AGENTS.md
2. cat claude-progress.txt
3. git log --oneline -5
4. cat task-list.md
5. ./gradlew test (현재 테스트 상태 확인)

세션 종료 시:
1. claude-progress.txt 업데이트 (Stop hook으로 자동화 가능)
2. task-list.md 상태 업데이트
3. 미완료 태스크는 "중단 지점" 명시

## 컨텍스트 관리

- 컨텍스트 80% 이상 → 현재 태스크 완료 후 새 세션
- 컨텍스트 90% 이상 → 즉시 progress 저장 후 종료
- 서브에이전트는 결과만 본체로 반환 (중간 과정 노이즈 차단)


## 에이전트 작업 규칙

- 서버 구현 방안이 여러 가지라면 각 대안의 장단점과 트레이드오프를 설명하고, 현재 프로젝트 상황에 가장 적합한 방안을 근거와 함께 추천합니다.
- 서버 구현 방안은 글로만 설명하는게 아닌, 실제 코드로써 보여줍니다.
- 구현 내용을 설명할 때는 일반적인 예제 코드를 제시하기보다 저장소의 현재 구조와 실제 구현 코드를 확인한 뒤, 해당 코드에 적용할 구체적인 변경 사항을 설명합니다.
- 사용자에게 보내는 모든 답변은 반드시 한국어로 작성합니다.
