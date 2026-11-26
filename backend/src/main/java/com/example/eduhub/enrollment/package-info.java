/**
 * 신청 도메인. 수강 신청, 대기 등록과 순번, 취소와 대기자 승급, 수료 처리를 맡는다.
 *
 * <p>의존 규칙: course 패키지는 참조할 수 있지만, course가 이 패키지를 참조해서는 안 된다. 현재 사용자 식별을 위해 auth 패키지의 CurrentUser를
 * 참조할 수 있다(D-13).
 */
package com.example.eduhub.enrollment;
