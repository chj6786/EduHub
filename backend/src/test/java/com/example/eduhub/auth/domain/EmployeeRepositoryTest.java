package com.example.eduhub.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;

/** Flyway V3와 ddl-auto=validate로 엔티티·스키마 일치와 제약을 확인한다 (NFR-03). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class EmployeeRepositoryTest {

  @Autowired private EmployeeRepository employeeRepository;

  @Autowired private TestEntityManager entityManager;

  @Test
  void saveAndFind_byEmployeeNo() {
    employeeRepository.saveAndFlush(new Employee("T-0001", "테스터", "hash", EmployeeRole.ADMIN));
    entityManager.clear();

    Employee found =
        employeeRepository.findByEmployeeNo("T-0001").orElseThrow(IllegalStateException::new);

    assertThat(found.getId()).isNotNull();
    assertThat(found.getName()).isEqualTo("테스터");
    assertThat(found.getPasswordHash()).isEqualTo("hash");
    assertThat(found.getRole()).isEqualTo(EmployeeRole.ADMIN);
    assertThat(employeeRepository.existsByEmployeeNo("T-0001")).isTrue();
    assertThat(employeeRepository.existsByEmployeeNo("T-9999")).isFalse();
    assertThat(employeeRepository.findByEmployeeNo("T-9999")).isEmpty();
  }

  @Test
  void duplicateEmployeeNo_violatesUniqueConstraint() {
    employeeRepository.saveAndFlush(new Employee("T-0002", "가", "hash", EmployeeRole.EMPLOYEE));

    assertThatThrownBy(
            () ->
                employeeRepository.saveAndFlush(
                    new Employee("T-0002", "나", "hash", EmployeeRole.EMPLOYEE)))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasStackTraceContaining("uk_employee_employee_no");
  }

  @Test
  void invalidRole_violatesCheckConstraint() {
    assertThatThrownBy(
            () ->
                entityManager
                    .getEntityManager()
                    .createNativeQuery(
                        "INSERT INTO employee (employee_no, name, password_hash, role) "
                            + "VALUES ('T-0003', '다', 'hash', 'GUEST')")
                    .executeUpdate())
        .hasStackTraceContaining("ck_employee_role");
  }
}
