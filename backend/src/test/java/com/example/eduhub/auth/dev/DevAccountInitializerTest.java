package com.example.eduhub.auth.dev;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.eduhub.auth.domain.Employee;
import com.example.eduhub.auth.domain.EmployeeRepository;
import com.example.eduhub.auth.domain.EmployeeRole;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** dev 계정 생성의 멱등성, 역할, 해시 저장, 빈 비밀번호 처리를 확인한다 (NFR-03, D-14). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class DevAccountInitializerTest {

  private static final String[] EMPLOYEE_NOS = {"E1001", "E1002", "A0001"};

  @Autowired private EmployeeRepository employeeRepository;

  private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

  private long countOf(String employeeNo) {
    long count = 0;
    for (Employee e : employeeRepository.findAll()) {
      if (employeeNo.equals(e.getEmployeeNo())) {
        count++;
      }
    }
    return count;
  }

  @Test
  void createAccounts_isIdempotentAndStoresHash() {
    String password = UUID.randomUUID().toString();
    DevAccountInitializer initializer =
        new DevAccountInitializer(employeeRepository, passwordEncoder, password);

    initializer.createAccounts();
    initializer.createAccounts();

    for (String no : EMPLOYEE_NOS) {
      assertThat(countOf(no)).isEqualTo(1);
    }
    Employee admin =
        employeeRepository.findByEmployeeNo("A0001").orElseThrow(IllegalStateException::new);
    Employee e1 =
        employeeRepository.findByEmployeeNo("E1001").orElseThrow(IllegalStateException::new);
    Employee e2 =
        employeeRepository.findByEmployeeNo("E1002").orElseThrow(IllegalStateException::new);
    assertThat(admin.getRole()).isEqualTo(EmployeeRole.ADMIN);
    assertThat(e1.getRole()).isEqualTo(EmployeeRole.EMPLOYEE);
    assertThat(e2.getRole()).isEqualTo(EmployeeRole.EMPLOYEE);
    for (Employee e : new Employee[] {admin, e1, e2}) {
      assertThat(e.getPasswordHash()).isNotEqualTo(password);
      assertThat(passwordEncoder.matches(password, e.getPasswordHash())).isTrue();
    }
  }

  /** 최종 리뷰 W2: 프로필과 명시적 켜기 플래그가 모두 붙어 있어야 운영에서 ADMIN 계정이 생기지 않는다. */
  @Test
  void class_requiresDevProfileAndExplicitFlag() {
    Profile profile = DevAccountInitializer.class.getAnnotation(Profile.class);
    ConditionalOnProperty conditional =
        DevAccountInitializer.class.getAnnotation(ConditionalOnProperty.class);

    assertThat(profile).isNotNull();
    assertThat(profile.value()).containsExactly("dev");
    assertThat(conditional).isNotNull();
    assertThat(conditional.name()).containsExactly("eduhub.dev.accounts-enabled");
    assertThat(conditional.havingValue()).isEqualTo("true");
    assertThat(conditional.matchIfMissing()).isFalse();
  }

  @Test
  void createAccounts_blankPassword_createsNothing() {
    new DevAccountInitializer(employeeRepository, passwordEncoder, "").createAccounts();

    for (String no : EMPLOYEE_NOS) {
      assertThat(countOf(no)).isZero();
    }
  }
}
