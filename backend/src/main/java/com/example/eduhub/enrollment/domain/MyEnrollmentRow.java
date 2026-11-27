package com.example.eduhub.enrollment.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 내 신청 내역 조회 결과 projection. getter 이름은 쿼리 별칭과 같다 (FR-07, D-16). */
public interface MyEnrollmentRow {

  Long getEnrollmentId();

  Long getSessionId();

  Long getCourseId();

  String getCourseTitle();

  LocalDate getSessionStartDate();

  String getSessionPlace();

  /** CourseSessionStatus 이름 문자열 (D-35). */
  String getSessionStatus();

  /** EnrollmentStatus 이름 문자열. */
  String getStatus();

  /** WAITING일 때만 값이 있다 (D-15). ROW_NUMBER는 bigint다. */
  Long getWaitingNumber();

  LocalDateTime getEnrolledAt();
}
