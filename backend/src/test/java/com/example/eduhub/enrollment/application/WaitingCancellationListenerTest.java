package com.example.eduhub.enrollment.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.eduhub.common.config.ClockConfig;
import com.example.eduhub.course.application.CourseCommandService;
import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.enrollment.domain.Enrollment;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;

/** 회차·과정 종료 시 대기자 자동 취소 (FR-06, D-23). 종료 → 이벤트 → 취소를 한 트랜잭션으로 검증한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CourseCommandService.class, WaitingCancellationListener.class, ClockConfig.class})
class WaitingCancellationListenerTest {

  private static final LocalDate DAY = LocalDate.now().plusDays(10);
  private static final LocalDateTime BASE = LocalDateTime.of(2026, 6, 1, 9, 0);

  @Autowired private CourseCommandService service;

  @Autowired private TestEntityManager entityManager;

  @Test
  void closeSession_cancelsAllWaiting_keepsConfirmed() {
    Course course = persistCourse();
    CourseSession session = persistSession(course, 2, 2, 3, 1000L);

    service.closeSession(session.getId());
    flushAndClear();

    assertThat(countByStatus(session, EnrollmentStatus.WAITING)).isZero();
    assertThat(countByStatus(session, EnrollmentStatus.CANCELLED)).isEqualTo(3);
    assertThat(countByStatus(session, EnrollmentStatus.CONFIRMED)).isEqualTo(2);
    assertThat(confirmedCount(session)).isEqualTo(2);
  }

  @Test
  void closeCourse_cancelsWaitingOfEverySession() {
    Course course = persistCourse();
    CourseSession first = persistSession(course, 2, 2, 2, 1000L);
    CourseSession second = persistSession(course, 1, 1, 1, 2000L);

    service.closeCourse(course.getId());
    flushAndClear();

    assertThat(countByStatus(first, EnrollmentStatus.WAITING)).isZero();
    assertThat(countByStatus(first, EnrollmentStatus.CANCELLED)).isEqualTo(2);
    assertThat(countByStatus(first, EnrollmentStatus.CONFIRMED)).isEqualTo(2);
    assertThat(countByStatus(second, EnrollmentStatus.WAITING)).isZero();
    assertThat(countByStatus(second, EnrollmentStatus.CANCELLED)).isEqualTo(1);
    assertThat(countByStatus(second, EnrollmentStatus.CONFIRMED)).isEqualTo(1);
    assertThat(confirmedCount(first)).isEqualTo(2);
    assertThat(confirmedCount(second)).isEqualTo(1);
  }

  @Test
  void closeSession_twice_secondCallChangesNothing() {
    Course course = persistCourse();
    CourseSession session = persistSession(course, 1, 1, 1, 1000L);

    service.closeSession(session.getId());
    service.closeSession(session.getId());
    flushAndClear();

    assertThat(countByStatus(session, EnrollmentStatus.CANCELLED)).isEqualTo(1);
    assertThat(countByStatus(session, EnrollmentStatus.CONFIRMED)).isEqualTo(1);
  }

  private Course persistCourse() {
    return entityManager.persistAndFlush(new Course("JPA 기초", "개발", null));
  }

  private CourseSession persistSession(
      Course course, int capacity, int confirmed, int waiting, long firstEmployeeId) {
    CourseSession session =
        entityManager.persistAndFlush(new CourseSession(course, DAY, "A동", capacity));
    long employeeId = firstEmployeeId;
    for (int i = 0; i < confirmed; i++) {
      session.increaseConfirmed();
      entityManager.persist(Enrollment.confirmed(session, employeeId++, BASE.plusMinutes(i)));
    }
    for (int i = 0; i < waiting; i++) {
      entityManager.persist(Enrollment.waiting(session, employeeId++, BASE.plusHours(1 + i)));
    }
    flushAndClear();
    return session;
  }

  private int confirmedCount(CourseSession session) {
    return entityManager.find(CourseSession.class, session.getId()).getConfirmedCount();
  }

  private long countByStatus(CourseSession session, EnrollmentStatus status) {
    return entityManager
        .getEntityManager()
        .createQuery(
            "select count(e) from Enrollment e where e.session.id = :id and e.status = :status",
            Long.class)
        .setParameter("id", session.getId())
        .setParameter("status", status)
        .getSingleResult();
  }

  private void flushAndClear() {
    entityManager.flush();
    entityManager.clear();
  }
}
