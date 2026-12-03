package com.example.eduhub.enrollment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseSession;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;

/** Flyway V2와 ddl-auto=validate로 엔티티·스키마 일치를 확인한다. 각 테스트는 롤백된다 (FR-04). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class EnrollmentRepositoryTest {

  private static final List<EnrollmentStatus> ACTIVE =
      Arrays.asList(EnrollmentStatus.CONFIRMED, EnrollmentStatus.WAITING);

  @Autowired private EnrollmentRepository enrollmentRepository;

  @Autowired private TestEntityManager entityManager;

  private CourseSession session;

  @BeforeEach
  void setUp() {
    Course course = entityManager.persist(new Course("JPA 기초", "개발", "설명"));
    session =
        entityManager.persist(new CourseSession(course, LocalDate.now().plusDays(7), "강의실 A", 5));
    entityManager.flush();
  }

  @Test
  void saveAndFindById() {
    LocalDateTime createdAt = LocalDateTime.of(2026, 1, 2, 3, 4, 5);
    Enrollment saved = enrollmentRepository.save(Enrollment.confirmed(session, 100L, createdAt));
    entityManager.flush();
    entityManager.clear();

    Enrollment found =
        enrollmentRepository.findById(saved.getId()).orElseThrow(IllegalStateException::new);

    assertThat(found.getSession().getId()).isEqualTo(session.getId());
    assertThat(found.getEmployeeId()).isEqualTo(100L);
    assertThat(found.getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(found.getCreatedAt()).isEqualTo(createdAt);
  }

  @Test
  void duplicateActiveEnrollment_violatesPartialUniqueIndex() {
    enrollmentRepository.saveAndFlush(Enrollment.confirmed(session, 100L, LocalDateTime.now()));

    assertThatThrownBy(
            () ->
                enrollmentRepository.saveAndFlush(
                    Enrollment.confirmed(session, 100L, LocalDateTime.now())))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasStackTraceContaining("ux_enrollment_session_employee_active");
  }

  @Test
  void reEnrollAfterCancelled_isAllowed() {
    Enrollment first =
        enrollmentRepository.saveAndFlush(Enrollment.confirmed(session, 100L, LocalDateTime.now()));
    entityManager
        .getEntityManager()
        .createNativeQuery("UPDATE enrollment SET status = 'CANCELLED' WHERE id = ?1")
        .setParameter(1, first.getId())
        .executeUpdate();
    entityManager.clear();

    Enrollment again =
        enrollmentRepository.saveAndFlush(Enrollment.confirmed(session, 100L, LocalDateTime.now()));

    assertThat(again.getId()).isNotEqualTo(first.getId());
  }

  /** D-29: 수료(COMPLETED) 행도 유니크 인덱스 대상이라 같은 직원의 새 신청이 막힌다. */
  @Test
  void completedEnrollment_blocksNewActiveEnrollment() {
    Enrollment first =
        enrollmentRepository.saveAndFlush(Enrollment.confirmed(session, 100L, LocalDateTime.now()));
    entityManager
        .getEntityManager()
        .createNativeQuery("UPDATE enrollment SET status = 'COMPLETED' WHERE id = ?1")
        .setParameter(1, first.getId())
        .executeUpdate();
    entityManager.clear();

    assertThatThrownBy(
            () ->
                enrollmentRepository.saveAndFlush(
                    Enrollment.confirmed(session, 100L, LocalDateTime.now())))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasStackTraceContaining("ux_enrollment_session_employee_active");
  }

  private Enrollment waiting(Long employeeId, LocalDateTime createdAt) {
    return enrollmentRepository.saveAndFlush(Enrollment.waiting(session, employeeId, createdAt));
  }

  @Test
  void countWaitingAhead_countsEarlierWaitingOnly() {
    LocalDateTime base = LocalDateTime.of(2026, 1, 1, 0, 0, 0);
    Enrollment first = waiting(1L, base);
    Enrollment second = waiting(2L, base.plusSeconds(1));
    Enrollment third = waiting(3L, base.plusSeconds(2));
    enrollmentRepository.saveAndFlush(Enrollment.confirmed(session, 4L, base.minusSeconds(5)));
    Long sessionId = session.getId();

    assertThat(
            enrollmentRepository.countWaitingAhead(sessionId, first.getCreatedAt(), first.getId()))
        .isEqualTo(0);
    assertThat(
            enrollmentRepository.countWaitingAhead(
                sessionId, second.getCreatedAt(), second.getId()))
        .isEqualTo(1);
    assertThat(
            enrollmentRepository.countWaitingAhead(sessionId, third.getCreatedAt(), third.getId()))
        .isEqualTo(2);
  }

  @Test
  void countWaitingAhead_sameCreatedAt_ordersById() {
    LocalDateTime same = LocalDateTime.of(2026, 1, 1, 0, 0, 0);
    Enrollment a = waiting(1L, same);
    Enrollment b = waiting(2L, same);
    Long sessionId = session.getId();

    assertThat(enrollmentRepository.countWaitingAhead(sessionId, a.getCreatedAt(), a.getId()))
        .isEqualTo(0);
    assertThat(enrollmentRepository.countWaitingAhead(sessionId, b.getCreatedAt(), b.getId()))
        .isEqualTo(1);
  }

  private CourseSession otherSession() {
    Course course = entityManager.persist(new Course("다른 과정", "개발", "설명"));
    CourseSession other =
        entityManager.persist(new CourseSession(course, LocalDate.now().plusDays(7), "강의실 B", 5));
    entityManager.flush();
    return other;
  }

  @Test
  void countWaitingAhead_excludesCancelledAhead() {
    LocalDateTime base = LocalDateTime.of(2026, 1, 1, 0, 0, 0);
    Enrollment ahead = waiting(1L, base);
    Enrollment me = waiting(2L, base.plusSeconds(1));
    ahead.cancel();
    enrollmentRepository.saveAndFlush(ahead);

    assertThat(
            enrollmentRepository.countWaitingAhead(session.getId(), me.getCreatedAt(), me.getId()))
        .isEqualTo(0);
  }

  @Test
  void countWaitingAhead_excludesOtherSession() {
    LocalDateTime base = LocalDateTime.of(2026, 1, 1, 0, 0, 0);
    CourseSession other = otherSession();
    enrollmentRepository.saveAndFlush(Enrollment.waiting(other, 1L, base));
    Enrollment me = waiting(2L, base.plusSeconds(1));

    assertThat(
            enrollmentRepository.countWaitingAhead(session.getId(), me.getCreatedAt(), me.getId()))
        .isEqualTo(0);
  }

  @Test
  void findFirstWaiting_returnsEarliestWaiting_skippingOtherStatuses() {
    LocalDateTime base = LocalDateTime.of(2026, 1, 1, 0, 0, 0);
    Enrollment cancelled = waiting(1L, base);
    enrollmentRepository.saveAndFlush(Enrollment.confirmed(session, 2L, base.plusSeconds(1)));
    waiting(4L, base.plusSeconds(3));
    Enrollment earlier = waiting(3L, base.plusSeconds(2));
    cancelled.cancel();
    enrollmentRepository.saveAndFlush(cancelled);
    entityManager.clear();

    Enrollment found =
        enrollmentRepository
            .findFirstWaiting(session.getId())
            .orElseThrow(IllegalStateException::new);

    assertThat(found.getId()).isEqualTo(earlier.getId());
  }

  @Test
  void findFirstWaiting_ignoresEarlierWaitingOfOtherSession() {
    LocalDateTime base = LocalDateTime.of(2026, 1, 1, 0, 0, 0);
    CourseSession other = otherSession();
    enrollmentRepository.saveAndFlush(Enrollment.waiting(other, 1L, base));
    Enrollment mine = waiting(2L, base.plusSeconds(1));
    entityManager.clear();

    Enrollment found =
        enrollmentRepository
            .findFirstWaiting(session.getId())
            .orElseThrow(IllegalStateException::new);

    assertThat(found.getId()).isEqualTo(mine.getId());
  }

  @Test
  void findFirstWaiting_noWaiting_returnsEmpty() {
    enrollmentRepository.saveAndFlush(Enrollment.confirmed(session, 1L, LocalDateTime.now()));

    assertThat(enrollmentRepository.findFirstWaiting(session.getId())).isEmpty();
  }

  @Test
  void existsByStatusIn_respectsStatusSessionAndEmployee() {
    Enrollment enrollment =
        enrollmentRepository.saveAndFlush(Enrollment.confirmed(session, 100L, LocalDateTime.now()));
    Long sessionId = session.getId();

    assertThat(
            enrollmentRepository.existsBySessionIdAndEmployeeIdAndStatusIn(sessionId, 100L, ACTIVE))
        .isTrue();
    assertThat(
            enrollmentRepository.existsBySessionIdAndEmployeeIdAndStatusIn(sessionId, 101L, ACTIVE))
        .isFalse();
    assertThat(
            enrollmentRepository.existsBySessionIdAndEmployeeIdAndStatusIn(
                sessionId + 1000, 100L, ACTIVE))
        .isFalse();

    entityManager
        .getEntityManager()
        .createNativeQuery("UPDATE enrollment SET status = 'CANCELLED' WHERE id = ?1")
        .setParameter(1, enrollment.getId())
        .executeUpdate();
    entityManager.clear();

    assertThat(
            enrollmentRepository.existsBySessionIdAndEmployeeIdAndStatusIn(sessionId, 100L, ACTIVE))
        .isFalse();
  }
}
