package com.example.eduhub.course.domain;

import java.util.List;
import java.util.Optional;
import javax.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CourseSessionRepository extends JpaRepository<CourseSession, Long> {

  /** 과정의 회차를 시작일 순으로 조회한다 (FR-02). */
  List<CourseSession> findByCourseIdOrderByStartDateAsc(Long courseId);

  /**
   * 회차 행을 비관적 락으로 조회한다. 관리자 수정·종료가 신청 경로와 같은 락을 써서, Hibernate 전체 컬럼 UPDATE로 확정 인원이 덮어써지는 것을 막는다
   * (NFR-01, FR-04).
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from CourseSession s where s.id = :id")
  Optional<CourseSession> findByIdForUpdate(@Param("id") Long id);

  /** 과정의 회차 전체를 id 오름차순으로 잠가 조회한다. 락 순서를 고정해 교착을 피한다 (NFR-01, FR-04). */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from CourseSession s where s.course.id = :courseId order by s.id asc")
  List<CourseSession> findByCourseIdForUpdate(@Param("courseId") Long courseId);
}
