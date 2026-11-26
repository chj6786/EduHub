package com.example.eduhub.enrollment.application;

import com.example.eduhub.enrollment.domain.EnrollmentRepository;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import com.example.eduhub.enrollment.domain.MyEnrollmentRow;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 내 신청 내역 조회 (FR-07, D-16, D-17). 명령 서비스와 분리한 읽기 전용 서비스다.
 *
 * <p>employeeId는 컨트롤러가 토큰에서 꺼내 넘긴다(D-13).
 */
@Service
@Transactional(readOnly = true)
public class MyEnrollmentQueryService {

  private final EnrollmentRepository enrollmentRepository;

  public MyEnrollmentQueryService(EnrollmentRepository enrollmentRepository) {
    this.enrollmentRepository = enrollmentRepository;
  }

  /** status가 null이면 전체를 돌려준다. 정렬은 쿼리가 정한다(신청 최신순). */
  public List<MyEnrollmentResponse> find(Long employeeId, EnrollmentStatus status) {
    String statusName = status == null ? null : status.name();
    List<MyEnrollmentRow> rows = enrollmentRepository.findMyEnrollments(employeeId, statusName);
    List<MyEnrollmentResponse> result = new ArrayList<>(rows.size());
    for (MyEnrollmentRow row : rows) {
      result.add(MyEnrollmentResponse.from(row));
    }
    return result;
  }
}
