package com.example.eduhub.enrollment.domain;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EnrollmentRepository extends JpaRepository<Enrollment, Long> {

  /** 같은 회차에서 (createdAt, id)가 더 앞선 대기 건수. 대기 순번 = 값 + 1 (FR-05, D-15). */
  @Query(
      "select count(e) from Enrollment e where e.session.id = :sessionId"
          + " and e.status = com.example.eduhub.enrollment.domain.EnrollmentStatus.WAITING"
          + " and (e.createdAt < :createdAt or (e.createdAt = :createdAt and e.id < :id))")
  long countWaitingAhead(
      @Param("sessionId") Long sessionId,
      @Param("createdAt") LocalDateTime createdAt,
      @Param("id") Long id);

  /** 대기 1순위 조회용 쿼리. status를 리터럴로 두어 V4 부분 인덱스 조건과 맞춘다. */
  @Query(
      "select e from Enrollment e where e.session.id = :sessionId"
          + " and e.status = com.example.eduhub.enrollment.domain.EnrollmentStatus.WAITING"
          + " order by e.createdAt, e.id")
  List<Enrollment> findWaitingOrdered(@Param("sessionId") Long sessionId, Pageable pageable);

  /** 대기 1순위를 돌려준다 (FR-06). 회차 락을 잡은 트랜잭션에서 호출한다. */
  default Optional<Enrollment> findFirstWaiting(Long sessionId) {
    return findWaitingOrdered(sessionId, PageRequest.of(0, 1)).stream().findFirst();
  }

  /** 회차의 대기 신청 전부를 대기 순서로 돌려준다 (D-23). 회차 락을 잡은 트랜잭션에서 호출한다. */
  @Query(
      "select e from Enrollment e where e.session.id = :sessionId"
          + " and e.status = com.example.eduhub.enrollment.domain.EnrollmentStatus.WAITING"
          + " order by e.createdAt, e.id")
  List<Enrollment> findAllWaiting(@Param("sessionId") Long sessionId);

  /** 같은 회차에 해당 직원의 신청이 주어진 상태로 있는지 확인한다 (FR-04 중복 신청 방지). */
  boolean existsBySessionIdAndEmployeeIdAndStatusIn(
      Long sessionId, Long employeeId, Collection<EnrollmentStatus> statuses);

  /**
   * 내 신청 내역을 최신순으로 한 번에 조회한다. 대기 순번은 내가 대기 중인 회차만 윈도 함수로 계산한다 (FR-07, D-15, D-16). status가 null이면
   * 전체이며, null 파라미터 타입 추론을 위해 CAST한다.
   */
  @Query(
      nativeQuery = true,
      value =
          "SELECT e.id AS enrollmentId, s.id AS sessionId, s.course_id AS courseId, c.title AS courseTitle,"
              + " s.start_date AS sessionStartDate, s.place AS sessionPlace, s.status AS sessionStatus,"
              + " e.status AS status, w.waiting_number AS waitingNumber,"
              + " e.created_at AS enrolledAt"
              + " FROM enrollment e"
              + " JOIN course_session s ON s.id = e.session_id"
              + " JOIN course c ON c.id = s.course_id"
              + " LEFT JOIN ("
              + "   SELECT id, ROW_NUMBER() OVER (PARTITION BY session_id ORDER BY created_at, id)"
              + "          AS waiting_number"
              + "   FROM enrollment"
              + "   WHERE status = 'WAITING'"
              + "     AND session_id IN (SELECT session_id FROM enrollment"
              + "                        WHERE employee_id = :employeeId AND status = 'WAITING')"
              + " ) w ON w.id = e.id"
              + " WHERE e.employee_id = :employeeId"
              + "   AND (CAST(:status AS VARCHAR) IS NULL OR e.status = CAST(:status AS VARCHAR))"
              + " ORDER BY e.created_at DESC, e.id DESC")
  List<MyEnrollmentRow> findMyEnrollments(
      @Param("employeeId") Long employeeId, @Param("status") String status);

  /**
   * 회차 명단을 한 번에 조회한다. 확정·수료가 먼저, 대기는 뒤에 두고 각각 신청 순이다. 사번·이름은 employee를 LEFT JOIN하며 직원 행이 없으면 null이다
   * (FR-08, D-15, D-27).
   */
  @Query(
      nativeQuery = true,
      value =
          "SELECT e.id AS enrollmentId, e.employee_id AS employeeId, emp.employee_no AS employeeNo,"
              + " emp.name AS name, e.status AS status, w.waiting_number AS waitingNumber,"
              + " e.created_at AS enrolledAt"
              + " FROM enrollment e"
              + " LEFT JOIN employee emp ON emp.id = e.employee_id"
              + " LEFT JOIN ("
              + "   SELECT id, ROW_NUMBER() OVER (ORDER BY created_at, id) AS waiting_number"
              + "   FROM enrollment WHERE session_id = :sessionId AND status = 'WAITING'"
              + " ) w ON w.id = e.id"
              + " WHERE e.session_id = :sessionId"
              + "   AND e.status IN ('CONFIRMED', 'COMPLETED', 'WAITING')"
              + " ORDER BY CASE WHEN e.status = 'WAITING' THEN 1 ELSE 0 END, e.created_at, e.id")
  List<RosterRow> findRoster(@Param("sessionId") Long sessionId);

  /**
   * 수료 처리 대상 조회. 이 회차에서 해당 직원들의 취소 아닌 신청을 한 번에 가져온다 (FR-08, D-25). 조건은 유니크 인덱스(확정·대기·수료)와 같아 직원당 최대
   * 1행이다 (D-29).
   */
  @Query(
      "select e from Enrollment e where e.session.id = :sessionId"
          + " and e.employeeId in :employeeIds"
          + " and e.status in (com.example.eduhub.enrollment.domain.EnrollmentStatus.CONFIRMED,"
          + " com.example.eduhub.enrollment.domain.EnrollmentStatus.WAITING,"
          + " com.example.eduhub.enrollment.domain.EnrollmentStatus.COMPLETED)")
  List<Enrollment> findForCompletion(
      @Param("sessionId") Long sessionId, @Param("employeeIds") Collection<Long> employeeIds);
}
