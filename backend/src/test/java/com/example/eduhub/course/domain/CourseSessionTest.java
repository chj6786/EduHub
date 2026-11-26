package com.example.eduhub.course.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.eduhub.common.error.ConflictException;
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
  void increaseConfirmed_atCapacity_throwsIllegalState() {
    CourseSession s = session(TODAY.plusDays(1), 1);
    s.increaseConfirmed();

    assertThatThrownBy(s::increaseConfirmed).isInstanceOf(IllegalStateException.class);
    assertThat(s.getConfirmedCount()).isEqualTo(1);
  }

  // D-20
  @Test
  void update_capacityIncreased_returnsTrue() {
    CourseSession s = session(TODAY.plusDays(1), 2);

    assertThat(s.update(TODAY.plusDays(1), "강의실 A", 5)).isTrue();
  }

  @Test
  void update_capacityDecreasedOrSame_returnsFalse() {
    CourseSession s = session(TODAY.plusDays(1), 5);

    assertThat(s.update(TODAY.plusDays(1), "강의실 A", 3)).isFalse();
    assertThat(s.update(TODAY.plusDays(2), "강의실 B", 3)).isFalse();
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
        .isInstanceOf(ConflictException.class)
        .extracting("code")
        .isEqualTo("SESSION_CLOSED");
  }

  @Test
  void ensureEnrollable_startsToday_throwsSessionStarted() {
    CourseSession s = session(TODAY, 1);

    assertThatThrownBy(() -> s.ensureEnrollable(TODAY))
        .isInstanceOf(ConflictException.class)
        .extracting("code")
        .isEqualTo("SESSION_STARTED");
  }

  @Test
  void ensureEnrollable_startedInPast_throwsSessionStarted() {
    CourseSession s = session(TODAY.minusDays(1), 1);

    assertThatThrownBy(() -> s.ensureEnrollable(TODAY))
        .isInstanceOf(ConflictException.class)
        .extracting("code")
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

    assertThatThrownBy(() -> s.update(TODAY.plusDays(2), "강의실 B", 1))
        .isInstanceOf(ConflictException.class)
        .extracting("code")
        .isEqualTo("CAPACITY_BELOW_CONFIRMED");
    assertThat(s.getCapacity()).isEqualTo(3);
  }

  @Test
  void update_capacityEqualToConfirmed_allowed() {
    CourseSession s = session(TODAY.plusDays(1), 3);
    s.increaseConfirmed();
    s.increaseConfirmed();

    s.update(TODAY.plusDays(2), "강의실 B", 2);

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
  void decreaseConfirmed_atZero_throwsIllegalState() {
    CourseSession s = session(TODAY.plusDays(1), 2);

    assertThatThrownBy(s::decreaseConfirmed).isInstanceOf(IllegalStateException.class);
    assertThat(s.getConfirmedCount()).isEqualTo(0);
  }

  @Test
  void ensureCancellable_closed_throwsSessionClosed() {
    CourseSession s = session(TODAY.plusDays(1), 1);
    s.close();

    assertThatThrownBy(() -> s.ensureCancellable(TODAY))
        .isInstanceOf(ConflictException.class)
        .extracting("code")
        .isEqualTo("SESSION_CLOSED");
  }

  @Test
  void ensureCancellable_startsToday_throwsSessionStarted() {
    CourseSession s = session(TODAY, 1);

    assertThatThrownBy(() -> s.ensureCancellable(TODAY))
        .isInstanceOf(ConflictException.class)
        .extracting("code")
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
}
