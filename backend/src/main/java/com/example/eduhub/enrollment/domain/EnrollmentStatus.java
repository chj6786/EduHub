package com.example.eduhub.enrollment.domain;

/** 수강 신청 상태 (D-08). */
public enum EnrollmentStatus {
  /** 확정: 정원 안에서 신청했거나 대기에서 승급됨 (FR-04, FR-06). */
  CONFIRMED,
  /** 대기: 정원이 차서 대기자로 등록됨 (FR-04, FR-06). */
  WAITING,
  /** 취소: 신청자가 취소함 (FR-05). */
  CANCELLED,
  /** 수료: 교육을 마침 (FR-08). */
  COMPLETED
}
