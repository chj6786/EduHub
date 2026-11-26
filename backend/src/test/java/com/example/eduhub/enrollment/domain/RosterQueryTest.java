package com.example.eduhub.enrollment.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.eduhub.auth.domain.Employee;
import com.example.eduhub.auth.domain.EmployeeRole;
import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseSession;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import javax.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.TestPropertySource;

/** 회차 명단 쿼리와 수료 대상 조회 (FR-08, D-15, D-27, NFR-02). 각 테스트는 롤백된다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class RosterQueryTest {

  private static final LocalDateTime BASE = LocalDateTime.of(2026, 1, 1, 0, 0, 0);

  @Autowired private EnrollmentRepository enrollmentRepository;

  @Autowired private TestEntityManager entityManager;

  @Autowired private EntityManagerFactory entityManagerFactory;

  private CourseSession session;

  @BeforeEach
  void setUp() {
    session = newSession("JPA 기초");
  }

  private CourseSession newSession(String title) {
    Course course = entityManager.persist(new Course(title, "개발", "설명"));
    CourseSession created =
        entityManager.persist(new CourseSession(course, LocalDate.of(2026, 3, 10), "강의실 A", 5));
    entityManager.flush();
    return created;
  }

  private Employee employee(String no, String name) {
    Employee e = entityManager.persist(new Employee(no, name, "hash", EmployeeRole.EMPLOYEE));
    entityManager.flush();
    return e;
  }

  private Enrollment confirmed(CourseSession target, Long employeeId, LocalDateTime createdAt) {
    return enrollmentRepository.saveAndFlush(Enrollment.confirmed(target, employeeId, createdAt));
  }

  private Enrollment waiting(CourseSession target, Long employeeId, LocalDateTime createdAt) {
    return enrollmentRepository.saveAndFlush(Enrollment.waiting(target, employeeId, createdAt));
  }

  private Enrollment cancelled(CourseSession target, Long employeeId, LocalDateTime createdAt) {
    Enrollment e = confirmed(target, employeeId, createdAt);
    e.cancel();
    return enrollmentRepository.saveAndFlush(e);
  }

  private Enrollment completed(CourseSession target, Long employeeId, LocalDateTime createdAt) {
    Enrollment e = confirmed(target, employeeId, createdAt);
    e.complete();
    return enrollmentRepository.saveAndFlush(e);
  }

  @Test
  void roster_excludesCancelledAndOtherSessions() {
    CourseSession other = newSession("다른 과정");
    Enrollment keep = confirmed(session, 1L, BASE);
    cancelled(session, 2L, BASE.plusSeconds(1));
    confirmed(other, 3L, BASE.plusSeconds(2));

    List<RosterRow> rows = enrollmentRepository.findRoster(session.getId());

    assertThat(rows).extracting(RosterRow::getEnrollmentId).containsExactly(keep.getId());
  }

  @Test
  void roster_confirmedAndCompletedFirstByCreatedAt_thenWaitingWithNumbers() {
    Enrollment w1 = waiting(session, 1L, BASE);
    Enrollment c1 = confirmed(session, 2L, BASE.plusSeconds(3));
    Enrollment done = completed(session, 3L, BASE.plusSeconds(1));
    Enrollment w2 = waiting(session, 4L, BASE.plusSeconds(2));

    List<RosterRow> rows = enrollmentRepository.findRoster(session.getId());

    assertThat(rows)
        .extracting(RosterRow::getEnrollmentId)
        .containsExactly(done.getId(), c1.getId(), w1.getId(), w2.getId());
    assertThat(rows)
        .extracting(RosterRow::getStatus)
        .containsExactly("COMPLETED", "CONFIRMED", "WAITING", "WAITING");
    assertThat(rows).extracting(RosterRow::getWaitingNumber).containsExactly(null, null, 1L, 2L);
  }

  @Test
  void roster_waitingNumberIgnoresCancelledAndOtherSessionWaiting() {
    CourseSession other = newSession("다른 과정");
    waiting(other, 9L, BASE);
    Enrollment gone = waiting(session, 1L, BASE.plusSeconds(1));
    gone.cancel();
    enrollmentRepository.saveAndFlush(gone);
    Enrollment me = waiting(session, 2L, BASE.plusSeconds(2));

    List<RosterRow> rows = enrollmentRepository.findRoster(session.getId());

    assertThat(rows).hasSize(1);
    assertThat(rows.get(0).getEnrollmentId()).isEqualTo(me.getId());
    assertThat(rows.get(0).getWaitingNumber()).isEqualTo(1L);
  }

  /** 같은 createdAt이면 id 순으로 순번과 정렬이 정해진다 (D-15). */
  @Test
  void roster_sameCreatedAtWaiting_ordersAndNumbersById() {
    Enrollment first = waiting(session, 1L, BASE);
    Enrollment second = waiting(session, 2L, BASE);

    List<RosterRow> rows = enrollmentRepository.findRoster(session.getId());

    assertThat(rows)
        .extracting(RosterRow::getEnrollmentId)
        .containsExactly(first.getId(), second.getId());
    assertThat(rows).extracting(RosterRow::getWaitingNumber).containsExactly(1L, 2L);
  }

  @Test
  void roster_joinsEmployeeNoAndName_nullWhenEmployeeMissing() {
    Employee emp = employee("E-ROSTER-1", "홍길동");
    Enrollment known = confirmed(session, emp.getId(), BASE);
    Enrollment unknown = confirmed(session, 987654321L, BASE.plusSeconds(1));

    List<RosterRow> rows = enrollmentRepository.findRoster(session.getId());

    assertThat(rows)
        .extracting(RosterRow::getEnrollmentId)
        .containsExactly(known.getId(), unknown.getId());
    assertThat(rows.get(0).getEmployeeId()).isEqualTo(emp.getId());
    assertThat(rows.get(0).getEmployeeNo()).isEqualTo("E-ROSTER-1");
    assertThat(rows.get(0).getName()).isEqualTo("홍길동");
    assertThat(rows.get(0).getEnrolledAt()).isEqualTo(BASE);
    assertThat(rows.get(1).getEmployeeId()).isEqualTo(987654321L);
    assertThat(rows.get(1).getEmployeeNo()).isNull();
    assertThat(rows.get(1).getName()).isNull();
  }

  @Test
  void roster_executesSingleSql() {
    Employee emp = employee("E-ROSTER-2", "김철수");
    confirmed(session, emp.getId(), BASE);
    waiting(session, 2L, BASE.plusSeconds(1));
    entityManager.flush();
    entityManager.clear();
    Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    statistics.clear();

    List<RosterRow> rows = enrollmentRepository.findRoster(session.getId());
    for (RosterRow row : rows) {
      row.getEnrollmentId();
      row.getEmployeeId();
      row.getEmployeeNo();
      row.getName();
      row.getStatus();
      row.getWaitingNumber();
      row.getEnrolledAt();
    }

    assertThat(rows).hasSize(2);
    assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
  }

  @Test
  void findForCompletion_returnsRequestedEmployeesActiveEnrollmentsOnly() {
    CourseSession other = newSession("다른 과정");
    Enrollment c = confirmed(session, 1L, BASE);
    Enrollment w = waiting(session, 2L, BASE.plusSeconds(1));
    Enrollment done = completed(session, 3L, BASE.plusSeconds(2));
    confirmed(session, 4L, BASE.plusSeconds(3));
    confirmed(other, 1L, BASE.plusSeconds(4));
    cancelled(session, 5L, BASE.plusSeconds(5));

    List<Enrollment> found =
        enrollmentRepository.findForCompletion(session.getId(), Arrays.asList(1L, 2L, 3L, 5L));

    assertThat(found)
        .extracting(Enrollment::getId)
        .containsExactlyInAnyOrder(c.getId(), w.getId(), done.getId());
  }

  /** 같은 직원이 취소 이력과 유효 신청을 함께 가지면 유효한 것만 나온다. */
  @Test
  void findForCompletion_skipsCancelledHistoryOfSameEmployee() {
    cancelled(session, 1L, BASE);
    Enrollment active = confirmed(session, 1L, BASE.plusSeconds(1));

    List<Enrollment> found =
        enrollmentRepository.findForCompletion(session.getId(), Arrays.asList(1L));

    assertThat(found).extracting(Enrollment::getId).containsExactly(active.getId());
  }
}
