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
    Enrollment saved = enrollmentRepository.save(new Enrollment(session, 100L, createdAt));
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
    enrollmentRepository.saveAndFlush(new Enrollment(session, 100L, LocalDateTime.now()));

    assertThatThrownBy(
            () ->
                enrollmentRepository.saveAndFlush(
                    new Enrollment(session, 100L, LocalDateTime.now())))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasStackTraceContaining("ux_enrollment_session_employee_active");
  }

  @Test
  void reEnrollAfterCancelled_isAllowed() {
    Enrollment first =
        enrollmentRepository.saveAndFlush(new Enrollment(session, 100L, LocalDateTime.now()));
    entityManager
        .getEntityManager()
        .createNativeQuery("UPDATE enrollment SET status = 'CANCELLED' WHERE id = ?1")
        .setParameter(1, first.getId())
        .executeUpdate();
    entityManager.clear();

    Enrollment again =
        enrollmentRepository.saveAndFlush(new Enrollment(session, 100L, LocalDateTime.now()));

    assertThat(again.getId()).isNotEqualTo(first.getId());
  }

  @Test
  void existsByStatusIn_respectsStatusSessionAndEmployee() {
    Enrollment enrollment =
        enrollmentRepository.saveAndFlush(new Enrollment(session, 100L, LocalDateTime.now()));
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
