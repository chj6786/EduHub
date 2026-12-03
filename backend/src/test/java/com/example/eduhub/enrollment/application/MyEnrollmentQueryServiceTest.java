package com.example.eduhub.enrollment.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionStatus;
import com.example.eduhub.enrollment.domain.Enrollment;
import com.example.eduhub.enrollment.domain.EnrollmentRepository;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;

/** 내 신청 내역 조회 서비스(FR-07, D-16, D-17). 각 테스트는 롤백된다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(MyEnrollmentQueryService.class)
class MyEnrollmentQueryServiceTest {

  private static final LocalDateTime BASE = LocalDateTime.of(2026, 1, 1, 0, 0, 0);
  private static final Long ME = 100L;

  @Autowired private MyEnrollmentQueryService service;

  @Autowired private EnrollmentRepository enrollmentRepository;

  @Autowired private TestEntityManager entityManager;

  private CourseSession newSession(String title, LocalDate startDate, String place) {
    Course course = entityManager.persist(new Course(title, "개발", "설명"));
    CourseSession created = entityManager.persist(new CourseSession(course, startDate, place, 5));
    entityManager.flush();
    return created;
  }

  @Test
  void convertsRowToResponse() {
    CourseSession session = newSession("JPA 기초", LocalDate.of(2026, 3, 10), "강의실 A");
    enrollmentRepository.saveAndFlush(Enrollment.waiting(session, 1L, BASE));
    Enrollment mine =
        enrollmentRepository.saveAndFlush(Enrollment.waiting(session, ME, BASE.plusSeconds(1)));

    List<MyEnrollmentResponse> result = service.find(ME, null);

    assertThat(result).hasSize(1);
    MyEnrollmentResponse response = result.get(0);
    assertThat(response.getEnrollmentId()).isEqualTo(mine.getId());
    assertThat(response.getSessionId()).isEqualTo(session.getId());
    assertThat(response.getCourseId()).isEqualTo(session.getCourse().getId());
    assertThat(response.getSessionStatus()).isEqualTo(CourseSessionStatus.OPEN);
    assertThat(response.getCourseTitle()).isEqualTo("JPA 기초");
    assertThat(response.getSessionStartDate()).isEqualTo(LocalDate.of(2026, 3, 10));
    assertThat(response.getSessionPlace()).isEqualTo("강의실 A");
    assertThat(response.getStatus()).isEqualTo(EnrollmentStatus.WAITING);
    assertThat(response.getWaitingNumber()).isEqualTo(Integer.valueOf(2));
    assertThat(response.getEnrolledAt()).isEqualTo(BASE.plusSeconds(1));
  }

  @Test
  void passesStatusFilter_nullMeansAll() {
    CourseSession s1 = newSession("과정1", LocalDate.of(2026, 3, 10), "A");
    CourseSession s2 = newSession("과정2", LocalDate.of(2026, 4, 1), "B");
    enrollmentRepository.saveAndFlush(Enrollment.confirmed(s1, ME, BASE));
    Enrollment waiting =
        enrollmentRepository.saveAndFlush(Enrollment.waiting(s2, ME, BASE.plusSeconds(1)));

    List<MyEnrollmentResponse> all = service.find(ME, null);
    List<MyEnrollmentResponse> waitingOnly = service.find(ME, EnrollmentStatus.WAITING);

    assertThat(all).hasSize(2);
    assertThat(waitingOnly).hasSize(1);
    assertThat(waitingOnly.get(0).getEnrollmentId()).isEqualTo(waiting.getId());
    assertThat(all.get(1).getStatus()).isEqualTo(EnrollmentStatus.CONFIRMED);
    assertThat(all.get(1).getWaitingNumber()).isNull();
  }
}
