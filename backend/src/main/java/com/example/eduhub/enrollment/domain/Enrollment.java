package com.example.eduhub.enrollment.domain;

import com.example.corp.common.error.BizException;
import com.example.eduhub.common.error.GeneralErrorCode;
import com.example.eduhub.course.domain.CourseSession;
import java.time.LocalDateTime;
import java.util.Optional;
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

/** 회차에 대한 직원의 수강 신청 (FR-04, FR-05, FR-06). 직원은 FK 없이 ID로만 가진다 (D-05). */
@Entity
@Table(name = "enrollment")
public class Enrollment {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "session_id", nullable = false)
  private CourseSession session;

  @Column(name = "employee_id", nullable = false)
  private Long employeeId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private EnrollmentStatus status;

  @Column(name = "created_at", nullable = false)
  private LocalDateTime createdAt;

  protected Enrollment() {}

  private Enrollment(
      CourseSession session, Long employeeId, LocalDateTime createdAt, EnrollmentStatus status) {
    this.session = session;
    this.employeeId = employeeId;
    this.createdAt = createdAt;
    this.status = status;
  }

  /** 확정 상태의 신청을 만든다 (FR-04). */
  public static Enrollment confirmed(
      CourseSession session, Long employeeId, LocalDateTime createdAt) {
    return new Enrollment(session, employeeId, createdAt, EnrollmentStatus.CONFIRMED);
  }

  /** 대기 상태의 신청을 만든다 (FR-05). */
  public static Enrollment waiting(
      CourseSession session, Long employeeId, LocalDateTime createdAt) {
    return new Enrollment(session, employeeId, createdAt, EnrollmentStatus.WAITING);
  }

  /**
   * 취소할 수 있는 상태인지 확인한다. 상태는 바꾸지 않는다 (FR-06).
   *
   * @throws BizException 이미 취소됐거나 수료한 신청이면 NOT_CANCELLABLE
   */
  public void ensureCancellable() {
    if (status != EnrollmentStatus.CONFIRMED && status != EnrollmentStatus.WAITING) {
      throw new BizException(
          EnrollmentErrorCode.NOT_CANCELLABLE, "취소할 수 없는 신청입니다. id=" + id + ", status=" + status);
    }
  }

  /**
   * 신청을 취소하고 취소 전 상태를 돌려준다. 확정·대기 상태만 취소할 수 있다 (FR-06).
   *
   * @throws BizException 이미 취소됐거나 수료한 신청이면 NOT_CANCELLABLE
   */
  public EnrollmentStatus cancel() {
    ensureCancellable();
    EnrollmentStatus previous = this.status;
    this.status = EnrollmentStatus.CANCELLED;
    return previous;
  }

  /** 대기 신청을 확정으로 바꾼다. 대기 상태가 아니면 정합성 위반이다 (FR-06). */
  public void confirmFromWaiting() {
    if (status != EnrollmentStatus.WAITING) {
      throw new BizException(
          GeneralErrorCode.INTERNAL_ERROR, "대기 상태가 아닙니다. id=" + id + ", status=" + status);
    }
    this.status = EnrollmentStatus.CONFIRMED;
  }

  /**
   * 확정 신청을 수료로 바꾼다. 성공하면 빈 Optional, 바꿀 수 없으면 상태를 그대로 두고 사유를 돌려준다 (FR-08, D-25). 확정 인원 카운터는 바꾸지 않는다
   * (D-26).
   */
  public Optional<CompletionFailure> complete() {
    switch (status) {
      case CONFIRMED:
        this.status = EnrollmentStatus.COMPLETED;
        return Optional.empty();
      case WAITING:
        return Optional.of(CompletionFailure.WAITING);
      case COMPLETED:
        return Optional.of(CompletionFailure.ALREADY_COMPLETED);
      case CANCELLED:
        return Optional.of(CompletionFailure.NOT_ENROLLED);
      default:
        throw new BizException(
            GeneralErrorCode.INTERNAL_ERROR, "알 수 없는 상태입니다. id=" + id + ", status=" + status);
    }
  }

  public Long getId() {
    return id;
  }

  public CourseSession getSession() {
    return session;
  }

  public Long getEmployeeId() {
    return employeeId;
  }

  public EnrollmentStatus getStatus() {
    return status;
  }

  public LocalDateTime getCreatedAt() {
    return createdAt;
  }
}
