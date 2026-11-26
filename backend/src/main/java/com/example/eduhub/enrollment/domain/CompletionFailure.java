package com.example.eduhub.enrollment.domain;

/** 수료 처리를 할 수 없는 사유 (FR-08, D-25). 이름이 API reason 값이 된다. */
public enum CompletionFailure {
  /** 이 회차에 유효한 신청이 없다(취소만 있는 경우 포함). */
  NOT_ENROLLED,
  /** 대기 중이다. */
  WAITING,
  /** 이미 수료했다. */
  ALREADY_COMPLETED
}
