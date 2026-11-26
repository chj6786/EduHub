package com.example.eduhub.course.domain;

import java.util.Optional;
import javax.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CourseRepository
    extends JpaRepository<Course, Long>, JpaSpecificationExecutor<Course> {

  /**
   * 과정 행을 비관적 락으로 조회한다. 과정 수정·종료·회차 등록이 서로 덮어쓰거나, 종료된 과정에 OPEN 회차가 생기는 것을 막는다 (NFR-01, FR-03). 락
   * 순서는 "과정 → 회차(id 오름차순)"이다.
   */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select c from Course c where c.id = :id")
  Optional<Course> findByIdForUpdate(@Param("id") Long id);
}
