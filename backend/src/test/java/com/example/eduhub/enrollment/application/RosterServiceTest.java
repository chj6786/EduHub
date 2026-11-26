package com.example.eduhub.enrollment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.auth.domain.Employee;
import com.example.eduhub.auth.domain.EmployeeRole;
import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.common.error.NotFoundException;
import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionRepository;
import com.example.eduhub.course.domain.CourseSessionStatus;
import com.example.eduhub.enrollment.domain.CompletionFailure;
import com.example.eduhub.enrollment.domain.Enrollment;
import com.example.eduhub.enrollment.domain.EnrollmentRepository;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/** 회차 명단 조회와 수료 처리 서비스 (FR-08, D-24~D-27). 로컬 eduhub_test DB에서 돌고 테스트마다 롤백된다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
// 컨텍스트가 하나 늘 때마다 커넥션 풀이 생겨 로컬 DB 접속 한도에 닿으므로 풀을 작게 둔다.
@TestPropertySource(
    properties = {
      "spring.datasource.hikari.maximum-pool-size=2",
      "spring.datasource.hikari.minimum-idle=1"
    })
@Import({RosterService.class, RosterServiceTest.FixedClockConfig.class})
class RosterServiceTest {

  private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
  private static final LocalDate TODAY = LocalDate.of(2026, 6, 10);
  private static final LocalDateTime NOW = TODAY.atTime(9, 30);
  private static final LocalDateTime BASE = LocalDateTime.of(2026, 1, 1, 0, 0, 0);

  @TestConfiguration
  static class FixedClockConfig {
    @Bean
    Clock clock() {
      return Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
    }
  }

  @Autowired private RosterService service;

  @Autowired private EnrollmentRepository enrollmentRepository;

  @Autowired private CourseSessionRepository courseSessionRepository;

  @Autowired private TestEntityManager entityManager;

  private CourseSession persistSession(LocalDate startDate, int capacity) {
    Course course = entityManager.persist(new Course("JPA 기초", "개발", "설명"));
    CourseSession session =
        entityManager.persist(new CourseSession(course, startDate, "강의실 A", capacity));
    entityManager.flush();
    return session;
  }

  private Employee persistEmployee(String no, String name) {
    Employee e = entityManager.persist(new Employee(no, name, "hash", EmployeeRole.EMPLOYEE));
    entityManager.flush();
    return e;
  }

  private Enrollment confirmed(CourseSession session, Long employeeId, int seconds) {
    session.increaseConfirmed();
    return enrollmentRepository.saveAndFlush(
        Enrollment.confirmed(session, employeeId, BASE.plusSeconds(seconds)));
  }

  private Enrollment waiting(CourseSession session, Long employeeId, int seconds) {
    return enrollmentRepository.saveAndFlush(
        Enrollment.waiting(session, employeeId, BASE.plusSeconds(seconds)));
  }

  private CompletionRequest request(Long... ids) {
    return new CompletionRequest(Arrays.asList(ids));
  }

  private void flushAndClear() {
    entityManager.flush();
    entityManager.clear();
  }

  private EnrollmentStatus statusOf(Enrollment e) {
    return entityManager.find(Enrollment.class, e.getId()).getStatus();
  }

  @Test
  void roster_splitsConfirmedAndWaiting() {
    CourseSession session = persistSession(TODAY.plusDays(1), 2);
    Employee a = persistEmployee("E100", "김하나");
    Employee b = persistEmployee("E101", "이둘");
    Employee c = persistEmployee("E102", "박셋");
    Employee d = persistEmployee("E103", "최넷");
    Enrollment done = confirmed(session, a.getId(), 1);
    done.complete();
    confirmed(session, b.getId(), 2);
    waiting(session, c.getId(), 3);
    waiting(session, d.getId(), 4);
    Enrollment cancelled = waiting(session, 999_999L, 5);
    cancelled.cancel();
    flushAndClear();

    RosterResponse response = service.roster(session.getId());

    assertThat(response.getSessionId()).isEqualTo(session.getId());
    assertThat(response.getCourseTitle()).isEqualTo("JPA 기초");
    assertThat(response.getStartDate()).isEqualTo(TODAY.plusDays(1));
    assertThat(response.getPlace()).isEqualTo("강의실 A");
    assertThat(response.getCapacity()).isEqualTo(2);
    assertThat(response.getConfirmedCount()).isEqualTo(2);
    assertThat(response.getStatus()).isEqualTo(CourseSessionStatus.OPEN);
    assertThat(response.getConfirmed())
        .extracting(RosterEntry::getEmployeeNo, RosterEntry::getName, RosterEntry::getStatus)
        .containsExactly(
            org.assertj.core.api.Assertions.tuple("E100", "김하나", EnrollmentStatus.COMPLETED),
            org.assertj.core.api.Assertions.tuple("E101", "이둘", EnrollmentStatus.CONFIRMED));
    assertThat(response.getConfirmed())
        .extracting(RosterEntry::getWaitingNumber)
        .containsOnlyNulls();
    assertThat(response.getWaiting())
        .extracting(RosterEntry::getEmployeeNo, RosterEntry::getWaitingNumber)
        .containsExactly(
            org.assertj.core.api.Assertions.tuple("E102", 1),
            org.assertj.core.api.Assertions.tuple("E103", 2));
  }

  @Test
  void roster_unknownSession_throwsNotFound() {
    assertThatThrownBy(() -> service.roster(999_999L)).isInstanceOf(NotFoundException.class);
  }

  @Test
  void complete_mixed_returnsCompletedAndFailedWithReasons() {
    CourseSession session = persistSession(TODAY.minusDays(1), 5);
    Enrollment ok = confirmed(session, 1L, 1);
    Enrollment wait = waiting(session, 2L, 2);
    Enrollment already = confirmed(session, 4L, 3);
    already.complete();
    Enrollment cancelledOnly = confirmed(session, 5L, 4);
    cancelledOnly.cancel();
    enrollmentRepository.flush();
    int countBefore = session.getConfirmedCount();

    CompletionResult result = service.complete(session.getId(), request(1L, 2L, 3L, 4L, 5L));
    flushAndClear();

    assertThat(result.getCompleted()).containsExactly(1L);
    assertThat(result.getFailed())
        .extracting(CompletionResult.Failure::getEmployeeId, CompletionResult.Failure::getReason)
        .containsExactly(
            org.assertj.core.api.Assertions.tuple(2L, CompletionFailure.WAITING),
            org.assertj.core.api.Assertions.tuple(3L, CompletionFailure.NOT_ENROLLED),
            org.assertj.core.api.Assertions.tuple(4L, CompletionFailure.ALREADY_COMPLETED),
            org.assertj.core.api.Assertions.tuple(5L, CompletionFailure.NOT_ENROLLED));
    assertThat(statusOf(ok)).isEqualTo(EnrollmentStatus.COMPLETED);
    assertThat(statusOf(wait)).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(statusOf(cancelledOnly)).isEqualTo(EnrollmentStatus.CANCELLED);
    // D-26: 수료 처리는 카운터를 바꾸지 않는다.
    assertThat(entityManager.find(CourseSession.class, session.getId()).getConfirmedCount())
        .isEqualTo(countBefore);
  }

  @Test
  void complete_duplicateIds_processedOnce() {
    CourseSession session = persistSession(TODAY, 5);
    confirmed(session, 1L, 1);

    CompletionResult result = service.complete(session.getId(), request(1L, 1L, 1L));

    assertThat(result.getCompleted()).containsExactly(1L);
    assertThat(result.getFailed()).isEmpty();
  }

  @Test
  void complete_beforeStartDate_throwsSessionNotStarted() {
    CourseSession session = persistSession(TODAY.plusDays(1), 5);
    Enrollment e = confirmed(session, 1L, 1);

    assertThatThrownBy(() -> service.complete(session.getId(), request(1L)))
        .isInstanceOfSatisfying(
            ConflictException.class,
            ex -> assertThat(ex.getCode()).isEqualTo("SESSION_NOT_STARTED"));
    flushAndClear();

    assertThat(statusOf(e)).isEqualTo(EnrollmentStatus.CONFIRMED);
  }

  @Test
  void complete_onStartDate_isAllowed() {
    CourseSession session = persistSession(TODAY, 5);
    confirmed(session, 1L, 1);

    CompletionResult result = service.complete(session.getId(), request(1L));

    assertThat(result.getCompleted()).containsExactly(1L);
  }

  @Test
  void complete_closedSession_isAllowed() {
    CourseSession session = persistSession(TODAY.minusDays(5), 5);
    Enrollment e = confirmed(session, 1L, 1);
    session.close();
    entityManager.flush();

    CompletionResult result = service.complete(session.getId(), request(1L));
    flushAndClear();

    assertThat(result.getCompleted()).containsExactly(1L);
    assertThat(statusOf(e)).isEqualTo(EnrollmentStatus.COMPLETED);
  }

  @Test
  void complete_unknownSession_throwsNotFound() {
    assertThatThrownBy(() -> service.complete(999_999L, request(1L)))
        .isInstanceOf(NotFoundException.class);
  }

  @Test
  void complete_noEnrollments_allFailedNotEnrolled() {
    CourseSession session = persistSession(TODAY, 5);

    CompletionResult result = service.complete(session.getId(), request(7L));

    assertThat(result.getCompleted()).isEqualTo(Collections.emptyList());
    assertThat(result.getFailed()).hasSize(1);
    assertThat(result.getFailed().get(0).getReason()).isEqualTo(CompletionFailure.NOT_ENROLLED);
  }

  /** D-24: 판정은 Asia/Seoul 날짜 기준이다. KST 자정 직후(UTC로는 전날)에도 시작일 당일이면 수료할 수 있다. */
  @Test
  void complete_justAfterKstMidnight_usesSeoulDate() {
    Clock kstMidnight = Clock.fixed(Instant.parse("2026-06-09T15:30:00Z"), ZONE);
    RosterService seoulService =
        new RosterService(courseSessionRepository, enrollmentRepository, kstMidnight);
    CourseSession session = persistSession(LocalDate.of(2026, 6, 10), 5);
    confirmed(session, 1L, 1);

    CompletionResult result = seoulService.complete(session.getId(), request(1L));

    assertThat(result.getCompleted()).containsExactly(1L);
  }
}
