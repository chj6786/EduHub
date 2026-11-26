package com.example.eduhub.enrollment.application;

import com.example.eduhub.enrollment.domain.CompletionFailure;
import java.util.List;

/** 수료 처리 결과 (FR-08, D-25). 되는 사람은 completed, 안 되는 사람은 사유와 함께 failed에 담는다. */
public class CompletionResult {

  private final List<Long> completed;
  private final List<Failure> failed;

  public CompletionResult(List<Long> completed, List<Failure> failed) {
    this.completed = completed;
    this.failed = failed;
  }

  public List<Long> getCompleted() {
    return completed;
  }

  public List<Failure> getFailed() {
    return failed;
  }

  /** 수료하지 못한 직원과 사유. */
  public static class Failure {

    private final Long employeeId;
    private final CompletionFailure reason;

    public Failure(Long employeeId, CompletionFailure reason) {
      this.employeeId = employeeId;
      this.reason = reason;
    }

    public Long getEmployeeId() {
      return employeeId;
    }

    public CompletionFailure getReason() {
      return reason;
    }
  }
}
