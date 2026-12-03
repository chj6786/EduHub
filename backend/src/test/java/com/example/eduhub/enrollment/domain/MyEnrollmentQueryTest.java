package com.example.eduhub.enrollment.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseSession;
import java.time.LocalDate;
import java.time.LocalDateTime;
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
import org.springframework.test.util.ReflectionTestUtils;

/** 내 신청 내역 쿼리(FR-07, D-15, D-16, NFR-02). 각 테스트는 롤백된다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class MyEnrollmentQueryTest {

  private static final LocalDateTime BASE = LocalDateTime.of(2026, 1, 1, 0, 0, 0);
  private static final Long ME = 100L;

  @Autowired private EnrollmentRepository enrollmentRepository;

  @Autowired private TestEntityManager entityManager;

  @Autowired private EntityManagerFactory entityManagerFactory;

  private CourseSession session;

  @BeforeEach
  void setUp() {
    session = newSession("JPA 기초", LocalDate.of(2026, 3, 10), "강의실 A");
  }

  private CourseSession newSession(String title, LocalDate startDate, String place) {
    Course course = entityManager.persist(new Course(title, "개발", "설명"));
    CourseSession created = entityManager.persist(new CourseSession(course, startDate, place, 5));
    entityManager.flush();
    return created;
  }

  private Enrollment confirmed(CourseSession target, Long employeeId, LocalDateTime createdAt) {
    return enrollmentRepository.saveAndFlush(Enrollment.confirmed(target, employeeId, createdAt));
  }

  private Enrollment waiting(CourseSession target, Long employeeId, LocalDateTime createdAt) {
    return enrollmentRepository.saveAndFlush(Enrollment.waiting(target, employeeId, createdAt));
  }

  private MyEnrollmentRow rowOf(List<MyEnrollmentRow> rows, Long enrollmentId) {
    for (MyEnrollmentRow row : rows) {
      if (row.getEnrollmentId().equals(enrollmentId)) {
        return row;
      }
    }
    throw new IllegalStateException("row not found: " + enrollmentId);
  }

  @Test
  void returnsOnlyMine() {
    Enrollment mine = confirmed(session, ME, BASE);
    confirmed(session, 200L, BASE.plusSeconds(1));
    waiting(session, 300L, BASE.plusSeconds(2));

    List<MyEnrollmentRow> rows = enrollmentRepository.findMyEnrollments(ME, null);

    assertThat(rows).hasSize(1);
    assertThat(rows.get(0).getEnrollmentId()).isEqualTo(mine.getId());
  }

  @Test
  void statusFilter_waitingOnly_andNullMeansAll() {
    CourseSession other = newSession("다른 과정", LocalDate.of(2026, 4, 1), "강의실 B");
    confirmed(session, ME, BASE);
    Enrollment waiting = waiting(other, ME, BASE.plusSeconds(1));

    List<MyEnrollmentRow> waitingOnly = enrollmentRepository.findMyEnrollments(ME, "WAITING");
    List<MyEnrollmentRow> all = enrollmentRepository.findMyEnrollments(ME, null);

    assertThat(waitingOnly).hasSize(1);
    assertThat(waitingOnly.get(0).getEnrollmentId()).isEqualTo(waiting.getId());
    assertThat(waitingOnly.get(0).getStatus()).isEqualTo("WAITING");
    assertThat(all).hasSize(2);
  }

  @Test
  void ordersByCreatedAtDescThenIdDesc() {
    CourseSession s2 = newSession("과정2", LocalDate.of(2026, 4, 1), "B");
    CourseSession s3 = newSession("과정3", LocalDate.of(2026, 5, 1), "C");
    Enrollment oldest = confirmed(session, ME, BASE);
    Enrollment sameA = confirmed(s2, ME, BASE.plusDays(1));
    Enrollment sameB = confirmed(s3, ME, BASE.plusDays(1));

    List<MyEnrollmentRow> rows = enrollmentRepository.findMyEnrollments(ME, null);

    assertThat(rows)
        .extracting(MyEnrollmentRow::getEnrollmentId)
        .containsExactly(sameB.getId(), sameA.getId(), oldest.getId());
  }

  /** 순번은 Long(bigint)으로 받는다. projection 타입 변환(java.sql.Date→LocalDate 등)의 회귀 방어선이다. */
  @Test
  void waitingNumber_countsPositionAmongWaiting_andUpdatesOnCancel() {
    Enrollment a = waiting(session, 1L, BASE);
    Enrollment me = waiting(session, ME, BASE.plusSeconds(1));
    waiting(session, 2L, BASE.plusSeconds(2));

    List<MyEnrollmentRow> before = enrollmentRepository.findMyEnrollments(ME, null);
    assertThat(rowOf(before, me.getId()).getWaitingNumber()).isEqualTo(2L);

    a.cancel();
    enrollmentRepository.saveAndFlush(a);

    List<MyEnrollmentRow> after = enrollmentRepository.findMyEnrollments(ME, null);
    assertThat(rowOf(after, me.getId()).getWaitingNumber()).isEqualTo(1L);
  }

  @Test
  void waitingNumber_sameCreatedAt_ordersById() {
    waiting(session, 1L, BASE);
    Enrollment me = waiting(session, ME, BASE);
    Enrollment after = waiting(session, 2L, BASE);

    List<MyEnrollmentRow> rows = enrollmentRepository.findMyEnrollments(ME, null);
    assertThat(rowOf(rows, me.getId()).getWaitingNumber()).isEqualTo(2L);

    List<MyEnrollmentRow> afterRows = enrollmentRepository.findMyEnrollments(2L, null);
    assertThat(rowOf(afterRows, after.getId()).getWaitingNumber()).isEqualTo(3L);
  }

  @Test
  void waitingNumber_ignoresOtherSessionWaiting() {
    CourseSession other = newSession("다른 과정", LocalDate.of(2026, 4, 1), "B");
    waiting(other, 1L, BASE);
    waiting(other, 2L, BASE.plusSeconds(1));
    Enrollment me = waiting(session, ME, BASE.plusSeconds(2));

    List<MyEnrollmentRow> rows = enrollmentRepository.findMyEnrollments(ME, null);

    assertThat(rowOf(rows, me.getId()).getWaitingNumber()).isEqualTo(1L);
  }

  @Test
  void waitingNumber_isNullForConfirmed_evenWhenOthersWaitInSameSession() {
    waiting(session, 1L, BASE);
    Enrollment mine = confirmed(session, ME, BASE.plusSeconds(1));

    List<MyEnrollmentRow> rows = enrollmentRepository.findMyEnrollments(ME, null);

    assertThat(rowOf(rows, mine.getId()).getWaitingNumber()).isNull();
  }

  @Test
  void includesCancelledAndCompleted_withNullWaitingNumber_andFiltersByCancelled() {
    CourseSession s2 = newSession("과정2", LocalDate.of(2026, 4, 1), "B");
    CourseSession s3 = newSession("과정3", LocalDate.of(2026, 5, 1), "C");
    waiting(session, 1L, BASE);
    Enrollment cancelled = confirmed(session, ME, BASE.plusSeconds(1));
    cancelled.cancel();
    enrollmentRepository.saveAndFlush(cancelled);
    Enrollment completed = confirmed(s2, ME, BASE.plusSeconds(2));
    ReflectionTestUtils.setField(completed, "status", EnrollmentStatus.COMPLETED);
    enrollmentRepository.saveAndFlush(completed);
    confirmed(s3, ME, BASE.plusSeconds(3));

    List<MyEnrollmentRow> all = enrollmentRepository.findMyEnrollments(ME, null);
    List<MyEnrollmentRow> onlyCancelled = enrollmentRepository.findMyEnrollments(ME, "CANCELLED");

    assertThat(all).hasSize(3);
    MyEnrollmentRow cancelledRow = rowOf(all, cancelled.getId());
    MyEnrollmentRow completedRow = rowOf(all, completed.getId());
    assertThat(cancelledRow.getStatus()).isEqualTo("CANCELLED");
    assertThat(cancelledRow.getWaitingNumber()).isNull();
    assertThat(completedRow.getStatus()).isEqualTo("COMPLETED");
    assertThat(completedRow.getWaitingNumber()).isNull();
    assertThat(onlyCancelled).hasSize(1);
    assertThat(onlyCancelled.get(0).getEnrollmentId()).isEqualTo(cancelled.getId());
  }

  /** projection 타입 변환(java.sql.Date→LocalDate 등)의 회귀 방어선이다. */
  @Test
  void returnsCourseAndSessionFields() {
    Enrollment mine = confirmed(session, ME, BASE);

    MyEnrollmentRow row = enrollmentRepository.findMyEnrollments(ME, null).get(0);

    assertThat(row.getEnrollmentId()).isEqualTo(mine.getId());
    assertThat(row.getSessionId()).isEqualTo(session.getId());
    assertThat(row.getCourseId()).isEqualTo(session.getCourse().getId());
    assertThat(row.getSessionStatus()).isEqualTo("OPEN");
    assertThat(row.getCourseTitle()).isEqualTo("JPA 기초");
    assertThat(row.getSessionStartDate()).isEqualTo(LocalDate.of(2026, 3, 10));
    assertThat(row.getSessionPlace()).isEqualTo("강의실 A");
    assertThat(row.getStatus()).isEqualTo("CONFIRMED");
    assertThat(row.getEnrolledAt()).isEqualTo(BASE);
  }

  /** 종료(close)한 회차는 sessionStatus가 CLOSED로 나온다 (D-35). */
  @Test
  void returnsClosedSessionStatus() {
    CourseSession closing = newSession("종료 과정", LocalDate.of(2026, 2, 1), "C");
    Enrollment mine = confirmed(closing, ME, BASE);
    closing.close();
    entityManager.flush();

    MyEnrollmentRow row = rowOf(enrollmentRepository.findMyEnrollments(ME, null), mine.getId());

    assertThat(row.getSessionStatus()).isEqualTo("CLOSED");
    assertThat(row.getCourseId()).isEqualTo(closing.getCourse().getId());
  }

  @Test
  void executesSingleSql_evenWhenReadingAllFields() {
    CourseSession other = newSession("다른 과정", LocalDate.of(2026, 4, 1), "B");
    waiting(session, 1L, BASE);
    waiting(session, ME, BASE.plusSeconds(1));
    confirmed(other, ME, BASE.plusSeconds(2));
    entityManager.flush();
    entityManager.clear();
    Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
    statistics.clear();

    List<MyEnrollmentRow> rows = enrollmentRepository.findMyEnrollments(ME, null);
    for (MyEnrollmentRow row : rows) {
      row.getEnrollmentId();
      row.getSessionId();
      row.getCourseId();
      row.getSessionStatus();
      row.getCourseTitle();
      row.getSessionStartDate();
      row.getSessionPlace();
      row.getStatus();
      row.getWaitingNumber();
      row.getEnrolledAt();
    }

    assertThat(rows).hasSize(2);
    assertThat(statistics.getPrepareStatementCount()).isEqualTo(1);
  }
}
