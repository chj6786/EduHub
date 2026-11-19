package com.example.eduhub.enrollment.domain;

import java.util.Collection;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

  /** 같은 회차에 해당 직원의 신청이 주어진 상태로 있는지 확인한다 (FR-04 중복 신청 방지). */
  boolean existsBySessionIdAndEmployeeIdAndStatusIn(
      Long sessionId, Long employeeId, Collection<EnrollmentStatus> statuses);
}
