package com.example.eduhub.enrollment.application;

import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import com.example.eduhub.enrollment.domain.RosterRow;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 회차 명단의 한 줄 응답 DTO (FR-08, D-27). */
public class RosterEntry {

  private final Long enrollmentId;
  private final Long employeeId;

  @Schema(nullable = true, description = "사번. 직원 행이 없으면 null")
  private final String employeeNo;

  @Schema(nullable = true, description = "이름. 직원 행이 없으면 null")
  private final String name;

  private final EnrollmentStatus status;

  @Schema(nullable = true, description = "대기 순번(1부터). WAITING일 때만 값이 있다")
  private final Integer waitingNumber;

  private final LocalDateTime enrolledAt;

  public RosterEntry(
      Long enrollmentId,
      Long employeeId,
      String employeeNo,
      String name,
      EnrollmentStatus status,
      Integer waitingNumber,
      LocalDateTime enrolledAt) {
    this.enrollmentId = enrollmentId;
    this.employeeId = employeeId;
    this.employeeNo = employeeNo;
    this.name = name;
    this.status = status;
    this.waitingNumber = waitingNumber;
    this.enrolledAt = enrolledAt;
  }

  public static RosterEntry from(RosterRow row) {
    Long number = row.getWaitingNumber();
    return new RosterEntry(
        row.getEnrollmentId(),
        row.getEmployeeId(),
        row.getEmployeeNo(),
        row.getName(),
        EnrollmentStatus.valueOf(row.getStatus()),
        number == null ? null : Integer.valueOf(number.intValue()),
        row.getEnrolledAt());
  }

  public Long getEnrollmentId() {
    return enrollmentId;
  }

  public Long getEmployeeId() {
    return employeeId;
  }

  public String getEmployeeNo() {
    return employeeNo;
  }

  public String getName() {
    return name;
  }

  public EnrollmentStatus getStatus() {
    return status;
  }

  public Integer getWaitingNumber() {
    return waitingNumber;
  }

  public LocalDateTime getEnrolledAt() {
    return enrolledAt;
  }
}
