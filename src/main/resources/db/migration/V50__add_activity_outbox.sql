-- V50: 칭호 활동 집계 아웃박스 (BUG-05)
-- 활동 요청 트랜잭션이 같은 커넥션으로 한 행씩 넣고(커밋된 활동만 남는다), 커밋 뒤 칭호 처리가 PK로 지운 경우에만 집계한다
-- 처리하지 못한 행(큐 포화·종료·처리 중 DB 예외)은 주기 작업이 다시 처리한다. UNIQUE·FK는 두지 않는다
CREATE TABLE activity_outbox (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    member_id BIGINT NOT NULL,
    activity_type VARCHAR(50) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    INDEX idx_activity_outbox_member_id (member_id)
);
