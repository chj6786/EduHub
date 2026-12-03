package com.example.eduhub.course.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.corp.common.error.BizException;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** FR-04 회차 도메인 규칙. DB 없이 검증한다. */
class CourseSessionTest {

  private static final LocalDate TODAY = LocalDate.of(2026, 11, 12);

  private CourseSession session(LocalDate startDate, int capacity) {
    return new CourseSession(new Course("JPA 기초", "개발", "설명"), startDate, "강의실 A", capacity);
  }

  @Test
  void increaseConfirmed_belowCapacity_increases() {
    CourseSession s = session(TODAY.plusDays(1), 2);

    s.increaseConfirmed();

    assertThat(s.getConfirmedCount()).isEqualTo(1);
    assertThat(s.getRemainingSeats()).isEqualTo(1);
  }

  @Test
  void increaseConfirmed_atCapacity_throwsInternalError() {
    CourseSession s = session(TODAY.plusDays(1), 1);
    s.increaseConfirmed();

    assertThatThrownBy(s::increaseConfirmed)
        .isInstanceOf(BizException.class)
        .extracting(x -> ((BizException) x).code().name())
        .isEqualTo("INTERNAL_ERROR");
    assertThat(s.getConfirmedCount()).isEqualTo(1);
  }

  // D-20
  @Test
  void update_capacityIncreased_returnsTrue() {
    CourseSession s = session(TODAY.plusDays(1), 2);

    assertThat(s.update(TODAY.plusDays(1), "강의실 A", 5, TODAY)).isTrue();
  }

  @Test
  void update_capacityDecreasedOrSame_returnsFalse() {
    CourseSession s = session(TODAY.plusDays(1), 5);

    assertThat(s.update(TODAY.plusDays(1), "강의실 A", 3, TODAY)).isFalse();
    assertThat(s.update(TODAY.plusDays(2), "강의실 B", 3, TODAY)).isFalse();
  }

  @Test
  void close_returnsTrueOnlyWhenActuallyClosed() {
    CourseSession s = session(TODAY.plusDays(1), 1);

    assertThat(s.close()).isTrue();
    assertThat(s.close()).isFalse();
  }

  @Test
  void ensureEnrollable_closed_throwsSessionClosed() {
    CourseSession s = session(TODAY.plusDays(1), 1);
    s.close();

    assertThatThrownBy(() -> s.ensureEnrollable(TODAY))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("SESSION_CLOSED");
  }

  @Test
  void ensureEnrollable_startsToday_throwsSessionStarted() {
    CourseSession s = session(TODAY, 1);

    assertThatThrownBy(() -> s.ensureEnrollable(TODAY))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("SESSION_STARTED");
  }

  @Test
  void ensureEnrollable_startedInPast_throwsSessionStarted() {
    CourseSession s = session(TODAY.minusDays(1), 1);

    assertThatThrownBy(() -> s.ensureEnrollable(TODAY))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("SESSION_STARTED");
  }

  @Test
  void ensureEnrollable_startsTomorrow_passes() {
    CourseSession s = session(TODAY.plusDays(1), 1);

    assertThatCode(() -> s.ensureEnrollable(TODAY)).doesNotThrowAnyException();
  }

  @Test
  void update_capacityBelowConfirmed_throws() {
    CourseSession s = session(TODAY.plusDays(1), 3);
    s.increaseConfirmed();
    s.increaseConfirmed();

    assertThatThrownBy(() -> s.update(TODAY.plusDays(2), "강의실 B", 1, TODAY))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("CAPACITY_BELOW_CONFIRMED");
    assertThat(s.getCapacity()).isEqualTo(3);
  }

  @Test
  void update_capacityEqualToConfirmed_allowed() {
    CourseSession s = session(TODAY.plusDays(1), 3);
    s.increaseConfirmed();
    s.increaseConfirmed();

    s.update(TODAY.plusDays(2), "강의실 B", 2, TODAY);

    assertThat(s.getCapacity()).isEqualTo(2);
    assertThat(s.getRemainingSeats()).isEqualTo(0);
  }

  @Test
  void hasSeat_reflectsCapacity() {
    CourseSession s = session(TODAY.plusDays(1), 1);
    assertThat(s.hasSeat()).isTrue();

    s.increaseConfirmed();

    assertThat(s.hasSeat()).isFalse();
  }

