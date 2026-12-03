package com.example.eduhub.enrollment.application;

import com.example.eduhub.course.domain.CourseSessionStatus;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import com.example.eduhub.enrollment.domain.MyEnrollmentRow;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 내 신청 내역 응답 DTO (FR-07, D-16). */
public class MyEnrollmentResponse {

  private final Long enrollmentId;
  private final Long sessionId;

  @Schema(description = "과정 ID. 과정 상세 화면으로 이동할 때 쓴다 (D-35)")
  private final Long courseId;

  private final String courseTitle;
  private final LocalDate sessionStartDate;
  private final String sessionPlace;

  @Schema(description = "회차 상태. CLOSED면 종료된 회차다 (D-35)")
  private final CourseSessionStatus sessionStatus;

  private final EnrollmentStatus status;

  /** 대기(WAITING)일 때만 값이 있다 (D-15). */
  @Schema(nullable = true, description = "대기 순번(1부터). WAITING일 때만 값이 있다")
  private final Integer waitingNumber;

  private final LocalDateTime enrolledAt;

  public MyEnrollmentResponse(
      Long enrollmentId,
      Long sessionId,
      Long courseId,
      String courseTitle,
      LocalDate sessionStartDate,
      String sessionPlace,
      CourseSessionStatus sessionStatus,
      EnrollmentStatus status,
      Integer waitingNumber,
      LocalDateTime enrolledAt) {
    this.enrollmentId = enrollmentId;
    this.sessionId = sessionId;
    this.courseId = courseId;
    this.courseTitle = courseTitle;
    this.sessionStartDate = sessionStartDate;
    this.sessionPlace = sessionPlace;
    this.sessionStatus = sessionStatus;
    this.status = status;
    this.waitingNumber = waitingNumber;
    this.enrolledAt = enrolledAt;
  }

  public static MyEnrollmentResponse from(MyEnrollmentRow row) {
    Long number = row.getWaitingNumber();
    return new MyEnrollmentResponse(
        row.getEnrollmentId(),
        row.getSessionId(),
        row.getCourseId(),
        row.getCourseTitle(),
        row.getSessionStartDate(),
        row.getSessionPlace(),
        CourseSessionStatus.valueOf(row.getSessionStatus()),
        EnrollmentStatus.valueOf(row.getStatus()),
        number == null ? null : Integer.valueOf(number.intValue()),
        row.getEnrolledAt());
  }

  public Long getEnrollmentId() {
    return enrollmentId;
  }

  public Long getSessionId() {
    return sessionId;
  }

  public Long getCourseId() {
    return courseId;
  }

  public String getCourseTitle() {
    return courseTitle;
  }

  public LocalDate getSessionStartDate() {
    return sessionStartDate;
  }

  public String getSessionPlace() {
    return sessionPlace;
  }

  public CourseSessionStatus getSessionStatus() {
    return sessionStatus;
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
