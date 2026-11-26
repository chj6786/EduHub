package com.example.eduhub.auth.application;

import io.swagger.v3.oas.annotations.media.Schema;
import javax.validation.constraints.NotBlank;

/** 로그인 요청 (NFR-03, D-10). */
public class LoginRequest {

  @Schema(description = "사번", example = "E0001", required = true)
  @NotBlank(message = "사번을 입력해 주세요.")
  private String employeeNo;

  @Schema(description = "비밀번호", required = true)
  @NotBlank(message = "비밀번호를 입력해 주세요.")
  private String password;

  public LoginRequest() {}

  public LoginRequest(String employeeNo, String password) {
    this.employeeNo = employeeNo;
    this.password = password;
  }

  public String getEmployeeNo() {
    return employeeNo;
  }

  public String getPassword() {
    return password;
  }
}
