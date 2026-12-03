# NFR-03 인증 기반 구현 계획

- 설계 명세: [`docs/design/NFR-03.md`](../design/NFR-03.md) (승인됨 2026-11-26)
- 브랜치: `feature/nfr-03-auth` (`feature/fr-04-enroll` 기준)
- 상태: **승인됨 (2026-11-26)**

## 공통 규칙 (모든 작업)

- 확인 명령은 `backend/`에서 실행한다. 작업을 마칠 때 `./gradlew spotlessApply`를 실행한다.
- 이 계획에 적힌 파일만 바꾼다. 다른 파일이 필요하면 멈추고 보고한다.
- 주석에 근거 ID(NFR-03, D-10~D-14)를 단다. Java 8 문법만 쓴다(`var`, `List.of` 금지).
- 직접 만든 인증 필터(`OncePerRequestFilter` 등)를 만들지 않는다(D-10).
- 비밀키·비밀번호를 코드·설정 파일·테스트 코드에 쓰지 않는다. 테스트에서 다른 키가 필요하면 실행 중에 생성한다(예: 위조 토큰용 키).

## 사전 준비 (개발자, T3 전에)

루트 `.env`에 아래 두 값을 추가한다. Claude는 `.env`를 읽거나 고칠 수 없다.

```
EDUHUB_JWT_SECRET=<32바이트 이상 임의 문자열>
EDUHUB_DEV_PASSWORD=<dev 계정 3개의 공통 비밀번호>
```

비밀키 생성 예 (PowerShell): `[Convert]::ToBase64String((1..48 | ForEach-Object { Get-Random -Maximum 256 }))`

## 순서와 의존

```
T1 ─────────────────────────────┐
T2 ─ T3 ─ T4 ─ T5 ─┬─ T7 ─ T8   │
          └── T6 ──┘            │
```

- T1(문서)은 독립이다. T2 → T3 → T4 → T5 순서다. T6은 T3 뒤(PasswordEncoder 필요)에 언제든 할 수 있다.
- T7은 T5, T6 뒤에, T8은 T7 뒤에 한다.
- implementer에게는 한 번에 하나씩 맡긴다(루트 `CLAUDE.md` 개발 절차 2번).

## 확대 보고 기준 표시

⚠️는 루트 `CLAUDE.md` 5번 기준(파일 3개 이상, 여러 계층)에 걸리는 작업이다. 파일을 모두 적었으므로 **이 계획을 승인하면 ⚠️ 작업도 승인된 것으로 본다.** 계획에 없는 파일이 필요하거나 diff가 1,000줄을 넘으면 다시 보고한다.

---

## T1. 결정 사항과 환경 변수 이름 기록

- 바꿀 파일:
  - `docs/requirements.md`: 결정 사항 표에 D-10~D-14 추가 (명세 2절 그대로)
  - `.env.example`: `# ===== Auth (NFR-03) =====` 아래 `EDUHUB_JWT_SECRET=`, `EDUHUB_DEV_PASSWORD=` (값 없이 이름만, 32바이트 이상이라는 주석)
- 완료 기준: 표 형식이 D-01~D-09와 같다. `.env.example`에 값이 없다.
- 확인 명령: 없음(문서). 리뷰어가 확인한다.

## T2. 직원 스키마와 도메인 ⚠️ (파일 5개, 마이그레이션 + 도메인)

- 바꿀 파일:
  - `backend/src/main/resources/db/migration/V3__create_employee.sql` (새 파일): 명세 4절 그대로
  - `backend/src/main/java/com/example/eduhub/auth/package-info.java` (새 파일): "auth는 다른 도메인 패키지를 참조하지 않는다. enrollment·course가 auth를 참조할 수 있다"
  - `backend/src/main/java/com/example/eduhub/auth/domain/EmployeeRole.java` (새 파일): `EMPLOYEE`, `ADMIN`
  - `backend/src/main/java/com/example/eduhub/auth/domain/Employee.java` (새 파일): setter 없음, 생성자 `Employee(employeeNo, name, passwordHash, role)`
  - `backend/src/main/java/com/example/eduhub/auth/domain/EmployeeRepository.java` (새 파일): `Optional<Employee> findByEmployeeNo(String)`, `boolean existsByEmployeeNo(String)`
  - `backend/src/test/java/com/example/eduhub/auth/domain/EmployeeRepositoryTest.java` (새 파일, `@DataJpaTest`): 저장·조회, 사번 중복 유일 위반, role CHECK 위반(네이티브 INSERT)
- 완료 기준: V3 적용과 `ddl-auto=validate` 통과. 기존 테스트 모두 통과(아직 보안 의존성 없음).
- 확인 명령: `./gradlew test --tests "*EmployeeRepositoryTest*"`, 그다음 `./gradlew test`

## T3. 보안 기반과 기존 슬라이스 테스트 ⚠️ (파일 12개, 빌드·설정·common·auth·테스트)

보안 의존성을 넣는 순간 모든 엔드포인트가 막히므로, 의존성·설정·기존 테스트 수정을 한 작업으로 묶는다. 나누면 중간 상태에서 빌드가 깨진다.

