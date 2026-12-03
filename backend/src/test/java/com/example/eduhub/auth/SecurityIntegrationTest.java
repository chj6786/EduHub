package com.example.eduhub.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.eduhub.auth.application.LoginRequest;
import com.example.eduhub.auth.domain.Employee;
import com.example.eduhub.auth.domain.EmployeeRepository;
import com.example.eduhub.auth.domain.EmployeeRole;
import com.example.eduhub.course.domain.Course;
import com.example.eduhub.course.domain.CourseRepository;
import com.example.eduhub.course.domain.CourseSession;
import com.example.eduhub.course.domain.CourseSessionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 보안 통합 테스트 (NFR-03, D-10, D-11, D-13). 실제 로그인으로 토큰을 받아 Bearer 헤더로 쓴다. 비밀번호와 위조용 키는 실행 중 무작위로 만든다.
 * 데이터는 직접 만들고 @AfterEach에서 지운다(커밋되므로).
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityIntegrationTest {

  private static final SecureRandom RANDOM = new SecureRandom();

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper objectMapper;
  @Autowired private EmployeeRepository employeeRepository;
  @Autowired private CourseRepository courseRepository;
  @Autowired private CourseSessionRepository courseSessionRepository;
  @Autowired private PasswordEncoder passwordEncoder;
  @Autowired private JwtEncoder jwtEncoder;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final List<Long> employeeIds = new ArrayList<>();
  private final List<Long> courseIds = new ArrayList<>();

  private String password;
  private String courseTitle;
  private Employee employeeA;
  private Employee employeeB;
  private Employee admin;
  private Long sessionId;

  @BeforeEach
  void setUp() {
    password = UUID.randomUUID().toString();
    courseTitle = "IT 과정 " + shortId();
    employeeA = createEmployee("A", EmployeeRole.EMPLOYEE);
    employeeB = createEmployee("B", EmployeeRole.EMPLOYEE);
    admin = createEmployee("ADM", EmployeeRole.ADMIN);

    Course course = courseRepository.save(new Course("보안 통합 테스트 과정", "TEST", "NFR-03"));
    courseIds.add(course.getId());
    CourseSession session =
        courseSessionRepository.save(
            new CourseSession(course, LocalDate.now().plusDays(7), "테스트 장소", 100));
    sessionId = session.getId();
  }

  /** FK 순서: enrollment, course_session, course, employee. 관리자 API로 만든 과정도 과정 기준으로 지운다. */
  @AfterEach
  void cleanUp() {
    for (Long id : courseIds) {
      jdbcTemplate.update(
          "DELETE FROM enrollment WHERE session_id IN "
              + "(SELECT id FROM course_session WHERE course_id = ?)",
          id);
      jdbcTemplate.update("DELETE FROM course_session WHERE course_id = ?", id);
      jdbcTemplate.update("DELETE FROM course WHERE id = ?", id);
    }
    // 인가가 깨져 401/403 요청이 과정을 만든 경우를 대비해, 이 실행 전용 제목과 정확히 일치하는 과정도 지운다.
    List<Long> leaked =
        jdbcTemplate.queryForList("SELECT id FROM course WHERE title = ?", Long.class, courseTitle);
    for (Long id : leaked) {
      jdbcTemplate.update(
          "DELETE FROM enrollment WHERE session_id IN "
              + "(SELECT id FROM course_session WHERE course_id = ?)",
          id);
      jdbcTemplate.update("DELETE FROM course_session WHERE course_id = ?", id);
      jdbcTemplate.update("DELETE FROM course WHERE id = ?", id);
    }
    for (Long id : employeeIds) {
      jdbcTemplate.update("DELETE FROM employee WHERE id = ?", id);
    }
    courseIds.clear();
    employeeIds.clear();
  }

  // 1
  @Test
  void 로그인에_성공하고_토큰으로_me를_조회한다() throws Exception {
    String body =
        mockMvc
            .perform(login(employeeA.getEmployeeNo(), password))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken", notNullValue()))
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.expiresIn").value(3600))
            .andExpect(jsonPath("$.user.employeeNo").value(employeeA.getEmployeeNo()))
            .andExpect(jsonPath("$.user.role").value("EMPLOYEE"))
            .andReturn()
            .getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
    String token = objectMapper.readTree(body).get("accessToken").asText();

    mockMvc
        .perform(get("/api/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(employeeA.getId()))
        .andExpect(jsonPath("$.employeeNo").value(employeeA.getEmployeeNo()));
  }

  // 2
  @Test
  void 로그인_실패는_사번_없음과_비밀번호_틀림의_응답이_같다() throws Exception {
    String noUser =
        mockMvc
            .perform(login("IT-NONE-" + shortId(), password))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
            .andReturn()
            .getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
    String wrongPw =
        mockMvc
            .perform(login(employeeA.getEmployeeNo(), UUID.randomUUID().toString()))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
            .andReturn()
            .getResponse()
            .getContentAsString(StandardCharsets.UTF_8);

    assertThat(noUser).isEqualTo(wrongPw);
  }

  // 3
  @Test
  void 로그인_요청_검증은_400이다() throws Exception {
    mockMvc
        .perform(
            post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"employeeNo\":\"\",\"password\":\"x\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.fieldErrors[*].field", hasItems("employeeNo")));
    mockMvc
        .perform(
            post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"employeeNo\":\"" + employeeA.getEmployeeNo() + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.fieldErrors[*].field", hasItems("password")));
  }

  // 4
  @Test
  void 토큰이_없으면_401이고_WWW_Authenticate가_있다() throws Exception {
    mockMvc
        .perform(get("/api/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
        .andExpect(header().string("WWW-Authenticate", startsWith("Bearer")));
  }

  // 5
  @Test
  void 다른_키로_서명한_토큰은_401이다() throws Exception {
    byte[] other = new byte[32];
    RANDOM.nextBytes(other);
    JwtEncoder forger =
        new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(other, "HmacSHA256")));
    Instant now = Instant.now();
    String token =
        encode(
            forger,
            String.valueOf(employeeA.getId()),
            "EMPLOYEE",
            now,
            now.plus(1, ChronoUnit.HOURS));

    mockMvc
        .perform(get("/api/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }

  // 6
  @Test
  void 만료된_토큰은_401이다() throws Exception {
    Instant now = Instant.now();
    String token =
        encode(
            jwtEncoder,
            String.valueOf(employeeA.getId()),
            "EMPLOYEE",
            now.minus(3, ChronoUnit.HOURS),
            now.minus(2, ChronoUnit.HOURS));
    assertValidTokenAccepted();

    mockMvc
        .perform(get("/api/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }

  // 7
  @Test
  void sub가_숫자가_아닌_토큰은_401이다() throws Exception {
    Instant now = Instant.now();
    String token = encode(jwtEncoder, "abc", "EMPLOYEE", now, now.plus(1, ChronoUnit.HOURS));
    assertValidTokenAccepted();

    mockMvc
        .perform(get("/api/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
  }

  // 8
  @Test
  void 신청자는_토큰의_사원이다() throws Exception {
    String token = loginToken(employeeA);

    mockMvc
        .perform(
            post("/api/v1/sessions/" + sessionId + "/enrollments")
                .header("Authorization", "Bearer " + token)
                .header("X-Employee-Id", String.valueOf(employeeB.getId()))
                .param("employeeId", String.valueOf(employeeB.getId())))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.employeeId").value(employeeA.getId()));

    Long stored =
        jdbcTemplate.queryForObject(
            "SELECT employee_id FROM enrollment WHERE session_id = ?", Long.class, sessionId);
    assertThat(stored).isEqualTo(employeeA.getId());
  }

  // 9
  @Test
  void 과정_등록은_관리자만_가능하다() throws Exception {
    String json = "{\"title\":\"" + courseTitle + "\",\"category\":\"TEST\"}";

    mockMvc
        .perform(
            post("/api/v1/admin/courses").contentType(MediaType.APPLICATION_JSON).content(json))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

    mockMvc
        .perform(
            post("/api/v1/admin/courses")
                .header("Authorization", "Bearer " + loginToken(employeeA))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));

    String created =
        mockMvc
            .perform(
                post("/api/v1/admin/courses")
                    .header("Authorization", "Bearer " + loginToken(admin))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(json))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
    courseIds.add(objectMapper.readTree(created).get("id").asLong());
  }

  // 10
  @Test
  void courses의_GET_외_메서드는_토큰없음_401_사원_403이다() throws Exception {
    mockMvc
        .perform(post("/api/v1/courses"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    mockMvc
        .perform(post("/api/v1/courses").header("Authorization", "Bearer " + loginToken(employeeA)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  // 11
  @Test
  void 회차_종료는_사원이_403이다() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/admin/sessions/" + sessionId + "/close")
                .header("Authorization", "Bearer " + loginToken(employeeA)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  // 12
  @Test
  void 공개_경로는_토큰_없이_200이다() throws Exception {
    mockMvc.perform(get("/api/v1/courses")).andExpect(status().isOk());
    mockMvc.perform(get("/api/health")).andExpect(status().isOk());
  }

  // ---- 헬퍼 ----

  private Employee createEmployee(String label, EmployeeRole role) {
    Employee e =
        employeeRepository.save(
            new Employee("IT-" + shortId(), "IT " + label, passwordEncoder.encode(password), role));
    employeeIds.add(e.getId());
    return e;
  }

  private static String shortId() {
    return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
  }

  private MockHttpServletRequestBuilder login(String employeeNo, String pw) throws Exception {
    return post("/api/auth/login")
        .contentType(MediaType.APPLICATION_JSON)
        .content(objectMapper.writeValueAsString(new LoginRequest(employeeNo, pw)));
  }

  private String loginToken(Employee e) throws Exception {
    String body =
        mockMvc
            .perform(login(e.getEmployeeNo(), password))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString(StandardCharsets.UTF_8);
    return objectMapper.readTree(body).get("accessToken").asText();
  }

  /**
   * 양성 대조: encode 헬퍼로 만든 정상 토큰(sub=A, EMPLOYEE, exp 미래)은 /api/me가 200이다. 헬퍼가 잘못돼 401이 공허하게 나오는 것을
   * 막는다.
   */
  private void assertValidTokenAccepted() throws Exception {
    Instant now = Instant.now();
    String ok =
        encode(
            jwtEncoder,
            String.valueOf(employeeA.getId()),
            "EMPLOYEE",
            now,
            now.plus(1, ChronoUnit.HOURS));
    mockMvc
        .perform(get("/api/me").header("Authorization", "Bearer " + ok))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(employeeA.getId()));
  }

  private static String encode(
      JwtEncoder encoder, String sub, String role, Instant issuedAt, Instant expiresAt) {
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .subject(sub)
            .claim("role", role)
            .issuedAt(issuedAt)
            .expiresAt(expiresAt)
            .build();
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
  }
}
