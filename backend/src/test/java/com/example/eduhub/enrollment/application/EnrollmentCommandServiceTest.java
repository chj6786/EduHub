package com.example.eduhub.enrollment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.common.error.NotFoundException;
import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.enrollment.domain.Enrollment;
import com.example.eduhub.enrollment.domain.EnrollmentRepository;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.util.ReflectionTestUtils;

/** 수강 신청 서비스 (FR-04). 로컬 eduhub_test DB에서 돌고 테스트마다 롤백된다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
  EnrollmentCommandService.class,
  WaitlistPromotion.class,
  EnrollmentCommandServiceTest.FixedClockConfig.class
})
class EnrollmentCommandServiceTest {

  private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
  private static final LocalDate TODAY = LocalDate.of(2026, 6, 10);
  private static final LocalDateTime NOW = TODAY.atTime(9, 30);

  @TestConfiguration
  static class FixedClockConfig {
    @Bean
    Clock clock() {
      return Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
    }
  }

  @Autowired private EnrollmentCommandService service;

  @Autowired private EnrollmentRepository enrollmentRepository;

  @Autowired private TestEntityManager entityManager;

  @Test
  void enroll_success_createsConfirmedAndIncreasesCount() {
    CourseSession session = persistSession(TODAY.plusDays(1), 2);

    EnrollmentResponse response = service.enroll(session.getId(), 100L);
    flushAndClear();

    assertThat(response.getId()).isNotNull();
    assertThat(response.getSessionId()).isEqualTo(session.getId());
    assertThat(response.getEmployeeId()).isEqualTo(100L);
    assertThat(response.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(response.getCreatedAt()).isEqualTo(NOW);

    Enrollment found = entityManager.find(Enrollment.class, response.getId());
    assertThat(found.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(confirmedCount(session)).isEqualTo(1);
  }

  @Test
  void enroll_unknownSession_throwsNotFound() {
    assertThatThrownBy(() -> service.enroll(999_999L, 100L)).isInstanceOf(NotFoundException.class);
  }

  @Test
  void enroll_closedSession_throwsSessionClosed() {
    CourseSession session = persistSession(TODAY.plusDays(1), 2);
    session.close();
    entityManager.flush();

    assertCode(() -> service.enroll(session.getId(), 100L), "SESSION_CLOSED");
    assertNothingChanged(session);
  }

  @Test
  void enroll_startsToday_throwsSessionStarted() {
    CourseSession session = persistSession(TODAY, 2);

    assertCode(() -> service.enroll(session.getId(), 100L), "SESSION_STARTED");
    assertNothingChanged(session);
  }

  @Test
  void enroll_startedInPast_throwsSessionStarted() {
    CourseSession session = persistSession(TODAY.minusDays(3), 2);

    assertCode(() -> service.enroll(session.getId(), 100L), "SESSION_STARTED");
    assertNothingChanged(session);
  }

  @Test
  void enroll_twice_throwsAlreadyEnrolled() {
    CourseSession session = persistSession(TODAY.plusDays(1), 5);
    service.enroll(session.getId(), 100L);

    assertCode(() -> service.enroll(session.getId(), 100L), "ALREADY_ENROLLED");
    flushAndClear();

    assertThat(confirmedCount(session)).isEqualTo(1);
    assertThat(sessionRows(session)).isEqualTo(1);
  }

  /** FR-05, D-18: 정원이 차면 대기로 등록하고 순번을 돌려준다. 확정 인원은 그대로다. */
  @Test
  void enroll_full_registersWaitingWithNumber() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    EnrollmentResponse first = service.enroll(session.getId(), 100L);
    assertThat(first.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(first.getWaitingNumber()).isNull();

    EnrollmentResponse second = service.enroll(session.getId(), 101L);
    EnrollmentResponse third = service.enroll(session.getId(), 102L);
    flushAndClear();

    assertThat(second.getStatus()).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(second.getWaitingNumber()).isEqualTo(1);
    assertThat(third.getStatus()).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(third.getWaitingNumber()).isEqualTo(2);
    assertThat(entityManager.find(Enrollment.class, second.getId()).getStatus())
        .isEqualTo(EnrollmentStatus.WAITING);
    assertThat(confirmedCount(session)).isEqualTo(1);
  }

  @Test
  void enroll_waitingThenEnrollAgain_throwsAlreadyEnrolled() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    service.enroll(session.getId(), 100L);
    service.enroll(session.getId(), 101L);
    flushAndClear();

    assertCode(() -> service.enroll(session.getId(), 101L), "ALREADY_ENROLLED");
    flushAndClear();

    assertThat(confirmedCount(session)).isEqualTo(1);
    assertThat(
            enrollmentRepository.existsBySessionIdAndEmployeeIdAndStatusIn(
                session.getId(), 101L, java.util.Arrays.asList(EnrollmentStatus.WAITING)))
        .isTrue();
  }

  /** 검사 순서: 대기 중인 사람이 종료된 회차에 신청하면 SESSION_CLOSED가 먼저다. */
  @Test
  void enroll_waitingOnClosedSession_throwsSessionClosedFirst() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    service.enroll(session.getId(), 100L);
    service.enroll(session.getId(), 101L);
    session.close();
    entityManager.flush();

    assertCode(() -> service.enroll(session.getId(), 101L), "SESSION_CLOSED");
  }

  @Test
  void enroll_alreadyEnrolledOnFullSession_throwsAlreadyEnrolledFirst() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    service.enroll(session.getId(), 100L);

    assertCode(() -> service.enroll(session.getId(), 100L), "ALREADY_ENROLLED");
  }

  /** FR-06: 확정자가 취소하면 대기 1순위가 확정되고 확정 인원은 그대로다. */
  @Test
  void cancel_confirmed_promotesFirstWaiting() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    EnrollmentResponse first = service.enroll(session.getId(), 100L);
    EnrollmentResponse w1 = service.enroll(session.getId(), 101L);
    EnrollmentResponse w2 = service.enroll(session.getId(), 102L);
    flushAndClear();

    EnrollmentResponse result = service.cancel(first.getId(), 100L);
    flushAndClear();

    assertThat(result.getStatus()).isEqualTo(EnrollmentStatus.CANCELLED);
    assertThat(result.getWaitingNumber()).isNull();
    assertThat(statusOf(first)).isEqualTo(EnrollmentStatus.CANCELLED);
    assertThat(statusOf(w1)).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(w2)).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(confirmedCount(session)).isEqualTo(1);
    assertThat(waitingAhead(session, w2)).isEqualTo(0L);
  }

  @Test
  void cancel_waiting_keepsCountAndShiftsFollowers() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    service.enroll(session.getId(), 100L);
    EnrollmentResponse w1 = service.enroll(session.getId(), 101L);
    EnrollmentResponse w2 = service.enroll(session.getId(), 102L);
    flushAndClear();

    service.cancel(w1.getId(), 101L);
    flushAndClear();

    assertThat(statusOf(w1)).isEqualTo(EnrollmentStatus.CANCELLED);
    assertThat(statusOf(w2)).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(confirmedCount(session)).isEqualTo(1);
    assertThat(waitingAhead(session, w2)).isEqualTo(0L);
  }

  @Test
  void cancel_confirmedWithoutWaiting_decreasesCount() {
    CourseSession session = persistSession(TODAY.plusDays(1), 2);
    EnrollmentResponse first = service.enroll(session.getId(), 100L);
    service.enroll(session.getId(), 101L);
    flushAndClear();

    service.cancel(first.getId(), 100L);
    flushAndClear();

    assertThat(confirmedCount(session)).isEqualTo(1);
  }

  /** D-22: 남의 신청과 없는 신청은 구별하지 않고 404, 상태는 그대로다. */
  @Test
  void cancel_othersEnrollment_throwsNotFoundAndChangesNothing() {
    CourseSession session = persistSession(TODAY.plusDays(1), 2);
    EnrollmentResponse mine = service.enroll(session.getId(), 100L);
    flushAndClear();

    assertThatThrownBy(() -> service.cancel(mine.getId(), 999L))
        .isInstanceOf(NotFoundException.class);
    flushAndClear();

    assertThat(statusOf(mine)).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(confirmedCount(session)).isEqualTo(1);
  }

  @Test
  void cancel_unknownEnrollment_throwsNotFound() {
    assertThatThrownBy(() -> service.cancel(999_999L, 100L)).isInstanceOf(NotFoundException.class);
  }

  @Test
  void cancel_twice_throwsNotCancellable() {
    CourseSession session = persistSession(TODAY.plusDays(1), 2);
    EnrollmentResponse e = service.enroll(session.getId(), 100L);
    service.cancel(e.getId(), 100L);
    flushAndClear();

    assertCode(() -> service.cancel(e.getId(), 100L), "NOT_CANCELLABLE");
    flushAndClear();

    assertThat(confirmedCount(session)).isEqualTo(0);
  }

  @Test
  void cancel_completed_throwsNotCancellable() {
    CourseSession session = persistSession(TODAY.plusDays(1), 2);
    EnrollmentResponse e = service.enroll(session.getId(), 100L);
    Enrollment entity = entityManager.find(Enrollment.class, e.getId());
    ReflectionTestUtils.setField(entity, "status", EnrollmentStatus.COMPLETED);
    flushAndClear();

    assertCode(() -> service.cancel(e.getId(), 100L), "NOT_CANCELLABLE");
    flushAndClear();

    assertThat(statusOf(e)).isEqualTo(EnrollmentStatus.COMPLETED);
    assertThat(confirmedCount(session)).isEqualTo(1);
  }

  @Test
  void cancel_closedSession_throwsSessionClosedAndChangesNothing() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    EnrollmentResponse first = service.enroll(session.getId(), 100L);
    EnrollmentResponse waiting = service.enroll(session.getId(), 101L);
    session.close();
    flushAndClear();

    assertCode(() -> service.cancel(first.getId(), 100L), "SESSION_CLOSED");
    flushAndClear();

    assertThat(statusOf(first)).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(waiting)).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(confirmedCount(session)).isEqualTo(1);
  }

  /** D-19: 시작일 당일과 과거는 취소할 수 없다. */
  @Test
  void cancel_startsTodayOrPast_throwsSessionStarted() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    EnrollmentResponse first = service.enroll(session.getId(), 100L);
    EnrollmentResponse waiting = service.enroll(session.getId(), 101L);
    session.update(TODAY, "A동", 1, TODAY);
    flushAndClear();

    assertCode(() -> service.cancel(first.getId(), 100L), "SESSION_STARTED");
    flushAndClear();
    assertThat(statusOf(first)).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(waiting)).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(confirmedCount(session)).isEqualTo(1);

    ReflectionTestUtils.setField(
        entityManager.find(CourseSession.class, session.getId()), "startDate", TODAY.minusDays(2));
    flushAndClear();

    assertCode(() -> service.cancel(waiting.getId(), 101L), "SESSION_STARTED");
    flushAndClear();
    assertThat(statusOf(first)).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(statusOf(waiting)).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(confirmedCount(session)).isEqualTo(1);
  }

  /** 검사 순서: 종료 회차의 이미 취소된 신청은 NOT_CANCELLABLE이 SESSION_CLOSED보다 먼저다. */
  @Test
  void cancel_cancelledOnClosedSession_throwsNotCancellableFirst() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    EnrollmentResponse e = service.enroll(session.getId(), 100L);
    service.cancel(e.getId(), 100L);
    session.close();
    flushAndClear();

    assertCode(() -> service.cancel(e.getId(), 100L), "NOT_CANCELLABLE");
  }

  /** 검사 순서: 종료됐고 시작일도 지난 회차는 SESSION_CLOSED가 SESSION_STARTED보다 먼저다. */
  @Test
  void cancel_closedAndStarted_throwsSessionClosedFirst() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    EnrollmentResponse e = service.enroll(session.getId(), 100L);
    session.update(TODAY.minusDays(1), "A동", 1, TODAY);
    session.close();
    flushAndClear();

    assertCode(() -> service.cancel(e.getId(), 100L), "SESSION_CLOSED");
  }

  /** D-29: 수료자는 자리를 차지한 신청이므로 같은 회차에 다시 신청할 수 없다. 카운터는 그대로다. */
  @Test
  void enroll_completedEmployee_throwsAlreadyEnrolled() {
    CourseSession session = persistSession(TODAY.plusDays(1), 2);
    EnrollmentResponse e = service.enroll(session.getId(), 100L);
    flushAndClear();
    Enrollment found = entityManager.find(Enrollment.class, e.getId());
    ReflectionTestUtils.setField(found, "status", EnrollmentStatus.COMPLETED);
    flushAndClear();

    assertCode(() -> service.enroll(session.getId(), 100L), "ALREADY_ENROLLED");
    flushAndClear();

    assertThat(statusOf(e)).isEqualTo(EnrollmentStatus.COMPLETED);
    assertThat(confirmedCount(session)).isEqualTo(1);
  }

  /** D-08: 취소한 뒤 같은 회차에 다시 신청할 수 있다. */
  @Test
  void cancel_thenEnrollAgain_allowed() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    EnrollmentResponse e = service.enroll(session.getId(), 100L);
    service.cancel(e.getId(), 100L);
    flushAndClear();

    EnrollmentResponse again = service.enroll(session.getId(), 100L);
    flushAndClear();

    assertThat(again.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(again.getId()).isNotEqualTo(e.getId());
    assertThat(confirmedCount(session)).isEqualTo(1);
  }

  private EnrollmentStatus statusOf(EnrollmentResponse e) {
    return entityManager.find(Enrollment.class, e.getId()).getStatus();
  }

  private long waitingAhead(CourseSession session, EnrollmentResponse e) {
    Enrollment found = entityManager.find(Enrollment.class, e.getId());
    return enrollmentRepository.countWaitingAhead(
        session.getId(), found.getCreatedAt(), found.getId());
  }

  private void assertCode(Runnable action, String code) {
    assertThatThrownBy(action::run)
        .isInstanceOf(ConflictException.class)
        .extracting("code")
        .isEqualTo(code);
  }

  private void assertNothingChanged(CourseSession session) {
    flushAndClear();
    assertThat(confirmedCount(session)).isEqualTo(0);
    assertThat(sessionRows(session)).isEqualTo(0);
  }

  private long sessionRows(CourseSession session) {
    return entityManager
        .getEntityManager()
        .createQuery("select count(e) from Enrollment e where e.session.id = :id", Long.class)
        .setParameter("id", session.getId())
        .getSingleResult();
  }

  private int confirmedCount(CourseSession session) {
    return entityManager.find(CourseSession.class, session.getId()).getConfirmedCount();
  }

  private CourseSession persistSession(LocalDate startDate, int capacity) {
    Course course = entityManager.persist(new Course("JPA 기초", "개발", null));
    return entityManager.persistAndFlush(new CourseSession(course, startDate, "A동", capacity));
  }

  private void flushAndClear() {
    entityManager.flush();
    entityManager.clear();
  }
}
