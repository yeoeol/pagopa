# task-list.md
> Planner Agent가 관리. 상태: 🔲 대기 / 🔄 진행중 / ✅ 완료 / ❌ 블로킹
> 태스크 ID는 스프린트가 바뀌어도 이어서 매긴다 (스프린트마다 다시 001부터 시작하지 않음). **다음 ID: TASK-018**
> 종료된 스프린트의 상세 내용은 `docs/tasks/`에 있다 (AGENTS.md Planner "스프린트 종료" 참고).

## 현재 스프린트: Sprint 04 — 상품 검색 쿼리 메모리 페이지네이션 제거
> 브랜치: `sprint-04-product-search-pagination` · 종료 시 아카이브: `docs/tasks/sprint-04-product-search-pagination.md`

- 목표: 상품 검색 `searchProducts`가 collection fetch join(`product.images`) + `.distinct()` + offset/limit 조합 때문에 메모리에서 페이징하는 문제(HHH90003004 경고)를 없앤다. 페이징은 DB(limit/offset)에서, 이미지는 batch fetch로 로딩
- 기한: 미정
- 확정된 결정 (사용자 제공, 옵션 A):
  1. `ProductRepositoryCustomImpl.searchProducts`에서 `.leftJoin(product.images, productImage).fetchJoin()`과 `.distinct()`를 제거한다. `product.category` leftJoin + fetchJoin(ToOne)은 유지한다
  2. 이미지 로딩은 기존 전역 설정 `hibernate.default_batch_fetch_size: 100`에 맡긴다 (`@BatchSize` 추가·설정 변경·ID 선페이징 2단계 조회 안 함)
  3. count 쿼리, where(`nameStartsWith`), orderBy(`orderSpecifiers(pageable)`), offset/limit, 메서드 시그니처, 응답 DTO, Flyway 마이그레이션은 변경 없음
- 범위 밖: `@BatchSize`/설정 변경, ID 선페이징 2단계 조회, count 쿼리·정렬·조건 변경, `searchProducts` 외 다른 쿼리(경고가 남아도 수정하지 않고 메모로 보고), 응답 DTO·마이그레이션, pagopa-web, 쿼리 수 단정 테스트
- 실행 순서: TASK-017 단일 태스크
- 현재 코드에서 확인한 사실:
  - `src/main/java/com/commerce/pagopa/catalog/infrastructure/persistence/ProductRepositoryCustomImpl.java` 151~183행 `searchProducts`: `selectFrom(product).distinct().leftJoin(product.category, category).fetchJoin().leftJoin(product.images, productImage).fetchJoin().where(nameStartsWith(condition.productName())).orderBy(orderSpecifiers(pageable)).offset(pageable.getOffset()).limit(pageable.getPageSize())`. count 쿼리는 join 없이 `select(product.count()).from(product).where(nameStartsWith(...))`. `orderSpecifiers`는 정렬이 없으면 `product.id.desc()`
  - 같은 파일 29행 `import static com.commerce.pagopa.catalog.domain.QProductImage.productImage;` — 파일 안 사용처는 164행(`searchProducts`의 images join) 한 곳뿐(`grep -n productImage` 기준) → join 제거 시 unused import가 되므로 함께 삭제 대상
  - 호출부 `catalog/application/ProductService.search`(100행 부근): `@Transactional` 안에서 `productPage.map(ProductResponseDto::from)` 변환 (Advisor 확인)
  - `catalog/application/dto/response/ProductResponseDto.java`: `from(Product)`가 `product.getCategory()`(`CategorySimpleResponseDto.from`)와 `product.getImages()`(→ `productImages` 필드, `List<ProductImageResponseDto>`)를 사용. `ProductImageResponseDto(imageUrl, displayOrder, isThumbnail)` → OSIV 비활성이어도 트랜잭션 안 lazy 로딩은 동작
  - `catalog/domain/Product.java`: `images`는 `@OneToMany(mappedBy = "product", cascade = {PERSIST, REMOVE}, orphanRemoval = true)` + 100행 `@OrderBy("displayOrder ASC")` → batch fetch에서도 이미지 순서 보장. 추가는 136행 `addImage(ProductImage)`, `ProductImage.create(String imageUrl, int displayOrder, boolean isThumbnail, Product product)`(`ProductImage.java` 69행)
  - `src/main/resources/application.yml` 20행, `src/test/resources/application-test.yml` 14행에 `default_batch_fetch_size: 100` → 테스트 프로필에서도 batch fetch 적용 (Advisor 확인)
  - `src/test/java/com/commerce/pagopa/catalog/infrastructure/persistence/ProductRepositoryTest.java`: `@Transactional @SpringBootTest @MySqlIntegrationTest`(Testcontainers, Docker 필요). `setUp`에서 카테고리 트리·user·seller·productA/B/C(이미지 없음, `products` 리스트에 저장). `searchProducts_one`("productA" → 1건), `searchProducts_List`("pro" → 3건). `EntityManager` 주입되어 있음(flush/clear 가능). 이미지가 있는 상품·다중 페이지·이미지 로딩 검증 테스트 없음 (Advisor 확인)
  - HHH90003004 경고가 `ProductRepositoryTest`에서 나온다는 것은 TASK-016 진행 메모·Critic 메모 기준이며, 어느 쿼리에서 나오는지는 실행으로 확정되지 않음 → TASK-017 진행 순서 1단계에서 기준값 기록

