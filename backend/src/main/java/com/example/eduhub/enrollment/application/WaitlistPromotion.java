package com.example.eduhub.enrollment.application;

import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.enrollment.domain.Enrollment;
import com.example.eduhub.enrollment.domain.EnrollmentRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** 빈 자리를 대기 순서대로 채운다 (FR-06, D-19). */
@Component
public class WaitlistPromotion {

  private final EnrollmentRepository enrollmentRepository;

  public WaitlistPromotion(EnrollmentRepository enrollmentRepository) {
    this.enrollmentRepository = enrollmentRepository;
  }

  /**
   * 자리가 있는 동안 대기 1순위를 확정으로 올린다. 대기자가 없으면 멈춘다.
   *
   * <p>반드시 회차 행 락을 잡은 트랜잭션에서만 호출한다 (NFR-01). 승급할 때마다 flush해서 다음 조회가 같은 사람을 다시 돌려주지 않게 한다.
   */
  public void fill(CourseSession session) {
    while (session.hasSeat()) {
      Optional<Enrollment> next = enrollmentRepository.findFirstWaiting(session.getId());
      if (!next.isPresent()) {
        return;
      }
      Enrollment promoted = next.get();
      promoted.confirmFromWaiting();
      session.increaseConfirmed();
      enrollmentRepository.saveAndFlush(promoted);
    }
  }
}
