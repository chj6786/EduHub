package com.example.eduhub.auth.dev;

import com.example.eduhub.auth.domain.Employee;
import com.example.eduhub.auth.domain.EmployeeRepository;
import com.example.eduhub.auth.domain.EmployeeRole;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * dev 프로필 기동 시 개발용 계정 3개를 만든다 (NFR-03, D-14). 비밀번호는 환경 변수에서만 읽고 코드·로그에 남기지 않는다. 값이 비어 있으면 계정을 만들지
 * 않고 경고만 남긴다.
 */
@Component
@Profile("dev")
// 최종 리뷰 W2: 프로필을 빠뜨려 dev가 기본으로 켜져도, 플래그(환경 변수)를 명시적으로 켜지 않으면 ADMIN 계정이 생기지 않는다.
@ConditionalOnProperty(name = "eduhub.dev.accounts-enabled", havingValue = "true")
public class DevAccountInitializer implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DevAccountInitializer.class);

  private final EmployeeRepository employeeRepository;
  private final PasswordEncoder passwordEncoder;
  private final String password;

  public DevAccountInitializer(
      EmployeeRepository employeeRepository,
      PasswordEncoder passwordEncoder,
      @Value("${eduhub.dev.password:}") String password) {
    this.employeeRepository = employeeRepository;
    this.passwordEncoder = passwordEncoder;
    this.password = password;
  }

  @Override
  public void run(ApplicationArguments args) {
    createAccounts();
  }

  /** 없는 사번만 만든다. 재기동해도 중복이 생기지 않는다. */
  @Transactional
  public void createAccounts() {
    if (password == null || password.isEmpty()) {
      log.warn("EDUHUB_DEV_PASSWORD가 비어 있어 dev 계정을 만들지 않는다.");
      return;
    }
    String hash = passwordEncoder.encode(password);
    List<String> created = new ArrayList<String>();
    createIfAbsent("E1001", "김사원", EmployeeRole.EMPLOYEE, hash, created);
    createIfAbsent("E1002", "이사원", EmployeeRole.EMPLOYEE, hash, created);
    createIfAbsent("A0001", "박관리", EmployeeRole.ADMIN, hash, created);
    log.info("dev 계정 {}개 생성: {}", created.size(), created);
  }

  private void createIfAbsent(
      String employeeNo, String name, EmployeeRole role, String hash, List<String> created) {
    if (!employeeRepository.existsByEmployeeNo(employeeNo)) {
      employeeRepository.save(new Employee(employeeNo, name, hash, role));
      created.add(employeeNo);
    }
  }
}
