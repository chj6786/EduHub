package com.example.eduhub.enrollment.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.eduhub.common.config.ClockConfig;
import com.example.eduhub.course.application.CourseCommandService;
import com.example.eduhub.course.application.SessionRequest;
import com.example.eduhub.course.application.SessionResponse;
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

/** 정원 증가 시 대기자 자동 승급 (FR-06, D-20, D-21). 관리자 수정 → 이벤트 → 승급을 한 트랜잭션으로 검증한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
  CourseCommandService.class,
  WaitlistPromotionListener.class,
  WaitlistPromotion.class,
  ClockConfig.class
})
class WaitlistPromotionListenerTest {

  private static final LocalDate DAY = LocalDate.now().plusDays(10);
  private static final LocalDateTime BASE = LocalDateTime.of(2026, 6, 1, 9, 0);

  @Autowired private CourseCommandService service;

  @Autowired private TestEntityManager entityManager;

  @Test
  void capacityIncrease_promotesAllWaiting() {
    CourseSession session = persistSession(2, 2, 3);

    SessionResponse response =
        service.updateSession(session.getId(), new SessionRequest(DAY, "A동", 5));
    flushAndClear();

    assertThat(response.getRemainingSeats()).isEqualTo(0);
    assertThat(confirmedCount(session)).isEqualTo(5);
    assertThat(countByStatus(session, EnrollmentStatus.CONFIRMED)).isEqualTo(5);
    assertThat(countByStatus(session, EnrollmentStatus.WAITING)).isZero();
  }

  @Test
  void capacityIncrease_fewerWaitingThanSeats_promotesOnlyWaiting() {
    CourseSession session = persistSession(2, 2, 1);

    SessionResponse response =
        service.updateSession(session.getId(), new SessionRequest(DAY, "A동", 5));
    flushAndClear();

    assertThat(response.getRemainingSeats()).isEqualTo(2);
    assertThat(confirmedCount(session)).isEqualTo(3);
    assertThat(countByStatus(session, EnrollmentStatus.WAITING)).isZero();
  }

  // 빈자리가 없어 이 테스트만으로는 잘못된 발행을 잡지 못한다. 미발행은 CourseCommandServiceTest가 보장한다.
  @Test
  void capacityDecreaseOrPlaceOnly_promotesNobody() {
    CourseSession session = persistSession(3, 2, 2);

    service.updateSession(session.getId(), new SessionRequest(DAY, "A동", 2));
    service.updateSession(session.getId(), new SessionRequest(DAY, "B동", 2));
    flushAndClear();

    assertThat(confirmedCount(session)).isEqualTo(2);
    assertThat(countByStatus(session, EnrollmentStatus.WAITING)).isEqualTo(2);
  }

  /** 회차를 capacity로 만들고 확정·대기 신청을 채운다. 확정 수는 capacity 이하여야 한다. */
  private CourseSession persistSession(int capacity, int confirmed, int waiting) {
    Course course = entityManager.persistAndFlush(new Course("JPA 기초", "개발", null));
    CourseSession session =
        entityManager.persistAndFlush(new CourseSession(course, DAY, "A동", capacity));
    long employeeId = 1000L;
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
