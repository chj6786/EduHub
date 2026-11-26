package com.example.eduhub.auth.domain;

/** 직원 역할 (NFR-03). */
public enum EmployeeRole {
  /** 일반 직원. 조회와 수강 신청 */
  EMPLOYEE,
  /** 관리자. 과정·회차 관리 */
  ADMIN
}
