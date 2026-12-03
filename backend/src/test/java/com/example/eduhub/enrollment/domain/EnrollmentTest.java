package com.example.eduhub.enrollment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.corp.common.error.BizException;
import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseSession;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** FR-05·06 신청 도메인 규칙. DB 없이 검증한다. */
class EnrollmentTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 26, 10, 0);

  private final CourseSession session =
      new CourseSession(new Course("JPA 기초", "개발", "설명"), LocalDate.of(2026, 12, 1), "강의실 A", 1);

  @Test
  void confirmed_createsConfirmed() {
    Enrollment e = Enrollment.confirmed(session, 100L, NOW);

    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(e.getEmployeeId()).isEqualTo(100L);
    assertThat(e.getCreatedAt()).isEqualTo(NOW);
  }

  @Test
  void waiting_createsWaiting() {
    Enrollment e = Enrollment.waiting(session, 100L, NOW);

    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.WAITING);
  }

  @Test
  void cancel_confirmed_returnsConfirmedAndCancels() {
    Enrollment e = Enrollment.confirmed(session, 100L, NOW);

    assertThat(e.cancel()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.CANCELLED);
  }

  @Test
  void cancel_waiting_returnsWaitingAndCancels() {
    Enrollment e = Enrollment.waiting(session, 100L, NOW);

    assertThat(e.cancel()).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.CANCELLED);
  }

  @Test
  void cancel_alreadyCancelled_throwsNotCancellable() {
    Enrollment e = Enrollment.confirmed(session, 100L, NOW);
    e.cancel();

    assertThatThrownBy(e::cancel)
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).code().name())
        .isEqualTo("NOT_CANCELLABLE");
  }

  @Test
  void cancel_completed_throwsNotCancellable() {
    Enrollment e = Enrollment.confirmed(session, 100L, NOW);
    ReflectionTestUtils.setField(e, "status", EnrollmentStatus.COMPLETED);

    assertThatThrownBy(e::cancel)
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).code().name())
        .isEqualTo("NOT_CANCELLABLE");
    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.COMPLETED);
  }

  @Test
  void ensureCancellable_confirmedAndWaiting_passWithoutChangingStatus() {
    Enrollment confirmed = Enrollment.confirmed(session, 100L, NOW);
    Enrollment waiting = Enrollment.waiting(session, 101L, NOW);

    confirmed.ensureCancellable();
    waiting.ensureCancellable();

    assertThat(confirmed.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(waiting.getStatus()).isEqualTo(EnrollmentStatus.WAITING);
  }

  @Test
  void ensureCancellable_cancelledOrCompleted_throwsNotCancellableAndKeepsStatus() {
    Enrollment cancelled = Enrollment.confirmed(session, 100L, NOW);
    cancelled.cancel();
    Enrollment completed = Enrollment.confirmed(session, 101L, NOW);
    ReflectionTestUtils.setField(completed, "status", EnrollmentStatus.COMPLETED);

    assertThatThrownBy(cancelled::ensureCancellable)
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).code().name())
        .isEqualTo("NOT_CANCELLABLE");
    assertThatThrownBy(completed::ensureCancellable)
        .isInstanceOf(BizException.class)
        .extracting(ex -> ((BizException) ex).code().name())
        .isEqualTo("NOT_CANCELLABLE");
    assertThat(cancelled.getStatus()).isEqualTo(EnrollmentStatus.CANCELLED);
    assertThat(completed.getStatus()).isEqualTo(EnrollmentStatus.COMPLETED);
  }

  @Test
  void confirmFromWaiting_waiting_becomesConfirmed() {
    Enrollment e = Enrollment.waiting(session, 100L, NOW);

    e.confirmFromWaiting();

    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  @Test
  void confirmFromWaiting_notWaiting_throwsInternalError() {
    Enrollment e = Enrollment.confirmed(session, 100L, NOW);

    assertThatThrownBy(e::confirmFromWaiting)
        .isInstanceOf(BizException.class)
        .extracting(x -> ((BizException) x).code().name())
        .isEqualTo("INTERNAL_ERROR");
  }

  /** FR-08: 확정만 수료로 바뀐다. */
  @Test
  void complete_confirmed_becomesCompletedAndReturnsEmpty() {
    Enrollment e = Enrollment.confirmed(session, 100L, NOW);

    assertThat(e.complete()).isEmpty();
    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.COMPLETED);
  }

  @Test
  void complete_waiting_returnsWaitingAndKeepsStatus() {
    Enrollment e = Enrollment.waiting(session, 100L, NOW);

    assertThat(e.complete()).contains(CompletionFailure.WAITING);
    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.WAITING);
  }

  @Test
  void complete_completed_returnsAlreadyCompleted() {
    Enrollment e = Enrollment.confirmed(session, 100L, NOW);
    e.complete();

    assertThat(e.complete()).contains(CompletionFailure.ALREADY_COMPLETED);
    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.COMPLETED);
  }

  @Test
  void complete_cancelled_returnsNotEnrolled() {
    Enrollment e = Enrollment.confirmed(session, 100L, NOW);
    e.cancel();

    assertThat(e.complete()).contains(CompletionFailure.NOT_ENROLLED);
    assertThat(e.getStatus()).isEqualTo(EnrollmentStatus.CANCELLED);
  }
}
