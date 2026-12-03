package com.example.eduhub.course.application;

import com.example.corp.common.error.BizException;
import com.example.eduhub.common.error.GeneralErrorCode;
import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseRepository;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionRepository;
import com.example.eduhub.course.domain.SessionCapacityIncreasedEvent;
import com.example.eduhub.course.domain.SessionClosedEvent;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * 관리자의 과정·회차 등록·수정·종료 (FR-03). 상태 규칙은 엔티티 메서드(update, close, ensureOpen)가 지킨다.
 *
 * <p>입력 형식 검증은 컨트롤러의 @Valid가 맡고, 여기서는 앞뒤 공백만 정리한다.
 */
@Service
@Transactional
public class CourseCommandService {

  private final CourseRepository courseRepository;
  private final CourseSessionRepository courseSessionRepository;
  private final ApplicationEventPublisher eventPublisher;
  private final Clock clock;

  public CourseCommandService(
      CourseRepository courseRepository,
      CourseSessionRepository courseSessionRepository,
      ApplicationEventPublisher eventPublisher,
      Clock clock) {
    this.courseRepository = courseRepository;
    this.courseSessionRepository = courseSessionRepository;
    this.eventPublisher = eventPublisher;
    this.clock = clock;
  }

  public CourseDetailResponse createCourse(CourseRequest request) {
    Course course =
        courseRepository.save(
            new Course(
                request.getTitle().trim(),
                request.getCategory().trim(),
                normalize(request.getDescription())));
    return CourseDetailResponse.of(course, Collections.<SessionResponse>emptyList());
  }

  /** 종료된 과정이면 COURSE_CLOSED(409). 과정 행 락을 먼저 잡는다(락 순서: 과정 → 회차, NFR-01). */
  public CourseDetailResponse updateCourse(Long courseId, CourseRequest request) {
    Course course = findCourseForUpdate(courseId);
    course.update(
        request.getTitle().trim(),
        request.getCategory().trim(),
        normalize(request.getDescription()));
    return CourseDetailResponse.of(
        course, toResponses(courseSessionRepository.findByCourseIdOrderByStartDateAsc(courseId)));
  }

  /** 과정과 그 과정의 운영 중인 회차를 함께 종료한다(D-03). 이미 종료됐어도 성공으로 본다. */
  public CourseDetailResponse closeCourse(Long courseId) {
    // 락 순서: 과정 → 회차(id 오름차순). 신청 경로는 회차만 잠그므로 교착이 없다 (NFR-01).
    Course course = findCourseForUpdate(courseId);
    course.close();
    // 신청 경로와 같은 회차 행 락 (NFR-01, FR-04). id 오름차순으로 잠근다.
    List<CourseSession> sessions =
        new ArrayList<>(courseSessionRepository.findByCourseIdForUpdate(courseId));
    // 실제로 종료된 회차마다 이벤트를 발행한다. 구독자가 같은 트랜잭션에서 대기자를 취소한다 (D-23).
    for (CourseSession session : sessions) {
      if (session.close()) {
        eventPublisher.publishEvent(new SessionClosedEvent(session.getId()));
      }
    }
    // 응답은 기존처럼 시작일 순(같으면 id 순)으로 유지한다.
    sessions.sort(
        Comparator.comparing(CourseSession::getStartDate).thenComparing(CourseSession::getId));
    return CourseDetailResponse.of(course, toResponses(sessions));
  }

  /** 종료된 과정에는 회차를 등록할 수 없다(COURSE_CLOSED, 409). */
  public SessionResponse createSession(Long courseId, SessionRequest request) {
    // 과정 행을 잠가 closeCourse와 직렬화한다. 종료된 과정에 OPEN 회차가 생기지 않는다 (NFR-01).
    Course course = findCourseForUpdate(courseId);
    course.ensureOpen();
    CourseSession session =
        courseSessionRepository.save(
            new CourseSession(
                course, request.getStartDate(), request.getPlace().trim(), request.getCapacity()));
    return SessionResponse.from(session);
  }

  /**
   * 종료된 회차면 SESSION_CLOSED(409). 정원이 늘면 회차 락을 잡은 이 트랜잭션 안에서 이벤트를 발행한다. 구독자가 같은 트랜잭션에서 대기자를 승급하므로
   * 응답의 remainingSeats에 승급 결과가 반영된다 (D-20, D-21).
   */
  public SessionResponse updateSession(Long sessionId, SessionRequest request) {
    CourseSession session = findSession(sessionId);
    boolean capacityIncreased =
        session.update(
            request.getStartDate(),
            request.getPlace().trim(),
            request.getCapacity(),
            LocalDate.now(clock));
    if (capacityIncreased) {
      eventPublisher.publishEvent(new SessionCapacityIncreasedEvent(sessionId));
    }
    return SessionResponse.from(session);
  }

  /** 이미 종료됐어도 성공으로 본다. 실제로 종료될 때만 이벤트를 발행해 대기자를 취소한다 (D-23). */
  public SessionResponse closeSession(Long sessionId) {
    CourseSession session = findSession(sessionId);
    if (session.close()) {
      eventPublisher.publishEvent(new SessionClosedEvent(sessionId));
    }
    return SessionResponse.from(session);
  }

  /** 과정 행을 비관적 락으로 조회한다 (NFR-01, FR-03). */
  private Course findCourseForUpdate(Long courseId) {
    return courseRepository
        .findByIdForUpdate(courseId)
        .orElseThrow(
            () -> new BizException(GeneralErrorCode.NOT_FOUND, "과정을 찾을 수 없습니다. id=" + courseId));
  }

  /** 회차 행을 비관적 락으로 조회한다 (NFR-01, FR-04). */
  private CourseSession findSession(Long sessionId) {
    return courseSessionRepository
        .findByIdForUpdate(sessionId)
        .orElseThrow(
            () -> new BizException(GeneralErrorCode.NOT_FOUND, "회차를 찾을 수 없습니다. id=" + sessionId));
  }

  private static List<SessionResponse> toResponses(List<CourseSession> sessions) {
    return sessions.stream().map(SessionResponse::from).collect(Collectors.toList());
  }

  /** 빈 설명은 null로 저장한다. */
  private static String normalize(String value) {
    return StringUtils.hasText(value) ? value.trim() : null;
  }
}
