package com.example.eduhub.auth.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** 직원 조회 (NFR-03). */
public interface EmployeeRepository extends JpaRepository<Employee, Long> {

  Optional<Employee> findByEmployeeNo(String employeeNo);

  boolean existsByEmployeeNo(String employeeNo);
}
