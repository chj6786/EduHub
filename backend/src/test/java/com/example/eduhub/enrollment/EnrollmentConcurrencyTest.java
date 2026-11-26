package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.application.CourseCommandService;
import com.example.eduhub.course.application.SessionRequest;
import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseRepository;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionRepository;
import com.example.eduhub.enrollment.application.EnrollmentCommandService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 수강 신청 동시성 테스트 (NFR-01, FR-04, 설계 명세 4절 "트랜잭션과 동시성").
 *
 * <p>서비스 빈을 여러 스레드에서 직접 호출한다. 클래스에 @Transactional을 붙이지 않는다(스레드마다 자기 트랜잭션을 가져야 한다). DB 값은
 * JdbcTemplate으로 새로 읽어 영속성 컨텍스트 캐시를 거치지 않는다.
 *
 * <p>락(findByIdForUpdate)을 findById로 바꾸면 시나리오 1·3이 실패해야 한다. 변이 확인은 개발자가 직접 실행한다.
 */
@SpringBootTest
class EnrollmentConcurrencyTest {

  /** Hikari 기본 풀 크기(10) 이하로 잡는다. 스레드가 풀보다 많으면 커넥션 대기로 시간 초과가 날 수 있다. */
  private static final int POOL_SIZE = 8;

  private static final long TIMEOUT_SECONDS = 30;
  private static final long EMPLOYEE_ID_BASE = 900_000L;
  private static final String ORIGINAL_PLACE = "본사 3층 교육장";

  @Autowired private EnrollmentCommandService enrollmentCommandService;
  @Autowired private CourseCommandService courseCommandService;
  @Autowired private CourseRepository courseRepository;
  @Autowired private CourseSessionRepository courseSessionRepository;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final List<Long> createdCourseIds = new ArrayList<>();
  private final List<Long> createdSessionIds = new ArrayList<>();

  /** 이 테스트가 만든 데이터만 enrollment, course_session, course 순으로 지운다. */
  @AfterEach
  void cleanUp() {
    for (Long sessionId : createdSessionIds) {
      jdbcTemplate.update("DELETE FROM enrollment WHERE session_id = ?", sessionId);
      jdbcTemplate.update("DELETE FROM course_session WHERE id = ?", sessionId);
    }
    for (Long courseId : createdCourseIds) {
      jdbcTemplate.update("DELETE FROM course WHERE id = ?", courseId);
    }
    createdSessionIds.clear();
    createdCourseIds.clear();
  }

  @Test
  void 정원_1에_서로_다른_직원_100명이_동시에_신청하면_1명만_성공한다() throws Exception {
    Long sessionId = createSession(1);
    Result result = new Result();

    List<Task> tasks = new ArrayList<>();
    for (int i = 0; i < 100; i++) {
      final long employeeId = EMPLOYEE_ID_BASE + i;
      tasks.add(() -> enrollmentCommandService.enroll(sessionId, employeeId));
    }
    runConcurrently(tasks, result);

    assertThat(result.unexpected).isEmpty();
    assertThat(result.success.get()).isEqualTo(1);
    assertThat(result.count("SESSION_FULL")).isEqualTo(99);
    assertThat(confirmedCount(sessionId)).isEqualTo(1);
    assertThat(confirmedRows(sessionId)).isEqualTo(1);
  }

  @Test
  void 같은_직원이_10개_스레드로_동시에_신청하면_1건만_성공한다() throws Exception {
    Long sessionId = createSession(50);
    Result result = new Result();

    List<Task> tasks = new ArrayList<>();
    for (int i = 0; i < 10; i++) {
      tasks.add(() -> enrollmentCommandService.enroll(sessionId, EMPLOYEE_ID_BASE));
    }
    runConcurrently(tasks, result);

    assertThat(result.unexpected).isEmpty();
    assertThat(result.success.get()).isEqualTo(1);
    assertThat(result.count("ALREADY_ENROLLED")).isEqualTo(9);
    assertThat(activeRows(sessionId)).isEqualTo(1);
    assertThat(confirmedCount(sessionId)).isEqualTo(1);
  }

