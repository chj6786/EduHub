package com.example.eduhub.course.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.corp.common.error.BizException;
import com.example.eduhub.common.config.ClockConfig;
import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionStatus;
import com.example.eduhub.course.domain.CourseStatus;
import com.example.eduhub.course.domain.SessionCapacityIncreasedEvent;
import com.example.eduhub.course.domain.SessionClosedEvent;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

/** 관리자 과정·회차 등록·수정·종료 (FR-03). 로컬 eduhub_test DB에서 돌고 테스트마다 롤백된다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CourseCommandService.class, ClockConfig.class})
@RecordApplicationEvents
class CourseCommandServiceTest {

  private static final LocalDate DAY = LocalDate.now().plusDays(10);

  @Autowired private CourseCommandService service;

  @Autowired private TestEntityManager entityManager;

  @Autowired private ApplicationEvents events;

  @Test
  void createCourse_savesTrimmedValuesAsOpen() {
    CourseDetailResponse created =
        service.createCourse(new CourseRequest("  JPA 기초 ", "개발", "   "));
    flushAndClear();

    Course found = entityManager.find(Course.class, created.getId());
    assertThat(found.getTitle()).isEqualTo("JPA 기초");
    assertThat(found.getDescription()).isNull();
    assertThat(found.getStatus()).isEqualTo(CourseStatus.OPEN);
    assertThat(created.getSessions()).isEmpty();
  }

  @Test
  void updateCourse_changesFields() {
    Course course = persistCourse();

    CourseDetailResponse updated =
        service.updateCourse(course.getId(), new CourseRequest("JPA 심화", "데이터", "설명"));
    flushAndClear();

    Course found = entityManager.find(Course.class, course.getId());
    assertThat(found.getTitle()).isEqualTo("JPA 심화");
    assertThat(found.getCategory()).isEqualTo("데이터");
    assertThat(found.getDescription()).isEqualTo("설명");
    assertThat(updated.getTitle()).isEqualTo("JPA 심화");
  }

  @Test
  void updateCourse_closed_throwsCourseClosed() {
    Course course = persistCourse();
    service.closeCourse(course.getId());

    assertThatThrownBy(
            () -> service.updateCourse(course.getId(), new CourseRequest("x", "개발", null)))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("COURSE_CLOSED");
  }

  @Test
  void updateCourse_unknownId_throwsNotFound() {
    assertThatThrownBy(() -> service.updateCourse(-1L, new CourseRequest("x", "개발", null)))
        .isInstanceOf(BizException.class);
  }

  @Test
  void closeCourse_closesOpenSessionsToo() {
    Course course = persistCourse();
    CourseSession first = persistSession(course, DAY);
    CourseSession second = persistSession(course, DAY.plusDays(7));
    flushAndClear();

    CourseDetailResponse closed = service.closeCourse(course.getId());
    flushAndClear();

    assertThat(closed.getStatus()).isEqualTo(CourseStatus.CLOSED);
    assertThat(closed.getSessions())
        .extracting(SessionResponse::getStatus)
        .containsOnly(CourseSessionStatus.CLOSED);
    assertThat(entityManager.find(CourseSession.class, first.getId()).getStatus())
        .isEqualTo(CourseSessionStatus.CLOSED);
    assertThat(entityManager.find(CourseSession.class, second.getId()).getStatus())
        .isEqualTo(CourseSessionStatus.CLOSED);
  }

  @Test
  void closeCourse_twice_succeeds() {
    Course course = persistCourse();
    service.closeCourse(course.getId());

    assertThat(service.closeCourse(course.getId()).getStatus()).isEqualTo(CourseStatus.CLOSED);
  }

  @Test
  void createSession_savesOpenSession() {
    Course course = persistCourse();

    SessionResponse created =
        service.createSession(course.getId(), new SessionRequest(DAY, " A동 ", 30));
    flushAndClear();

    CourseSession found = entityManager.find(CourseSession.class, created.getId());
    assertThat(found.getPlace()).isEqualTo("A동");
    assertThat(found.getCapacity()).isEqualTo(30);
    assertThat(found.getStatus()).isEqualTo(CourseSessionStatus.OPEN);
    assertThat(found.getCourse().getId()).isEqualTo(course.getId());
  }

  @Test
  void createSession_closedCourse_throwsCourseClosed() {
    Course course = persistCourse();
    service.closeCourse(course.getId());

    assertThatThrownBy(
            () -> service.createSession(course.getId(), new SessionRequest(DAY, "A동", 30)))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("COURSE_CLOSED");
  }

  @Test
  void updateSession_changesFields() {
    CourseSession session = persistSession(persistCourse(), DAY);

    service.updateSession(session.getId(), new SessionRequest(DAY.plusDays(1), "B동", 50));
    flushAndClear();

    CourseSession found = entityManager.find(CourseSession.class, session.getId());
    assertThat(found.getStartDate()).isEqualTo(DAY.plusDays(1));
    assertThat(found.getPlace()).isEqualTo("B동");
    assertThat(found.getCapacity()).isEqualTo(50);
  }

  // D-20: 정원이 늘 때만 이벤트를 발행한다.
  @Test
  void updateSession_capacityIncreased_publishesEvent() {
    CourseSession session = persistSession(persistCourse(), DAY);

    service.updateSession(session.getId(), new SessionRequest(DAY, "A동", 31));

    assertThat(events.stream(SessionCapacityIncreasedEvent.class))
        .extracting(SessionCapacityIncreasedEvent::getSessionId)
        .containsExactly(session.getId());
  }

  @Test
  void updateSession_capacityDecreasedSameOrPlaceOnly_publishesNothing() {
    CourseSession session = persistSession(persistCourse(), DAY);

    service.updateSession(session.getId(), new SessionRequest(DAY, "A동", 20));
    service.updateSession(session.getId(), new SessionRequest(DAY, "A동", 20));
    service.updateSession(session.getId(), new SessionRequest(DAY, "C동", 20));

    assertThat(events.stream(SessionCapacityIncreasedEvent.class).count()).isZero();
  }

  @Test
  void updateSession_closed_throwsSessionClosed() {
    CourseSession session = persistSession(persistCourse(), DAY);
    service.closeSession(session.getId());

    assertThatThrownBy(
            () -> service.updateSession(session.getId(), new SessionRequest(DAY, "B동", 50)))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("SESSION_CLOSED");
  }

  // D-30: 시작일이 오늘인 회차의 시작일 변경은 막고, 시작일을 그대로 둔 장소·정원 변경은 허용한다.
  @Test
  void updateSession_startedSession_startDateLocked() {
    CourseSession session = persistSession(persistCourse(), LocalDate.now());
    flushAndClear();

    assertThatThrownBy(
            () -> service.updateSession(session.getId(), new SessionRequest(DAY, "A동", 30)))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("SESSION_START_DATE_LOCKED");

    SessionResponse ok =
        service.updateSession(session.getId(), new SessionRequest(LocalDate.now(), "B동", 40));
    assertThat(ok.getCapacity()).isEqualTo(40);
  }

  // FR-04, NFR-01: 단일 스레드 테스트라 락 자체는 검증하지 않는다. 동시성 검증은 T8에서 한다.
  @Test
  void updateSession_capacityBelowConfirmed_throwsConflict() {
    CourseSession session = persistSession(persistCourse(), DAY);
    session.increaseConfirmed();
    session.increaseConfirmed();
    flushAndClear();

    assertThatThrownBy(
            () -> service.updateSession(session.getId(), new SessionRequest(DAY, "A동", 1)))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("CAPACITY_BELOW_CONFIRMED");
  }

  // FR-04, NFR-01: 락 자체는 검증하지 않는다(동시성은 T8).
  @Test
  void updateSession_remainingSeatsReflectsConfirmed() {
    CourseSession session = persistSession(persistCourse(), DAY);
    session.increaseConfirmed();
    session.increaseConfirmed();
    flushAndClear();

    SessionResponse updated =
        service.updateSession(session.getId(), new SessionRequest(DAY, "A동", 10));

    assertThat(updated.getCapacity()).isEqualTo(10);
    assertThat(updated.getRemainingSeats()).isEqualTo(8);
  }

  // FR-04, NFR-01: 락 자체는 검증하지 않는다(동시성은 T8).
  @Test
  void closeCourse_remainingSeatsReflectsConfirmed() {
    Course course = persistCourse();
    CourseSession session = persistSession(course, DAY);
    session.increaseConfirmed();
    flushAndClear();

    CourseDetailResponse closed = service.closeCourse(course.getId());

    assertThat(closed.getSessions()).hasSize(1);
    assertThat(closed.getSessions().get(0).getRemainingSeats()).isEqualTo(29);
  }

  // FR-04: id 오름차순으로 잠가도 응답은 시작일 순(같으면 id 순)이어야 한다.
  @Test
  void closeCourse_responseSortedByStartDateThenId() {
    Course course = persistCourse();
    CourseSession late = persistSession(course, DAY.plusDays(14));
    CourseSession sameDayFirst = persistSession(course, DAY);
    CourseSession sameDaySecond = persistSession(course, DAY);
    flushAndClear();

    CourseDetailResponse closed = service.closeCourse(course.getId());

    assertThat(closed.getSessions())
        .extracting(SessionResponse::getId)
        .containsExactly(sameDayFirst.getId(), sameDaySecond.getId(), late.getId());
  }

  // D-23: 실제로 종료된 회차마다 한 번씩 발행한다.
  @Test
  void closeSession_publishesEventOnlyWhenActuallyClosed() {
    CourseSession session = persistSession(persistCourse(), DAY);

    service.closeSession(session.getId());
    service.closeSession(session.getId());

    assertThat(events.stream(SessionClosedEvent.class))
        .extracting(SessionClosedEvent::getSessionId)
        .containsExactly(session.getId());
  }

  @Test
  void closeCourse_publishesEventForEachNewlyClosedSession() {
    Course course = persistCourse();
    CourseSession first = persistSession(course, DAY);
    CourseSession alreadyClosed = persistSession(course, DAY.plusDays(1));
    CourseSession third = persistSession(course, DAY.plusDays(2));
    alreadyClosed.close();
    flushAndClear();

    service.closeCourse(course.getId());

    assertThat(events.stream(SessionClosedEvent.class))
        .extracting(SessionClosedEvent::getSessionId)
        .containsExactly(first.getId(), third.getId());
  }

  @Test
  void closeCourse_twice_publishesNothingSecondTime() {
    Course course = persistCourse();
    persistSession(course, DAY);
    flushAndClear();

    service.closeCourse(course.getId());
    service.closeCourse(course.getId());

    assertThat(events.stream(SessionClosedEvent.class).count()).isEqualTo(1);
  }

  @Test
  void closeSession_unknownId_throwsNotFound() {
    assertThatThrownBy(() -> service.closeSession(-1L)).isInstanceOf(BizException.class);
  }

  private Course persistCourse() {
    return entityManager.persistAndFlush(new Course("JPA 기초", "개발", null));
  }

  private CourseSession persistSession(Course course, LocalDate startDate) {
    return entityManager.persistAndFlush(new CourseSession(course, startDate, "A동", 30));
  }

  private void flushAndClear() {
    entityManager.flush();
    entityManager.clear();
  }
}
