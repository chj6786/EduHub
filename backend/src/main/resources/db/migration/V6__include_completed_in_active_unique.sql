-- FR-08, D-29: 수료(COMPLETED)도 자리를 차지하는 신청으로 본다.
-- 수료자가 같은 회차에 다시 신청해 자리를 2개 차지하는 일을 막는다. V2는 수정하지 않고 같은 이름으로 다시 만든다
-- (애플리케이션의 제약 이름 판별 ALREADY_ENROLLED가 그대로 동작해야 한다).
DROP INDEX ux_enrollment_session_employee_active;

CREATE UNIQUE INDEX ux_enrollment_session_employee_active
    ON enrollment (session_id, employee_id)
    WHERE status IN ('CONFIRMED', 'WAITING', 'COMPLETED');
