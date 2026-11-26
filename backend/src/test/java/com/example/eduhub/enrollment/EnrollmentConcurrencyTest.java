package com.example.eduhub.enrollment;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.eduhub.common.error.ConflictException;
import com.example.eduhub.course.application.CourseCommandService;
import com.example.eduhub.course.application.SessionRequest;
import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseRepository;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionRepository;
import com.example.eduhub.enrollment.application.CompletionRequest;
import com.example.eduhub.enrollment.application.CompletionResult;
import com.example.eduhub.enrollment.application.EnrollmentCommandService;
import com.example.eduhub.enrollment.application.EnrollmentResponse;
import com.example.eduhub.enrollment.application.RosterService;
import com.example.eduhub.enrollment.domain.CompletionFailure;
import com.example.eduhub.enrollment.domain.EnrollmentStatus;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 수강 신청 동시성 테스트 (NFR-01, FR-04, 설계 명세 4절 "트랜잭션과 동시성").
 *
 * <p>서비스 빈을 여러 스레드에서 직접 호출한다. 클래스에 @Transactional을 붙이지 않는다(스레드마다 자기 트랜잭션을 가져야 한다). DB 값은
 * JdbcTemplate으로 새로 읽어 영속성 컨텍스트 캐시를 거치지 않는다.
 *
 * <p>시나리오 1은 정원 1에 100명이 동시에 신청하면 확정 1·대기 99이고, 대기 순번이 1~99로 겹치지 않으며 id 순서와 일치하는지 확인한다(FR-05).
 *
 * <p>시나리오 2~5는 취소와 대기자 승급(FR-06, D-19~D-22)이다. 2: 취소와 새 신청 경합, 3: 확정자 여럿 동시 취소, 4: 정원 증가와 새 신청 경합,
 * 5: 같은 신청 동시 중복 취소. 2·3·5는 별도 트랜잭션이 회차 행 락을 먼저 잡고, 모든 스레드가 락 대기에 들어간 것을 확인한 뒤 락을 풀어 겹침을
 * 보장한다(lockGate). 대기 수를 세므로 겹침 자체는 결정적이다.
 *
 * <p>변이 확인(개발자가 직접 실행, 실측): cancel의 entityManager.refresh를 지우면 5가, cancel의 회차 락을 findById로 바꾸면
 * 5가(2·3은 못 잡는다 — 락이 없어도 회차 UPDATE가 행 락을 기다리며 직렬화되고 READ COMMITTED에서 결과가 같아진다), enroll의 회차 락을
 * findById로 바꾸면 1·"같은 직원 10개 스레드"·"신청과 과정 종료"·"신청과 관리자 회차 수정"이,
 * updateSession(CourseCommandService.findSession)의 락을 바꾸면 "신청과 관리자 회차 수정"이 실패한다. 과정
 * 락(findByCourseIdForUpdate)의 @Lock을 빼면 "신청과 과정 종료" 시나리오가 실패해야 한다.
 */
@SpringBootTest
class EnrollmentConcurrencyTest {

  /**
   * Hikari 기본 풀 크기(10) 이하로 잡는다. 스레드가 풀보다 많으면 커넥션 대기로 시간 초과가 날 수 있다. lockGate를 쓰는 시나리오는 락을 잡는 커넥션
   * 1개가 더 필요하므로 스레드 수 + 1 <= 10이어야 하고, 스레드 수는 이 값 이하여야 모두 동시에 락 대기에 들어간다.
   */
  private static final int POOL_SIZE = 8;

  private static final long TIMEOUT_SECONDS = 30;
  private static final long EMPLOYEE_ID_BASE = 900_000L;
  private static final long WAITING_EMPLOYEE_BASE = 910_000L;
  private static final long NEW_EMPLOYEE_BASE = 920_000L;
  private static final String ORIGINAL_PLACE = "본사 3층 교육장";

  @Autowired private EnrollmentCommandService enrollmentCommandService;
  @Autowired private CourseCommandService courseCommandService;
  @Autowired private RosterService rosterService;
  @Autowired private CourseRepository courseRepository;
  @Autowired private CourseSessionRepository courseSessionRepository;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private PlatformTransactionManager transactionManager;

