package com.example.eduhub.course.domain;

import com.example.eduhub.common.error.ConflictException;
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

  /** 일정·장소·정원을 바꾼다. 종료된 회차는 바꿀 수 없고, 정원은 확정 인원보다 작게 줄일 수 없다 (FR-03, FR-04). */
  public void update(LocalDate startDate, String place, int capacity) {
    if (status == CourseSessionStatus.CLOSED) {
      throw new ConflictException("SESSION_CLOSED", "종료된 회차입니다. id=" + id);
    }
    if (capacity < confirmedCount) {
      throw new ConflictException(
          "CAPACITY_BELOW_CONFIRMED",
          "정원을 확정 인원(" + confirmedCount + "명)보다 작게 줄일 수 없습니다. id=" + id);
    }
    this.startDate = startDate;
    this.place = place;
    this.capacity = capacity;
  }

  /** 신청 가능한 회차인지 확인한다. 종료됐거나 시작일이 오늘 이전·당일이면 막는다 (FR-04, D-07). */
  public void ensureEnrollable(LocalDate today) {
    if (status == CourseSessionStatus.CLOSED) {
      throw new ConflictException("SESSION_CLOSED", "종료된 회차입니다. id=" + id);
    }
    if (!startDate.isAfter(today)) {
      throw new ConflictException("SESSION_STARTED", "이미 시작했거나 오늘 시작하는 회차입니다. id=" + id);
    }
  }

  /** 확정 인원을 1 늘린다. 정원이 찼으면 막는다. 회차 행 락 안에서만 호출한다 (FR-04, NFR-01). */
  public void increaseConfirmed() {
    if (confirmedCount >= capacity) {
      throw new ConflictException("SESSION_FULL", "정원이 찼습니다. id=" + id);
    }
    this.confirmedCount++;
  }

  public int getRemainingSeats() {
    return capacity - confirmedCount;
  }

  public int getConfirmedCount() {
    return confirmedCount;
  }

  /** 회차를 종료한다. 이미 종료됐으면 아무것도 하지 않는다 (FR-03). */
  public void close() {
    this.status = CourseSessionStatus.CLOSED;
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