## 태스크 목록

### TASK-017: 상품 검색 쿼리 collection fetch join 제거 — batch fetch로 이미지 로딩 + searchProducts 페이징·이미지 Repository 테스트 추가
- 상태: ✅
- 복잡도: LOW
- 의존: 없음
- verify: `./gradlew test --tests "com.commerce.pagopa.catalog.infrastructure.persistence.ProductRepositoryTest"`, `./gradlew test --tests "com.commerce.pagopa.catalog.*"` 그리고 전체 `./gradlew test`
- 구현 범위:
  - src/main/java/com/commerce/pagopa/catalog/infrastructure/persistence/ProductRepositoryCustomImpl.java (`searchProducts`에서 `.distinct()`와 `.leftJoin(product.images, productImage).fetchJoin()`만 삭제. 그로 인해 unused가 된 `QProductImage.productImage` static import 삭제 — 삭제 전 다른 메서드 사용 여부 재확인)
  - src/test/java/com/commerce/pagopa/catalog/infrastructure/persistence/ProductRepositoryTest.java (`searchProducts_*` 테스트 추가. 필요하면 이미지 포함 상품 저장 헬퍼 추가 가능 — 기존 테스트 본문·`setUp`은 수정하지 않는다)
- 경계: 위 2개 파일 외 수정 금지. `searchProducts`의 category fetchJoin·count 쿼리·where·orderBy·offset/limit·메서드 시그니처, 같은 파일의 다른 메서드, `ProductService`, 응답 DTO, `application*.yml`, `Product`/`ProductImage` 엔티티, Flyway 마이그레이션 변경 금지
- 진행 순서:
  1. 변경 **전** `./gradlew test --tests "com.commerce.pagopa.catalog.*" --rerun-tasks` 실행 → `build/test-results/test/*.xml`에서 `HHH90003004` grep, 파일별 건수를 메모에 기록 (기준값)
  2. `searchProducts_*` 테스트 추가 → 현재 쿼리(fetch join)로도 통과하는지 확인 (동작 보존용 테스트라 red가 아니어도 됨)
  3. `searchProducts`에서 images join·distinct 삭제 + unused import 정리 → 전체 green + catalog 범위 경고 0건 확인