  private final List<Long> createdCourseIds = new ArrayList<>();
  private final List<Long> createdSessionIds = new ArrayList<>();

  /** 이 테스트가 만드는 과정의 표식. 다른 테스트는 이 값을 쓰지 않는다. */
  private static final String MARK_CATEGORY = "TEST";

  private static final String MARK_DESCRIPTION = "NFR-01";

  /**
   * 이전 실행이 중간에 끊겨(타임아웃, 강제 종료) 남긴 이 테스트의 데이터를 먼저 지운다. 남은 과정이 있으면 과정 수를 세는 다른 테스트(CourseSearchTest)가
   * 깨진다.
   */
  @BeforeEach
  void removeLeftoversOfPreviousRuns() {
    String courses = "SELECT id FROM course WHERE category = ? AND description = ?";
    jdbcTemplate.update(
        "DELETE FROM enrollment WHERE session_id IN (SELECT id FROM course_session WHERE course_id IN ("
            + courses
            + "))",
        MARK_CATEGORY,
        MARK_DESCRIPTION);
    jdbcTemplate.update(
        "DELETE FROM course_session WHERE course_id IN (" + courses + ")",
        MARK_CATEGORY,
        MARK_DESCRIPTION);
    jdbcTemplate.update(
        "DELETE FROM course WHERE category = ? AND description = ?",
        MARK_CATEGORY,
        MARK_DESCRIPTION);
  }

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
  void 정원_1에_서로_다른_직원_100명이_동시에_신청하면_1명_확정_99명_대기가_된다() throws Exception {
    Long sessionId = createSession(1);
    Result result = new Result();

    List<Task> tasks = new ArrayList<>();
    for (int i = 0; i < 100; i++) {
      final long employeeId = EMPLOYEE_ID_BASE + i;
      tasks.add(() -> enrollmentCommandService.enroll(sessionId, employeeId));
    }
    runConcurrently(tasks, result);

    assertThat(result.unexpected).isEmpty();
    assertThat(result.success.get()).isEqualTo(100);
    assertThat(result.responses).hasSize(100);
    List<EnrollmentResponse> confirmed = new ArrayList<>();
    Set<Integer> waitingNumbers = new HashSet<>();
    for (EnrollmentResponse r : result.responses) {
      if (r.getStatus() == EnrollmentStatus.CONFIRMED) {
        confirmed.add(r);
      } else {
        assertThat(r.getStatus()).isEqualTo(EnrollmentStatus.WAITING);
        waitingNumbers.add(r.getWaitingNumber());
      }
    }
    assertThat(confirmed).hasSize(1);
    // 대기 순번 1~99가 모두 다르다 (FR-05, D-15).
    assertThat(waitingNumbers).hasSize(99);
    assertThat(Collections.min(waitingNumbers)).isEqualTo(1);
    assertThat(Collections.max(waitingNumbers)).isEqualTo(99);
    // id 오름차순(등록 순)으로 보면 순번이 1, 2, ..., 99 순서다 (createdAt 동률 시 id 타이브레이커).
    List<EnrollmentResponse> waitingById = new ArrayList<>();
    for (EnrollmentResponse r : result.responses) {
      if (r.getStatus() == EnrollmentStatus.WAITING) {
        waitingById.add(r);
      }
    }
    waitingById.sort(Comparator.comparing(EnrollmentResponse::getId));
    for (int i = 0; i < waitingById.size(); i++) {
      assertThat(waitingById.get(i).getWaitingNumber()).isEqualTo(i + 1);
    }
    assertThat(confirmedCount(sessionId)).isEqualTo(1);
    assertThat(confirmedRows(sessionId)).isEqualTo(1);
    assertThat(waitingRows(sessionId)).isEqualTo(99);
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

  @Test
  void 신청과_과정_종료가_섞여도_확정_인원이_어긋나지_않는다() throws Exception {
    Long sessionId = createSession(100);
    Long courseId = courseIdOf(sessionId);
    Result result = new Result();
    AtomicInteger closeSuccess = new AtomicInteger();

    List<Task> tasks = new ArrayList<>();
    for (int i = 0; i < 50; i++) {
      final long employeeId = EMPLOYEE_ID_BASE + i;
      tasks.add(() -> enrollmentCommandService.enroll(sessionId, employeeId));
      if (i == 25) {
        // 종료는 이미 종료여도 성공이다. 회차 락이 없으면 확정 인원 UPDATE가 덮어써진다 (W1).
        tasks.add(
            () -> {
              courseCommandService.closeCourse(courseId);
              closeSuccess.incrementAndGet();
              return null;
            });
      }
    }
    runConcurrently(tasks, result);

    assertThat(result.unexpected).isEmpty();
    assertThat(closeSuccess.get()).isEqualTo(1);
    // 종료 이후 신청은 SESSION_CLOSED로 거절된다. 성공 + 거절 = 신청 수.
    assertThat(result.success.get() + result.count("SESSION_CLOSED")).isEqualTo(50);
    assertThat(confirmedCount(sessionId)).isEqualTo(confirmedRows(sessionId));
    assertThat(confirmedCount(sessionId)).isEqualTo(result.success.get());
  }

  @Test
  void 확정자_취소와_새_신청이_동시에_와도_자리는_대기_1순위가_채운다() throws Exception {
    Seed seed = seedSession(1, 1, 5);
    Long sessionId = seed.sessionId;
    Result result = new Result();

    List<Task> tasks = new ArrayList<>();
    tasks.add(() -> enrollmentCommandService.cancel(seed.confirmedIds.get(0), EMPLOYEE_ID_BASE));
    int newEnrolls = POOL_SIZE - 1;
    for (int i = 0; i < newEnrolls; i++) {
      final long employeeId = NEW_EMPLOYEE_BASE + i;
      tasks.add(() -> enrollmentCommandService.enroll(sessionId, employeeId));
    }
    // 총 스레드 수 = POOL_SIZE. 모두 회차 락 대기에 들어간 뒤 풀어 겹침을 보장한다.
    runConcurrently(tasks, result, lockGate(sessionId, tasks.size()));

    assertThat(result.unexpected).isEmpty();
    assertThat(result.success.get()).isEqualTo(1 + newEnrolls);
    int newWaiting = 0;
    for (EnrollmentResponse r : result.responses) {
      if (r.getStatus() == EnrollmentStatus.WAITING) {
        newWaiting++;
      } else {
        // 취소 응답뿐이어야 한다. 자리는 승급으로 채워지므로 새 신청이 확정될 수 없다.
        assertThat(r.getStatus()).isEqualTo(EnrollmentStatus.CANCELLED);
      }
    }
    assertThat(newWaiting).isEqualTo(newEnrolls);
    assertThat(confirmedCount(sessionId)).isEqualTo(1);
    assertThat(confirmedRows(sessionId)).isEqualTo(1);
    assertThat(waitingRows(sessionId)).isEqualTo(4 + newWaiting);
    assertThat(confirmedIds(sessionId)).containsExactly(seed.waitingIds.get(0));
  }

  @Test
  void 확정자_3명이_동시에_취소하면_대기_앞_3명이_확정된다() throws Exception {
    Seed seed = seedSession(3, 3, 10);
    Long sessionId = seed.sessionId;
    Result result = new Result();

    List<Task> tasks = new ArrayList<>();
    for (int i = 0; i < 3; i++) {
      final int n = i;
      tasks.add(
          () -> enrollmentCommandService.cancel(seed.confirmedIds.get(n), EMPLOYEE_ID_BASE + n));
    }
    runConcurrently(tasks, result, lockGate(sessionId, tasks.size()));

    assertThat(result.unexpected).isEmpty();
    assertThat(result.success.get()).isEqualTo(3);
    assertThat(confirmedCount(sessionId)).isEqualTo(3);
    assertThat(confirmedRows(sessionId)).isEqualTo(3);
    assertThat(waitingRows(sessionId)).isEqualTo(7);
    // seed.waitingIds는 created_at, id 순이다. 앞 3명이 확정이어야 한다.
    assertThat(confirmedIds(sessionId))
        .containsExactlyInAnyOrderElementsOf(seed.waitingIds.subList(0, 3));
  }

  /**
   * updateSession의 락 제거는 리스너 재잠금과 기존 "신청과 관리자 회차 수정" 시나리오가 잡는다. 이 시나리오는 정원 증가 후 자리가 있는데 대기자가 남는 상태가
   * 없음(명세 5.5)을 검증한다.
   */
  @Test
  void 정원_증가와_새_신청이_동시에_와도_자리가_남았는데_대기자가_있는_상태는_없다() throws Exception {
    Seed seed = seedSession(5, 5, 10);
    Long sessionId = seed.sessionId;
    Result result = new Result();
    AtomicInteger updateSuccess = new AtomicInteger();
    LocalDate startDate = LocalDate.now().plusDays(7);

    List<Task> tasks = new ArrayList<>();
    tasks.add(
        () -> {
          courseCommandService.updateSession(
              sessionId, new SessionRequest(startDate, ORIGINAL_PLACE, 10));
          updateSuccess.incrementAndGet();
          return null;
        });
    for (int i = 0; i < 20; i++) {
      final long employeeId = NEW_EMPLOYEE_BASE + i;
      tasks.add(() -> enrollmentCommandService.enroll(sessionId, employeeId));
    }
    runConcurrently(tasks, result);

    assertThat(result.unexpected).isEmpty();
    assertThat(updateSuccess.get()).isEqualTo(1);
    assertThat(result.success.get()).isEqualTo(20);
    int capacity =
        jdbcTemplate.queryForObject(
            "SELECT capacity FROM course_session WHERE id = ?", Integer.class, sessionId);
    assertThat(capacity).isEqualTo(10);
    assertThat(confirmedCount(sessionId)).isEqualTo(confirmedRows(sessionId));
    // 명세 5.5: 정원 10이 모두 차고(기존 확정 5 + 승급 5), 남은 대기 = 시드 5 + 신청 20 = 25.
    // 증가·신청 순서와 무관하게 같은 값이다(자리가 있는데 대기자가 남는 상태가 없다).
    assertThat(confirmedRows(sessionId)).isEqualTo(10);
    assertThat(waitingRows(sessionId)).isEqualTo(25);
  }

  @Test
  void 같은_확정_신청을_8개_스레드가_동시에_취소하면_1건만_성공하고_승급은_1명이다() throws Exception {
    int threads = POOL_SIZE;
    Seed seed = seedSession(1, 1, 2);
    Long sessionId = seed.sessionId;
    Long enrollmentId = seed.confirmedIds.get(0);
    Result result = new Result();

    List<Task> tasks = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      tasks.add(() -> enrollmentCommandService.cancel(enrollmentId, EMPLOYEE_ID_BASE));
    }
    // 겹침 보장: lockGate가 회차 행 락을 먼저 잡고, 모든 취소 스레드가 락 없는 findById를 마친 뒤
    // 회차 락 대기에 들어간 것을 확인하고서 락을 푼다.
    runConcurrently(tasks, result, lockGate(sessionId, threads));

    assertThat(result.unexpected).isEmpty();
    assertThat(result.success.get()).isEqualTo(1);
    assertThat(result.count("NOT_CANCELLABLE")).isEqualTo(threads - 1);
    // 감소 1 + 승급 1이라 확정 인원은 그대로다.
    assertThat(confirmedCount(sessionId)).isEqualTo(1);
    assertThat(confirmedRows(sessionId)).isEqualTo(1);
    assertThat(confirmedIds(sessionId)).containsExactly(seed.waitingIds.get(0));
    assertThat(waitingRows(sessionId)).isEqualTo(1);
    assertThat(statusOf(enrollmentId)).isEqualTo("CANCELLED");
  }

