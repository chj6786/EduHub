package com.example.eduhub.enrollment.application;

import com.example.eduhub.course.domain.CourseSessionStatus;
import java.time.LocalDate;
import java.util.List;

/** 회차 명단 응답 DTO (FR-08). confirmed는 확정·수료, waiting은 대기 순번 순이다. */
public class RosterResponse {

  private final Long sessionId;
  private final String courseTitle;
  private final LocalDate startDate;
  private final String place;
  private final int capacity;
  private final int confirmedCount;
  private final CourseSessionStatus status;
  private final List<RosterEntry> confirmed;
  private final List<RosterEntry> waiting;

  public RosterResponse(
      Long sessionId,
      String courseTitle,
      LocalDate startDate,
      String place,
      int capacity,
      int confirmedCount,
      CourseSessionStatus status,
      List<RosterEntry> confirmed,
      List<RosterEntry> waiting) {
    this.sessionId = sessionId;
    this.courseTitle = courseTitle;
    this.startDate = startDate;
    this.place = place;
    this.capacity = capacity;
    this.confirmedCount = confirmedCount;
    this.status = status;
    this.confirmed = confirmed;
    this.waiting = waiting;
  }

  public Long getSessionId() {
    return sessionId;
  }

  public String getCourseTitle() {
    return courseTitle;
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

  public int getConfirmedCount() {
    return confirmedCount;
  }

  public CourseSessionStatus getStatus() {
    return status;
  }

  public List<RosterEntry> getConfirmed() {
    return confirmed;
  }

  public List<RosterEntry> getWaiting() {
    return waiting;
  }
}
