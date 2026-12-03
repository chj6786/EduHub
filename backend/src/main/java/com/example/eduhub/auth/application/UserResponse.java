package com.example.eduhub.auth.application;

import com.example.eduhub.auth.domain.Employee;
import com.example.eduhub.auth.domain.EmployeeRole;

/** 로그인 사용자 응답 DTO (NFR-03). 비밀번호 해시는 포함하지 않는다. */
public class UserResponse {

  private final Long id;
  private final String employeeNo;
  private final String name;
  private final EmployeeRole role;

  public UserResponse(Long id, String employeeNo, String name, EmployeeRole role) {
    this.id = id;
    this.employeeNo = employeeNo;
    this.name = name;
    this.role = role;
  }

  public static UserResponse from(Employee employee) {
    return new UserResponse(
        employee.getId(), employee.getEmployeeNo(), employee.getName(), employee.getRole());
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

  public EmployeeRole getRole() {
    return role;
  }
}
