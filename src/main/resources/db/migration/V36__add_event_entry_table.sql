-- V36: 이벤트 응모 기록 테이블 (이벤트·회원당 1행)
CREATE TABLE event_entry (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    event_id BIGINT NOT NULL,
    member_id BIGINT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_event_entry_event_member UNIQUE (event_id, member_id),
    INDEX idx_event_entry_member_id (member_id),
    CONSTRAINT fk_event_entry_event FOREIGN KEY (event_id) REFERENCES event(id) ON DELETE CASCADE,
    CONSTRAINT fk_event_entry_member FOREIGN KEY (member_id) REFERENCES member(id) ON DELETE SET NULL
);
