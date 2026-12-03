package com.example.eduhub.auth.domain;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;

/** 로그인 계정이 있는 직원 (NFR-03, D-10). 비밀번호는 BCrypt 해시로만 저장한다. */
@Entity
@Table(name = "employee")
public class Employee {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "employee_no", nullable = false, length = 20)
  private String employeeNo;

  @Column(nullable = false, length = 50)
  private String name;

  @Column(name = "password_hash", nullable = false, length = 100)
  private String passwordHash;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private EmployeeRole role;

  protected Employee() {}

  public Employee(String employeeNo, String name, String passwordHash, EmployeeRole role) {
    this.employeeNo = employeeNo;
    this.name = name;
    this.passwordHash = passwordHash;
    this.role = role;
  }

  public Long getId() {
    return id;
  }

  public String getEmployeeNo() {
    return employeeNo;
  }

  public String getName() {
    return name;
  }

  public String getPasswordHash() {
    return passwordHash;
  }

  public EmployeeRole getRole() {
    return role;
  }
}
