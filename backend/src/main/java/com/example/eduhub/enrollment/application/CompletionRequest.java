package com.example.eduhub.enrollment.application;

import java.util.List;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;
import javax.validation.constraints.Size;

/** 수료 처리 요청 (FR-08). 중복 ID는 서비스가 한 번만 처리한다. */
public class CompletionRequest {

  @NotEmpty
  @Size(max = 200)
  private List<@NotNull @Positive Long> employeeIds;

  protected CompletionRequest() {}

  public CompletionRequest(List<Long> employeeIds) {
    this.employeeIds = employeeIds;
  }

  public List<Long> getEmployeeIds() {
    return employeeIds;
  }
}