- 바꿀 파일:
  - `backend/build.gradle.kts`: `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server`, `testImplementation("org.springframework.security:spring-security-test")`
  - `backend/src/main/resources/application.yml`: `eduhub.jwt.secret: ${EDUHUB_JWT_SECRET}`, `eduhub.jwt.expires-in: 60m`
  - `.../auth/config/JwtProperties.java` (새 파일): `@ConfigurationProperties("eduhub.jwt")`, `@Validated`. UTF-8 32바이트 미만이면 기동 실패. `SecretKey secretKey()` (`HmacSHA256`)
  - `.../auth/config/JwtConfig.java` (새 파일): `JwtDecoder`(HS256), `JwtEncoder`(`NimbusJwtEncoder` + `ImmutableSecret`), `PasswordEncoder`(BCrypt)
  - `.../auth/config/SecurityConfig.java` (새 파일): 명세 5.1절 `SecurityFilterChain`과 role → `ROLE_*` 변환. 디코더·인코더 빈은 `JwtConfig`에 두어 슬라이스 테스트가 `SecurityConfig`만 import할 수 있게 한다
  - `.../auth/CurrentUser.java` (새 파일): `from(Jwt)`, `id()`, `role()`. `sub`가 숫자가 아니거나 `role`이 없으면 `InvalidBearerTokenException`(401)
  - `.../common/error/SecurityErrorHandlers.java` (새 파일): `AuthenticationEntryPoint`(401 `UNAUTHORIZED`), `AccessDeniedHandler`(403 `FORBIDDEN`)를 `@Component`로. `ObjectMapper`로 `ErrorResponse`를 쓴다. 예외 메시지 원문을 노출하지 않는다
  - `.../auth/CurrentUserTest.java` (새 파일, 단위)
  - 기존 슬라이스 테스트 4개: `HealthControllerTest`, `GlobalExceptionHandlerTest`, `CourseControllerTest`, `CourseAdminControllerTest`
    - `@Import({SecurityConfig.class, SecurityErrorHandlers.class})`, `@MockBean JwtDecoder`
    - 관리자 API 요청에는 `.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))`
    - `CourseAdminControllerTest`에 401(토큰 없음), 403(EMPLOYEE) 케이스 각 1개 추가
  - `EnrollmentControllerTest`: 위와 같이 import하고 기존 요청에 `jwt()`를 붙인다(헤더는 T5에서 없앤다). 토큰 없음 401 케이스 추가
- 완료 기준:
  - 공개 경로(`GET /api/v1/courses/**`, `/api/health`)는 토큰 없이 200이다.
  - 401/403 본문이 `ErrorResponse` 형식이다.
  - 사용자 정의 `Filter` 클래스가 없다.
  - 전체 테스트가 통과한다(`.env`에 `EDUHUB_JWT_SECRET` 필요).
- 확인 명령: `./gradlew test`

## T4. 로그인과 현재 사용자 API ⚠️ (파일 7개, auth api·application·테스트)

- 바꿀 파일 (모두 새 파일):
  - `.../auth/application/LoginRequest.java`: `@NotBlank employeeNo`, `@NotBlank password`
  - `.../auth/application/LoginResponse.java`: `accessToken`, `tokenType`("Bearer"), `expiresIn`(초), `user`
  - `.../auth/application/UserResponse.java`: `id`, `employeeNo`, `name`, `role`, `from(Employee)`
  - `.../auth/application/AuthService.java`
    - `login`: 사번 조회 → 없으면 더미 BCrypt 해시로 `matches` 한 번 실행 후 실패. 틀리면 `UnauthorizedException("INVALID_CREDENTIALS")`
    - 발급: `JwtEncoder`, `JwsHeader` HS256, 클레임 `sub`, `role`, `iat`, `exp`. 시각은 `Clock` 빈에서 얻는다
    - `me(Long id)`: 없으면 401 `UNAUTHORIZED`
  - `.../auth/api/AuthController.java`: `POST /api/auth/login`, `GET /api/me`(`@AuthenticationPrincipal Jwt`). `@Tag(name = "Auth")`, `@Operation`, 401 `@ApiResponse`
  - `.../common/error/UnauthorizedException.java`: code·message를 갖는 401 예외. `GlobalExceptionHandler`에 처리 추가 → **`GlobalExceptionHandler.java`도 바꾼다** (이 작업의 7번째 파일)
  - `.../auth/application/AuthServiceTest.java` (`@DataJpaTest` + `@Import(AuthService, JwtConfig, 고정 Clock)`, 테스트용 비밀키 프로퍼티는 `.env` 값 사용): 성공 시 클레임과 만료(발급 + 60분), 없는 사번·틀린 비밀번호가 같은 예외·메시지
- 완료 기준:
  - 사번 없음과 비밀번호 틀림의 응답 본문이 같다.
  - 토큰이 `JwtDecoder`로 다시 검증된다(테스트에서 디코드해 확인).
- 확인 명령: `./gradlew test --tests "*AuthServiceTest*"`, 그다음 `./gradlew test`

## T5. 신청 API를 토큰 사용자로 전환, TODO 정리 ⚠️ (파일 5개, api·문서)

