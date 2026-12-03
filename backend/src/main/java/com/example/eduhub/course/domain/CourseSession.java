package com.example.eduhub.course.domain;

import com.example.corp.common.error.BizException;
import com.example.eduhub.common.error.GeneralErrorCode;
import java.time.LocalDate;
import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.Table;

/** 과정의 회차: 일정, 장소, 정원 (FR-02, FR-03). 상태는 setter 없이 close() 같은 메서드로만 바꾼다. */
@Entity
@Table(name = "course_session")
public class CourseSession {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "course_id", nullable = false)
  private Course course;

  @Column(name = "start_date", nullable = false)
  private LocalDate startDate;

  @Column(nullable = false, length = 200)
  private String place;

  @Column(nullable = false)
  private int capacity;

  /** 확정 인원. CONFIRMED + COMPLETED 행 수와 같아야 한다. 수료 처리는 바꾸지 않는다 (D-26, NFR-01). */
  @Column(name = "confirmed_count", nullable = false)
  private int confirmedCount;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private CourseSessionStatus status;

  protected CourseSession() {}

  public CourseSession(Course course, LocalDate startDate, String place, int capacity) {
    this.course = course;
    this.startDate = startDate;
    this.place = place;
    this.capacity = capacity;
    this.status = CourseSessionStatus.OPEN;
  }

  /**
   * 일정·장소·정원을 바꾼다. 종료된 회차는 바꿀 수 없고, 이미 시작한 회차(시작일 ≤ 오늘)의 시작일은 바꿀 수 없으며, 정원은 확정 인원보다 작게 줄일 수 없다
   * (FR-03, FR-04, D-30). 검사 순서: SESSION_CLOSED, SESSION_START_DATE_LOCKED,
   * CAPACITY_BELOW_CONFIRMED.
   *
   * @param today 오늘 날짜(Clock 기준)
   * @return 정원이 늘었으면 true. 호출한 쪽이 대기자 승급을 이어서 처리한다 (D-20)
   */
  public boolean update(LocalDate startDate, String place, int capacity, LocalDate today) {
    if (status == CourseSessionStatus.CLOSED) {
      throw new BizException(CourseErrorCode.SESSION_CLOSED, "종료된 회차입니다. id=" + id);
    }
    if (!this.startDate.isAfter(today) && !this.startDate.equals(startDate)) {
      throw new BizException(
          CourseErrorCode.SESSION_START_DATE_LOCKED,
          "이미 시작했거나 오늘 시작하는 회차의 시작일은 바꿀 수 없습니다. id=" + id);
    }
    if (capacity < confirmedCount) {
      throw new BizException(
          CourseErrorCode.CAPACITY_BELOW_CONFIRMED,
          "정원을 확정 인원(" + confirmedCount + "명)보다 작게 줄일 수 없습니다. id=" + id);
    }
    this.startDate = startDate;
    this.place = place;
    boolean increased = capacity > this.capacity;
    this.capacity = capacity;
    return increased;
  }

  /** 신청 가능한 회차인지 확인한다. 종료됐거나 시작일이 오늘 이전·당일이면 막는다 (FR-04, D-07). */
  public void ensureEnrollable(LocalDate today) {
    ensureNotClosedNorStarted(today);
  }

  /** 취소 가능한 회차인지 확인한다. 신청 마감과 같은 기준이다 (FR-06, D-19). */
  public void ensureCancellable(LocalDate today) {
    ensureNotClosedNorStarted(today);
  }

  private void ensureNotClosedNorStarted(LocalDate today) {
    if (status == CourseSessionStatus.CLOSED) {
      throw new BizException(CourseErrorCode.SESSION_CLOSED, "종료된 회차입니다. id=" + id);
    }
    if (!startDate.isAfter(today)) {
      throw new BizException(CourseErrorCode.SESSION_STARTED, "이미 시작했거나 오늘 시작하는 회차입니다. id=" + id);
    }
  }

  /**
   * 확정 인원을 1 늘린다. 호출 전에 hasSeat()로 자리를 확인해야 하며, 정원이 찼으면 정합성 위반이다. 회차 행 락 안에서만 호출한다 (FR-04, NFR-01).
   */
  public void increaseConfirmed() {
    if (confirmedCount >= capacity) {
      throw new BizException(GeneralErrorCode.INTERNAL_ERROR, "정원이 찼는데 확정 인원을 늘렸습니다. id=" + id);
    }
    this.confirmedCount++;
  }

  /** 남은 자리가 있는지 확인한다 (FR-05). */
  public boolean hasSeat() {
    return confirmedCount < capacity;
  }

  /** 확정 인원을 1 줄인다. 0이면 정합성 위반이다. 회차 행 락 안에서만 호출한다 (FR-06, NFR-01). */
  public void decreaseConfirmed() {
    if (confirmedCount <= 0) {
      throw new BizException(GeneralErrorCode.INTERNAL_ERROR, "확정 인원이 0입니다. id=" + id);
    }
    this.confirmedCount--;
  }

  public int getRemainingSeats() {
    return capacity - confirmedCount;
  }

  public int getConfirmedCount() {
    return confirmedCount;
  }

  /**
   * 회차를 종료한다. 이미 종료됐으면 아무것도 하지 않는다 (FR-03).
   *
   * @return 운영 중에서 종료로 실제 바뀌었으면 true. 호출한 쪽이 대기자 취소를 이어서 처리한다 (D-23)
   */
  public boolean close() {
    if (status == CourseSessionStatus.CLOSED) {
      return false;
    }
    this.status = CourseSessionStatus.CLOSED;
    return true;
  }

  public Long getId() {
    return id;
  }

  public Course getCourse() {
    return course;
  }

  public LocalDate getStartDate() {
    return startDate;
  }

  public String getPlace() {
    return place;
  }

  public int getCapacity() {
    return capacity;
  }

  public CourseSessionStatus getStatus() {
    return status;
  }
}