- 완료 기준:
  - [x] `searchProducts`에 `product.images` join과 `.distinct()`가 없음. `product.category` leftJoin + fetchJoin은 유지. count 쿼리·`where(nameStartsWith(...))`·`orderBy(orderSpecifiers(pageable))`·offset/limit·메서드 시그니처는 변경 전과 동일
  - [x] unused가 된 `productImage` static import 정리 (남은 사용처가 있으면 유지)
  - [x] `ProductRepositoryTest`에 `searchProducts` 테스트 추가 (최소):
    - 이미지 수가 page size/total에 영향 없음: 이미지 3/2/0장 상품들에 size 2 → 첫 페이지 2건·`totalElements`·`totalPages` 일치, 둘째 페이지 나머지 건수, 페이지 간 상품 id 중복 없음
    - 이미지가 DTO 변환 시 정상 로딩: `flush()`/`clear()` 후 조회 결과를 `ProductResponseDto.from`으로 변환했을 때 상품별 `productImages` 개수와 `imageUrl`·`displayOrder`가 저장값과 일치. `@OrderBy("displayOrder ASC")`가 있으므로 displayOrder 오름차순 순서까지 단정 가능(`containsExactly`)
  - [x] 기존 `searchProducts_one`, `searchProducts_List`가 수정 없이 통과
  - [x] HHH90003004: `./gradlew test --tests "com.commerce.pagopa.catalog.*" --rerun-tasks` 후 `grep -rl "HHH90003004" build/test-results/test/` 0건. 변경 전 기준값(1단계)과 변경 후 건수를 메모에 기록. `searchProducts` 외 쿼리에서 경고가 남으면 고치지 않고 메모로 보고(범위 밖)
  - [x] `./gradlew test --tests "com.commerce.pagopa.catalog.infrastructure.persistence.ProductRepositoryTest"` 통과
  - [x] `./gradlew test` 전체 통과 (ApplicationModulithTest 포함)
  - [x] `./gradlew compileTestJava`, `./gradlew spotlessCheck` 통과
  - [x] 새 엔드포인트·문자열 입력 없음 → ""·"  " 케이스 해당 없음
  - [x] Critic APPROVE
- 메모:
  - Docker 필요 (`ProductRepositoryTest`가 Testcontainers MySQL 사용)
  - `setUp`의 productA/B/C가 "pro" 접두어로 검색되므로, 새 테스트 상품은 기존 상품과 겹치지 않는 이름 접두어를 쓰면 total·페이지 단정이 setUp 데이터에 흔들리지 않음 (Planner 제안, 강제 아님)
  - 정렬 미지정 시 `product.id.desc()` → 페이지 내용 단정 시 id 역순 기준
  - 쿼리 수(batch fetch로 IN 1회)까지 단정하는 테스트는 결정 범위 밖 → 요구하지 않음. 필요하면 Coder가 메모로 제안만
  - 진행 메모(Coder): HHH90003004 변경 전 기준값 = ProductRepositoryTest 2건(searchProducts_one/List 시점, 나머지 catalog 클래스 0건). 변경 후 catalog 범위·전체 테스트 0건. 전체 218 tests / 0 fail / 1 skipped, spotlessCheck 통과. 쿼리 수 단정 테스트는 추가하지 않음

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
| TASK-016 | 리뷰 목록 쿼리 collection fetch join 제거 — batch fetch로 이미지 로딩 + productId 쿼리 Repository 테스트 추가 | 2026-12-01 | APPROVE | [sprint-03](docs/tasks/sprint-03-review-list-pagination.md) |
| TASK-017 | 상품 검색 쿼리 collection fetch join 제거 — batch fetch로 이미지 로딩 + searchProducts 페이징·이미지 Repository 테스트 추가 | 2026-12-02 | APPROVE | [sprint-04](docs/tasks/sprint-04-product-search-pagination.md) |

## 블로킹 이슈

(없음 — #1은 2026-11-30 해결, 내용은 [sprint-01](docs/tasks/sprint-01-delete-hide.md) 참고. #2는 2026-11-30 해결, 내용은 [sprint-02](docs/tasks/sprint-02-review-query.md) 참고)
