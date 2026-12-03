# 컨트롤러 템플릿

실제 코드는 `EnrollmentController`를 참고한다. 사용하는 corp-common 요소는 `CurrentUser`(`employeeId()`, `isAdmin()`)와 `BizException`뿐이다.

```java
package com.example.eduhub.enrollment.api;

import com.example.corp.common.auth.CurrentUser;
import com.example.eduhub.common.error.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Xxx")
@RestController
public class XxxController {

  private final XxxService xxxService; // Repository를 직접 쓰지 않는다 (CorpRulesTest)

  public XxxController(XxxService xxxService) {
    this.xxxService = xxxService;
  }

  @Operation(summary = "무엇을 하는지 한 줄")
  @ApiResponse(responseCode = "200", description = "성공")
  @ApiResponse(
      responseCode = "404",
      description = "대상이 없음 (NOT_FOUND)",
      content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
  @PostMapping("/api/v1/xxx/{id}/action")
  public XxxResponse action(@PathVariable Long id, CurrentUser user) {
    // 본인 확인 등은 서비스에서 한다. 서비스는 BizException(XxxErrorCode.CODE, "메시지")를 던진다.
    return xxxService.action(id, user.employeeId());
  }
}
```

- 반환은 기존처럼 DTO다. `ApiResponse`(corp-common)로 감싸지 않는다. 위 어노테이션 `ApiResponse`는 swagger 것이다.
- 관리자 전용 경로는 `SecurityConfig`의 경로별 권한으로 막는다.