  @Test
  void 신청과_관리자_회차_수정이_섞여도_확정_인원이_어긋나지_않는다() throws Exception {
    Long sessionId = createSession(100);
    Result result = new Result();
    AtomicInteger updateSuccess = new AtomicInteger();
    LocalDate startDate = LocalDate.now().plusDays(7);

    List<Task> tasks = new ArrayList<>();
    for (int i = 0; i < 50; i++) {
      final long employeeId = EMPLOYEE_ID_BASE + i;
      tasks.add(() -> enrollmentCommandService.enroll(sessionId, employeeId));
      if (i % 5 == 0) {
        final int n = i;
        // 장소만 바꾼다. 정원과 시작일은 그대로라 수정 자체는 항상 성공해야 한다.
        tasks.add(
            () -> {
              courseCommandService.updateSession(
                  sessionId, new SessionRequest(startDate, "변경 장소 " + n, 100));
              updateSuccess.incrementAndGet();
              return null;
            });
      }
    }
    runConcurrently(tasks, result);

    assertThat(result.unexpected).isEmpty();
    assertThat(updateSuccess.get()).isEqualTo(10);
    assertThat(result.success.get()).isEqualTo(50);
    assertThat(confirmedCount(sessionId)).isEqualTo(result.success.get());
    assertThat(confirmedRows(sessionId)).isEqualTo(result.success.get());
  }

  // ---- 헬퍼 ----

  /** 결과 집계. 여러 스레드가 쓰므로 스레드 안전한 컬렉션만 쓴다. */
  private static class Result {
    final AtomicInteger success = new AtomicInteger();
    final Map<String, AtomicInteger> conflicts = new ConcurrentHashMap<>();
    final ConcurrentLinkedQueue<Throwable> unexpected = new ConcurrentLinkedQueue<>();

    int count(String code) {
      AtomicInteger n = conflicts.get(code);
      return n == null ? 0 : n.get();
    }
  }

  private interface Task {
    Object run() throws Exception;
  }

  /** 작업을 고정 크기 풀에서 동시에 출발시킨다. 풀 크기만큼의 스레드가 준비되면 출발 신호를 준다. 성공은 신청 작업만 센다(수정 작업은 null을 반환하므로 제외). */
  private void runConcurrently(List<Task> tasks, Result result) throws Exception {
    ExecutorService pool = Executors.newFixedThreadPool(POOL_SIZE);
    CountDownLatch ready = new CountDownLatch(Math.min(POOL_SIZE, tasks.size()));
    CountDownLatch start = new CountDownLatch(1);
    CountDownLatch done = new CountDownLatch(tasks.size());
    try {
      for (Task task : tasks) {
        pool.execute(
            () -> {
              try {
                ready.countDown();
                if (!start.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                  throw new IllegalStateException("출발 신호 대기 시간 초과");
                }
                Object value = task.run();
                if (value != null) {
                  result.success.incrementAndGet();
                }
              } catch (ConflictException e) {
                result
                    .conflicts
                    .computeIfAbsent(e.getCode(), k -> new AtomicInteger())
                    .incrementAndGet();
              } catch (Throwable t) {
                result.unexpected.add(t);
              } finally {
                done.countDown();
              }
            });
      }
      assertThat(ready.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).as("스레드 준비").isTrue();
      start.countDown();
      assertThat(done.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).as("모든 작업 완료").isTrue();
    } finally {
      pool.shutdownNow();
    }
  }

  private Long createSession(int capacity) {
    Course course = courseRepository.save(new Course("동시성 테스트 과정", "TEST", "NFR-01"));
    createdCourseIds.add(course.getId());
    CourseSession session =
        courseSessionRepository.save(
            new CourseSession(course, LocalDate.now().plusDays(7), ORIGINAL_PLACE, capacity));
    createdSessionIds.add(session.getId());
    return session.getId();
  }

  private int confirmedCount(Long sessionId) {
    return jdbcTemplate.queryForObject(
        "SELECT confirmed_count FROM course_session WHERE id = ?", Integer.class, sessionId);
  }

  private int confirmedRows(Long sessionId) {
    return jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM enrollment WHERE session_id = ? AND status = 'CONFIRMED'",
        Integer.class,
        sessionId);
  }

  private int activeRows(Long sessionId) {
    return jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM enrollment WHERE session_id = ? AND status IN ('CONFIRMED', 'WAITING')",
        Integer.class,
        sessionId);
  }
}
