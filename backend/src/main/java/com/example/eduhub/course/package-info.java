/**
 * 과정·회차 도메인. 과정 목록·검색, 과정 상세와 회차 조회, 관리자의 과정·회차 등록·수정·종료를 맡는다.
 *
 * <p>의존 규칙: 다른 도메인 패키지(enrollment)를 참조하지 않는다. 정원이 늘면 SessionCapacityIncreasedEvent, 회차가 종료되면
 * SessionClosedEvent를 발행만 하고, 구독과 승급·대기자 취소는 enrollment가 맡는다(D-20, D-21, D-23).
 */
package com.example.eduhub.course;