- 바꿀 파일:
  - `.../enrollment/api/EnrollmentController.java`: `@RequestHeader("X-Employee-Id")` 삭제 → `@AuthenticationPrincipal Jwt jwt`, `CurrentUser.from(jwt).id()`. `@Validated`·`@Positive` 중 필요 없어진 것 정리. 401 `@ApiResponse` 추가, TODO(NFR-03) 삭제
  - `.../enrollment/application/EnrollmentCommandService.java`: TODO(NFR-03) 주석을 "employeeId는 컨트롤러가 토큰에서 꺼내 넘긴다(D-13)"로 바꾼다. 로직 변경 없음
  - `.../enrollment/package-info.java`: `auth` 참조 허용 추가
  - `.../course/api/CourseAdminController.java`: TODO(NFR-03) 삭제, OpenAPI 설명을 "ADMIN 전용"으로
  - `.../common/config/OpenApiConfig.java`: bearer JWT `SecurityScheme`과 전역 `SecurityRequirement`
  - `EnrollmentControllerTest.java`: 헤더 테스트(누락·0·문자열 → 400)를 삭제하고, 서비스에 토큰의 `sub`가 넘어가는지 `verify(service).enroll(sessionId, 7L)`로 확인
- 완료 기준:
  - `grep -rn "TODO(NFR-03)" backend/src`와 `grep -rn "X-Employee-Id" backend/src/main` 결과가 없다.
  - Swagger UI에 Authorize 버튼이 나온다(`/v3/api-docs`에 `securitySchemes`).
- 확인 명령: `./gradlew test`

## T6. dev 계정 생성 (파일 2개)

- 바꿀 파일:
  - `.../auth/dev/DevAccountInitializer.java` (새 파일): `@Profile("dev")` `ApplicationRunner`. 명세 6절의 계정 3개를 사번이 없을 때만 만든다. `eduhub.dev.password: ${EDUHUB_DEV_PASSWORD:}`가 비면 경고 로그만 남기고 건너뛴다. 비밀번호를 로그에 쓰지 않는다
  - `backend/src/main/resources/application-dev.yml`: `eduhub.dev.password: ${EDUHUB_DEV_PASSWORD:}`
  - `.../auth/dev/DevAccountInitializerTest.java` (새 파일, `@DataJpaTest` + 직접 생성): 두 번 실행해도 3건, 비밀번호가 비면 0건
- 완료 기준: test 프로필에서는 빈이 만들어지지 않는다.
- 확인 명령: `./gradlew test --tests "*DevAccountInitializerTest*"`

## T7. 보안 통합 테스트 (파일 1개)

- 바꿀 파일: `.../auth/SecurityIntegrationTest.java` (새 파일, `@SpringBootTest` + `@AutoConfigureMockMvc`, 실제 로그인으로 토큰 발급)
  - 데이터는 테스트가 직접 만들고(`employee` 3건, 과정·회차) `@AfterEach`에서 지운다. 비밀번호는 테스트 안에서 생성한 임의 값
  - 시나리오(명세 7절 통합): 로그인 성공 → `/api/me` 200, 로그인 실패 2종 401·본문 동일, 토큰 없음·다른 키 서명·만료 401, 신청자 = 토큰 사원, 과정 등록 401/403/201, 회차 종료 EMPLOYEE 403, 공개 경로 200
- 완료 기준: 시나리오 전부 통과, 테스트 시간 30초 이내.
- 확인 명령: `./gradlew test --tests "*SecurityIntegrationTest*"`, 그다음 `./gradlew build`

## T8. 프론트 API 클라이언트 재생성 (생성 파일만, 명세 Q4)

- 바꿀 파일: `frontend/packages/api-client/src/generated/**` (생성기 결과만)
- 절차: `.env` 준비 후 `backend/`에서 `./gradlew bootRun` → `frontend/`에서 `npm run generate:api` → `npm test -w apps/course-mfe`
- 완료 기준: `AuthApi` 생성, `EnrollmentApi`에서 `xEmployeeId` 파라미터가 없음, course-mfe 테스트 통과.
- 참고:
  - FR-04의 T9(클라이언트 재생성)가 아직 안 됐으므로 이번에 함께 반영된다.
  - 생성 코드는 protect-files 훅이 Edit/Write를 막는다. 생성기(Bash)로만 바꾼다.
  - bootRun이 안 되는 환경이면 implementer가 멈추고 보고하며, 개발자가 직접 실행한다.

---

## 마무리 (메인 세션)

1. 모든 작업이 통과하면 `./gradlew build`(spotlessCheck 포함)를 실행한다.
2. 명세 7절의 curl 5개를 dev 프로필에서 실행해 결과를 기록한다.
3. `critical-reviewer`에게 설계 명세, `feature/fr-04-enroll...feature/nfr-03-auth` diff, T1~T8 리뷰 결과를 넘긴다. 보안(토큰 검증 우회, 권한 규칙 순서, 비밀 노출)을 집중해서 본다.
4. 심각 항목을 고친 뒤 개발자에게 보고한다. 커밋 단위는 그때 정한다.
