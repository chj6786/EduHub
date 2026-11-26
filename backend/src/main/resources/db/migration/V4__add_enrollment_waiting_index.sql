-- FR-05·06(D-15): 회차별 대기 순번 계산과 대기 1순위 조회
CREATE INDEX idx_enrollment_session_waiting ON enrollment (session_id, created_at, id) WHERE status = 'WAITING';
