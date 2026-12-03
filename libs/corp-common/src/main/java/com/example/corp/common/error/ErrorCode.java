package com.example.corp.common.error;

import org.springframework.http.HttpStatus;

/** 오류 코드 계약. 도메인마다 enum으로 구현한다. enum이면 name()은 자동으로 구현된다. */
public interface ErrorCode {

  /** 응답의 code 문자열. */
  String name();

  HttpStatus status();

  /** 기본 메시지. */
  String message();
}
