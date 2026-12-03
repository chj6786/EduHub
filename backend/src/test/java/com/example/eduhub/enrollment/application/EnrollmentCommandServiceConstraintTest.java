package com.example.eduhub.enrollment.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.corp.common.error.BizException;
import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionRepository;
import com.example.eduhub.enrollment.domain.Enrollment;
import com.example.eduhub.enrollment.domain.EnrollmentRepository;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** 무결성 위반 분기 (FR-04, D-08): 활성 신청 유니크 제약만 ALREADY_ENROLLED, 나머지는 그대로 전파한다. DB 없이 목으로 돈다. */
class EnrollmentCommandServiceConstraintTest {

  private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
  private static final LocalDate TODAY = LocalDate.of(2026, 6, 10);

  private final CourseSessionRepository sessionRepository = mock(CourseSessionRepository.class);
  private final EnrollmentRepository enrollmentRepository = mock(EnrollmentRepository.class);
  private final EnrollmentCommandService service =
      new EnrollmentCommandService(
          sessionRepository,
          enrollmentRepository,
          Clock.fixed(TODAY.atTime(9, 30).atZone(ZONE).toInstant(), ZONE),
          new WaitlistPromotion(enrollmentRepository),
          mock(javax.persistence.EntityManager.class));

  @Test
  void enroll_activeUniqueViolation_throwsAlreadyEnrolled() {
    stubViolation("UX_ENROLLMENT_SESSION_EMPLOYEE_ACTIVE");

    assertThatThrownBy(() -> service.enroll(1L, 100L))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("ALREADY_ENROLLED");
  }

  @Test
  void enroll_otherConstraintViolation_propagatesAsIs() {
    stubViolation("fk_enrollment_session");

    assertThatThrownBy(() -> service.enroll(1L, 100L))
        .isInstanceOf(DataIntegrityViolationException.class)
        .isNotInstanceOf(BizException.class);
  }

  @Test
  void enroll_wrappedActiveUniqueViolation_throwsAlreadyEnrolled() {
    stubThrow(
        new DataIntegrityViolationException(
            "위반",
            new RuntimeException(
                new ConstraintViolationException(
                    "위반", new SQLException("dup"), "ux_enrollment_session_employee_active"))));

    assertThatThrownBy(() -> service.enroll(1L, 100L))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("ALREADY_ENROLLED");
  }

  @Test
  void enroll_violationWithoutCause_propagatesAsIs() {
    stubThrow(new DataIntegrityViolationException("위반"));

    assertThatThrownBy(() -> service.enroll(1L, 100L))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Test
  void enroll_nullConstraintName_propagatesAsIs() {
    stubViolation(null);

    assertThatThrownBy(() -> service.enroll(1L, 100L))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private void stubViolation(String constraintName) {
    stubThrow(
        new DataIntegrityViolationException(
            "위반", new ConstraintViolationException("위반", new SQLException("dup"), constraintName)));
  }

  private void stubThrow(DataIntegrityViolationException ex) {
    CourseSession session =
        new CourseSession(new Course("JPA 기초", "개발", null), TODAY.plusDays(1), "A동", 5);
    when(sessionRepository.findByIdForUpdate(eq(1L))).thenReturn(Optional.of(session));
    when(enrollmentRepository.existsBySessionIdAndEmployeeIdAndStatusIn(
            anyLong(), anyLong(), any()))
        .thenReturn(false);
    when(enrollmentRepository.saveAndFlush(any(Enrollment.class))).thenThrow(ex);
  }
}
