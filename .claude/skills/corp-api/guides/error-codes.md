# 오류 코드 가이드

## 명명

- 새 code는 `도메인_의미` 형식의 enum 상수다. 예: `ENROLLMENT_SESSION_FULL`.
- 아래 표의 기존 code는 프론트가 문자열에 의존하므로 이름과 상태를 바꾸지 않는다.
- 위치: 도메인 `domain` 패키지의 `XxxErrorCode` enum. 도메인에 속하지 않으면 `common/error/GeneralErrorCode`.
- 응답 code는 enum 상수 이름(`name()`)이다.

## 상태 코드 고르기

| 상황 | 상태 |
|---|---|
| 입력 형식·검증 오류 | 400 |
| 토큰 없음·인증 실패 | 401 |
| 역할 부족 | 403 |
| 대상 없음 | 404 |
| 현재 상태에서 할 수 없는 요청, 중복 | 409 |
| 서버 정합성 위반 | 500 (메시지 비노출) |

## 기존 code

| code | 상태 | enum |
|---|---|---|
| NOT_FOUND | 404 | GeneralErrorCode |
| INTERNAL_ERROR | 500 | GeneralErrorCode |
| INVALID_CREDENTIALS | 401 | AuthErrorCode |
| UNAUTHORIZED | 401 | AuthErrorCode |
| COURSE_CLOSED | 409 | CourseErrorCode |
| SESSION_CLOSED | 409 | CourseErrorCode |
| SESSION_STARTED | 409 | CourseErrorCode |
| SESSION_START_DATE_LOCKED | 409 | CourseErrorCode |
| CAPACITY_BELOW_CONFIRMED | 409 | CourseErrorCode |
| ALREADY_ENROLLED | 409 | EnrollmentErrorCode |
| NOT_CANCELLABLE | 409 | EnrollmentErrorCode |

`GlobalExceptionHandler`가 직접 내는 code(변경 없음): VALIDATION_ERROR, INVALID_REQUEST(400), DATA_CONFLICT(409). 401 UNAUTHORIZED, 403 FORBIDDEN은 `SecurityErrorHandlers`가 낸다.
