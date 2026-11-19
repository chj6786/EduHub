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

/** 수강 신청 서비스 (FR-04). 로컬 eduhub_test DB에서 돌고 테스트마다 롤백된다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({EnrollmentCommandService.class, EnrollmentCommandServiceTest.FixedClockConfig.class})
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
  }

  @Test
  void enroll_startsToday_throwsSessionStarted() {
    CourseSession session = persistSession(TODAY, 2);

    assertCode(() -> service.enroll(session.getId(), 100L), "SESSION_STARTED");
  }

  @Test
  void enroll_startedInPast_throwsSessionStarted() {
    CourseSession session = persistSession(TODAY.minusDays(3), 2);

    assertCode(() -> service.enroll(session.getId(), 100L), "SESSION_STARTED");
  }

  @Test
  void enroll_twice_throwsAlreadyEnrolled() {
    CourseSession session = persistSession(TODAY.plusDays(1), 5);
    service.enroll(session.getId(), 100L);

    assertCode(() -> service.enroll(session.getId(), 100L), "ALREADY_ENROLLED");
  }

  @Test
  void enroll_full_throwsSessionFull() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    service.enroll(session.getId(), 100L);

    assertCode(() -> service.enroll(session.getId(), 101L), "SESSION_FULL");
  }

  @Test
  void enroll_failed_doesNotChangeConfirmedCount() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    service.enroll(session.getId(), 100L);
    flushAndClear();

    assertCode(() -> service.enroll(session.getId(), 101L), "SESSION_FULL");
    flushAndClear();

    assertThat(confirmedCount(session)).isEqualTo(1);
    assertThat(
            enrollmentRepository.existsBySessionIdAndEmployeeIdAndStatusIn(
                session.getId(),
                101L,
                java.util.Arrays.asList(EnrollmentStatus.CONFIRMED, EnrollmentStatus.WAITING)))
        .isFalse();
  }

  @Test
  void enroll_alreadyEnrolledOnFullSession_throwsAlreadyEnrolledFirst() {
    CourseSession session = persistSession(TODAY.plusDays(1), 1);
    service.enroll(session.getId(), 100L);

    assertCode(() -> service.enroll(session.getId(), 100L), "ALREADY_ENROLLED");
  }

  private void assertCode(Runnable action, String code) {
    assertThatThrownBy(action::run)
        .isInstanceOf(ConflictException.class)
        .extracting("code")
        .isEqualTo(code);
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
