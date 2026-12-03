package com.example.eduhub.enrollment.application;

import com.example.eduhub.enrollment.domain.Enrollment;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 수강 신청 응답 DTO (FR-04). */
public class EnrollmentResponse {

  private final Long id;
  private final Long sessionId;
  private final Long employeeId;
  private final EnrollmentStatus status;
  private final LocalDateTime createdAt;

  /** 대기(WAITING)일 때만 값이 있다. 확정이면 null (FR-05). */
  @Schema(nullable = true, description = "대기 순번(1부터). WAITING일 때만 값이 있다")
  private final Integer waitingNumber;

  public EnrollmentResponse(
      Long id, Long sessionId, Long employeeId, EnrollmentStatus status, LocalDateTime createdAt) {
    this(id, sessionId, employeeId, status, createdAt, null);
  }

  public EnrollmentResponse(
      Long id,
      Long sessionId,
      Long employeeId,
      EnrollmentStatus status,
      LocalDateTime createdAt,
      Integer waitingNumber) {
    this.id = id;
    this.sessionId = sessionId;
    this.employeeId = employeeId;
    this.status = status;
    this.createdAt = createdAt;
    this.waitingNumber = waitingNumber;
  }

  public static EnrollmentResponse from(Enrollment enrollment) {
    return from(enrollment, null);
  }

  public static EnrollmentResponse from(Enrollment enrollment, Integer waitingNumber) {
    return new EnrollmentResponse(
        enrollment.getId(),
        enrollment.getSession().getId(),
        enrollment.getEmployeeId(),
        enrollment.getStatus(),
        enrollment.getCreatedAt(),
        waitingNumber);
  }

  public Integer getWaitingNumber() {
    return waitingNumber;
  }

  public Long getId() {
    return id;
  }

  public Long getSessionId() {
    return sessionId;
  }

  public Long getEmployeeId() {
    return employeeId;
  }

  public EnrollmentStatus getStatus() {
    return status;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }
}
