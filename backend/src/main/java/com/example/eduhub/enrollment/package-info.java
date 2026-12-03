/**
 * 신청 도메인. 수강 신청, 대기 등록과 순번, 취소와 대기자 승급, 수료 처리를 맡는다.
 *
 * <p>의존 규칙: course 패키지는 참조할 수 있지만, course가 이 패키지를 참조해서는 안 된다. 현재 사용자 식별을 위해 corp-common의
 * CurrentUser를 참조할 수 있다(D-13). 회차 정원 증가는 course가 발행하는 SessionCapacityIncreasedEvent를 구독해 대기자를
 * 승급한다(D-20).
 */
package com.example.eduhub.enrollment;
