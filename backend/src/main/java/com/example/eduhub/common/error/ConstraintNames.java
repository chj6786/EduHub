package com.example.eduhub.common.error;

import org.hibernate.exception.ConstraintViolationException;

/** DB 무결성 예외의 원인 체인에서 제약 이름을 꺼낸다 (FR-04, D-08). 도메인 패키지를 참조하지 않는다. */
public final class ConstraintNames {

  private ConstraintNames() {}

  /** 원인 체인에서 처음 만나는 Hibernate ConstraintViolationException의 제약 이름. 없으면 null. */
  public static String of(Throwable e) {
    for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
      if (t instanceof ConstraintViolationException) {
        return ((ConstraintViolationException) t).getConstraintName();
      }
    }
    return null;
  }
}
