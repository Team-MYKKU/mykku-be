-- V43: 이벤트 공개 상태(PRIVATE·TESTER_ONLY·PUBLIC). 기존 이벤트는 PUBLIC으로 시작한다
-- event의 FK 자식 테이블(event_image·event_participation·event_winner·event_winner_announcement·
-- event_attendance·event_entry)까지 메타데이터 락을 잡으므로 대기를 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE event
    ADD COLUMN visibility VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
    ALGORITHM = INSTANT;

SET SESSION lock_wait_timeout = DEFAULT;