  /**
   * 같은 직원 5명을 담은 수료 요청 2개가 동시에 오면 각 직원은 정확히 한 요청에서만 수료되고 다른 요청에서는 ALREADY_COMPLETED다. 확정 인원은 그대로다
   * (FR-08, D-26, NFR-01). 변이 확인: complete의 findByIdForUpdate를 findById로 바꾸면 실패해야 한다.
   */
  @Test
  void 같은_직원들의_수료_요청_2개가_동시에_와도_각_직원은_한_요청에서만_수료된다() throws Exception {
    Long sessionId = createSession(5, LocalDate.now(ZoneId.of("Asia/Seoul")));
    List<Long> employeeIds = new ArrayList<>();
    for (int i = 0; i < 5; i++) {
      employeeIds.add(EMPLOYEE_ID_BASE + i);
      insertEnrollment(
          sessionId, EMPLOYEE_ID_BASE + i, "CONFIRMED", LocalDateTime.now().minusDays(1));
    }
    jdbcTemplate.update("UPDATE course_session SET confirmed_count = 5 WHERE id = ?", sessionId);
    Result result = new Result();
    ConcurrentLinkedQueue<CompletionResult> results = new ConcurrentLinkedQueue<>();

    List<Task> tasks = new ArrayList<>();
    for (int i = 0; i < 2; i++) {
      tasks.add(
          () -> {
            CompletionResult r =
                rosterService.complete(sessionId, new CompletionRequest(employeeIds));
            results.add(r);
            return r;
          });
    }
    runConcurrently(tasks, result, lockGate(sessionId, tasks.size()));

    assertThat(result.unexpected).isEmpty();
    assertThat(results).hasSize(2);
    int completedTotal = 0;
    for (CompletionResult r : results) {
      completedTotal += r.getCompleted().size();
    }
    assertThat(completedTotal).isEqualTo(5);
    for (Long employeeId : employeeIds) {
      int completedIn = 0;
      int failedIn = 0;
      for (CompletionResult r : results) {
        if (r.getCompleted().contains(employeeId)) {
          completedIn++;
        }
        for (CompletionResult.Failure f : r.getFailed()) {
          if (f.getEmployeeId().equals(employeeId)) {
            assertThat(f.getReason()).isEqualTo(CompletionFailure.ALREADY_COMPLETED);
            failedIn++;
          }
        }
      }
      assertThat(completedIn).as("수료된 요청 수 employee=" + employeeId).isEqualTo(1);
      assertThat(failedIn).as("실패한 요청 수 employee=" + employeeId).isEqualTo(1);
    }
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM enrollment WHERE session_id = ? AND status = 'COMPLETED'",
                Integer.class,
                sessionId))
        .isEqualTo(5);
    // D-26: 수료는 확정 인원 카운터를 바꾸지 않는다.
    assertThat(confirmedCount(sessionId)).isEqualTo(5);
  }

  // ---- 헬퍼 ----

  /** 결과 집계. 여러 스레드가 쓰므로 스레드 안전한 컬렉션만 쓴다. */
  private static class Result {
    final AtomicInteger success = new AtomicInteger();
    final Map<String, AtomicInteger> conflicts = new ConcurrentHashMap<>();
    final ConcurrentLinkedQueue<Throwable> unexpected = new ConcurrentLinkedQueue<>();
    final ConcurrentLinkedQueue<EnrollmentResponse> responses = new ConcurrentLinkedQueue<>();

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
    runConcurrently(tasks, result, CountDownLatch::countDown);
  }

  /** 출발 시점을 gate가 정한다. gate는 준비가 끝난 뒤 메인 스레드에서 호출되며, start를 내려야 스레드가 출발한다. */
  private interface Gate {
    void open(CountDownLatch start) throws Exception;
  }

  private void runConcurrently(List<Task> tasks, Result result, Gate gate) throws Exception {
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
                  if (value instanceof EnrollmentResponse) {
                    result.responses.add((EnrollmentResponse) value);
                  }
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
      gate.open(start);
      assertThat(done.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).as("모든 작업 완료").isTrue();
    } finally {
      pool.shutdownNow();
    }
  }

  private String statusOf(Long enrollmentId) {
    return jdbcTemplate.queryForObject(
        "SELECT status FROM enrollment WHERE id = ?", String.class, enrollmentId);
  }

  /**
   * 회차 행 락을 별도 트랜잭션에서 먼저 잡은 채 스레드를 출발시키고, waiters개가 락 대기에 들어간 것을 확인한 뒤 락을 푼다. waiters는 스레드 수와 같아야
   * 하며, 회차 락을 잡지 않는 스레드가 있으면 대기 수가 모자라 타임아웃으로 실패한다.
   */
  private Gate lockGate(Long sessionId, int waiters) {
    return start ->
        new TransactionTemplate(transactionManager)
            .execute(
                status -> {
                  jdbcTemplate.queryForObject(
                      "SELECT id FROM course_session WHERE id = ? FOR UPDATE",
                      Long.class,
                      sessionId);
                  start.countDown();
                  try {
                    awaitLockWaiters(waiters);
                  } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                  }
                  return null;
                });
  }

  /**
   * 락을 기다리는 다른 커넥션이 count개 이상 될 때까지 기다린다. DB 전체의 Lock 대기를 센다 — 테스트 직렬 실행 전제. (query 조건으로 좁히면
   * PostgreSQL 18에서 락 대기 백엔드의 query가 비어 보여 모든 대기가 걸러지므로 좁히지 않는다.)
   */
  private void awaitLockWaiters(int count) throws InterruptedException {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (System.nanoTime() < deadline) {
      Integer waiting =
          jdbcTemplate.queryForObject(
              "SELECT COUNT(*) FROM pg_stat_activity WHERE datname = current_database() "
                  + "AND wait_event_type = 'Lock' AND pid <> pg_backend_pid()",
              Integer.class);
      if (waiting != null && waiting >= count) {
        return;
      }
      Thread.sleep(20);
    }
    throw new IllegalStateException("락 대기 스레드가 " + count + "개에 이르지 못했다");
  }

  private static class Seed {
    Long sessionId;
    final List<Long> confirmedIds = new ArrayList<>();
    /** created_at, id 오름차순(대기 순서). */
    final List<Long> waitingIds = new ArrayList<>();
  }

  /** 회차와 확정·대기 신청을 JDBC로 직접 채운다. 확정자는 EMPLOYEE_ID_BASE+i, 대기자는 WAITING_EMPLOYEE_BASE+i. */
  private Seed seedSession(int capacity, int confirmed, int waiting) {
    Seed seed = new Seed();
    seed.sessionId = createSession(capacity);
    LocalDateTime base = LocalDateTime.now().minusDays(1);
    for (int i = 0; i < confirmed; i++) {
      seed.confirmedIds.add(
          insertEnrollment(seed.sessionId, EMPLOYEE_ID_BASE + i, "CONFIRMED", base.plusMinutes(i)));
    }
    for (int i = 0; i < waiting; i++) {
      seed.waitingIds.add(
          insertEnrollment(
              seed.sessionId,
              WAITING_EMPLOYEE_BASE + i,
              "WAITING",
              base.plusHours(1).plusMinutes(i)));
    }
    jdbcTemplate.update(
        "UPDATE course_session SET confirmed_count = ? WHERE id = ?", confirmed, seed.sessionId);
    return seed;
  }

  private Long insertEnrollment(Long sessionId, long employeeId, String status, LocalDateTime at) {
    return jdbcTemplate.queryForObject(
        "INSERT INTO enrollment (session_id, employee_id, status, created_at) "
            + "VALUES (?, ?, ?, ?) RETURNING id",
        Long.class,
        sessionId,
        employeeId,
        status,
        Timestamp.valueOf(at));
  }

  private List<Long> confirmedIds(Long sessionId) {
    return jdbcTemplate.queryForList(
        "SELECT id FROM enrollment WHERE session_id = ? AND status = 'CONFIRMED' ORDER BY id",
        Long.class,
        sessionId);
  }

  private Long createSession(int capacity) {
    return createSession(capacity, LocalDate.now().plusDays(7));
  }

  private Long createSession(int capacity, LocalDate startDate) {
    Course course =
        courseRepository.save(new Course("동시성 테스트 과정", MARK_CATEGORY, MARK_DESCRIPTION));
    createdCourseIds.add(course.getId());
    CourseSession session =
        courseSessionRepository.save(
            new CourseSession(course, startDate, ORIGINAL_PLACE, capacity));
    createdSessionIds.add(session.getId());
    return session.getId();
  }

  private Long courseIdOf(Long sessionId) {
    return jdbcTemplate.queryForObject(
        "SELECT course_id FROM course_session WHERE id = ?", Long.class, sessionId);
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

  private int waitingRows(Long sessionId) {
    return jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM enrollment WHERE session_id = ? AND status = 'WAITING'",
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