  @Test
  void decreaseConfirmed_decreases() {
    CourseSession s = session(TODAY.plusDays(1), 2);
    s.increaseConfirmed();

    s.decreaseConfirmed();

    assertThat(s.getConfirmedCount()).isEqualTo(0);
  }

  @Test
  void decreaseConfirmed_atZero_throwsInternalError() {
    CourseSession s = session(TODAY.plusDays(1), 2);

    assertThatThrownBy(s::decreaseConfirmed)
        .isInstanceOf(BizException.class)
        .extracting(x -> ((BizException) x).code().name())
        .isEqualTo("INTERNAL_ERROR");
    assertThat(s.getConfirmedCount()).isEqualTo(0);
  }

  @Test
  void ensureCancellable_closed_throwsSessionClosed() {
    CourseSession s = session(TODAY.plusDays(1), 1);
    s.close();

    assertThatThrownBy(() -> s.ensureCancellable(TODAY))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("SESSION_CLOSED");
  }

  @Test
  void ensureCancellable_startsToday_throwsSessionStarted() {
    CourseSession s = session(TODAY, 1);

    assertThatThrownBy(() -> s.ensureCancellable(TODAY))
        .isInstanceOf(BizException.class)
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("SESSION_STARTED");
  }

  @Test
  void ensureCancellable_startsTomorrow_passes() {
    CourseSession s = session(TODAY.plusDays(1), 1);

    assertThatCode(() -> s.ensureCancellable(TODAY)).doesNotThrowAnyException();
  }

  @Test
  void getRemainingSeats_isCapacityMinusConfirmed() {
    CourseSession s = session(TODAY.plusDays(1), 5);
    s.increaseConfirmed();
    s.increaseConfirmed();

    assertThat(s.getRemainingSeats()).isEqualTo(3);
  }

  // D-30: 이미 시작한 회차(시작일 <= 오늘)의 시작일은 바꿀 수 없다.
  @Test
  void update_startedSessionStartDateChange_throwsLocked() {
    for (LocalDate start : new LocalDate[] {TODAY, TODAY.minusDays(3)}) {
      CourseSession s = session(start, 3);

      assertThatThrownBy(() -> s.update(TODAY.plusDays(5), "강의실 B", 4, TODAY))
          .isInstanceOf(BizException.class)
          .extracting(e -> ((BizException) e).code().name())
          .isEqualTo("SESSION_START_DATE_LOCKED");
      assertThat(s.getStartDate()).isEqualTo(start);
      assertThat(s.getPlace()).isEqualTo("강의실 A");
      assertThat(s.getCapacity()).isEqualTo(3);
    }
  }

  @Test
  void update_startedSessionSameStartDate_placeAndCapacityAllowed() {
    CourseSession s = session(TODAY, 3);

    assertThat(s.update(TODAY, "강의실 B", 4, TODAY)).isTrue();

    assertThat(s.getPlace()).isEqualTo("강의실 B");
    assertThat(s.getCapacity()).isEqualTo(4);
  }

  @Test
  void update_futureSessionStartDateChange_allowed() {
    CourseSession s = session(TODAY.plusDays(1), 3);

    s.update(TODAY.plusDays(9), "강의실 A", 3, TODAY);

    assertThat(s.getStartDate()).isEqualTo(TODAY.plusDays(9));
  }

  // 검사 순서: SESSION_CLOSED -> SESSION_START_DATE_LOCKED -> CAPACITY_BELOW_CONFIRMED
  @Test
  void update_checkOrder_closedThenLockedThenCapacity() {
    CourseSession s = session(TODAY, 3);
    s.increaseConfirmed();
    s.increaseConfirmed();

    assertThatThrownBy(() -> s.update(TODAY.plusDays(5), "강의실 A", 1, TODAY))
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("SESSION_START_DATE_LOCKED");

    s.close();
    assertThatThrownBy(() -> s.update(TODAY.plusDays(5), "강의실 A", 1, TODAY))
        .extracting(e -> ((BizException) e).code().name())
        .isEqualTo("SESSION_CLOSED");
  }
}
