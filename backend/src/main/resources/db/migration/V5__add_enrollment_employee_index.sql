-- FR-07: 사원별 신청 내역 최신순 조회
CREATE INDEX idx_enrollment_employee_created ON enrollment (employee_id, created_at DESC, id DESC);
