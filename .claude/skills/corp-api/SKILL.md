---
name: corp-api
description: 백엔드에 API나 오류 처리를 추가·수정할 때 corp-common(BizException, ErrorCode, CurrentUser) 사용법
---

# corp-common 사용법

규칙 전문은 `backend/CLAUDE.md`의 "사내 공통 모듈 corp-common" 절이다. 여기에는 쓰는 방법만 둔다. 소스는 `libs/corp-common`이다.

## 오류

```java
throw new BizException(CourseErrorCode.COURSE_CLOSED);                       // 기본 메시지
throw new BizException(CourseErrorCode.COURSE_CLOSED, "종료된 과정입니다. id=" + id); // 대상 정보를 붙인 메시지
```

- `ErrorCode` 구현은 도메인 패키지의 enum이다. 상태 코드와 기본 메시지를 가진다. 명명과 기존 code 표는 `guides/error-codes.md`.
- 응답은 `GlobalExceptionHandler`가 `ErrorResponse{code,message,fieldErrors}`로 만든다. `ApiResponse`로 감싸지 않는다.
- 5xx 코드(`INTERNAL_ERROR`)는 메시지를 응답에 노출하지 않고 로그에만 남긴다.

## 현재 사용자

컨트롤러 파라미터에 `CurrentUser user`를 선언한다. 메서드는 `employeeId()`, `name()`, `role()`, `isAdmin()`뿐이다. OpenAPI에는 나타나지 않는다.

## 새 API 절차

1. 컨트롤러는 `templates/Controller.java.md`를 따른다.
2. 새 오류가 있으면 도메인 enum에 상수를 추가한다.
3. 서비스·도메인에서는 BizException만 던진다. `CorpRulesTest`가 raw 예외 생성을 막는다.
4. 스펙이 바뀌면 프론트 클라이언트를 재생성한다(`eduhub-api` 스킬).
