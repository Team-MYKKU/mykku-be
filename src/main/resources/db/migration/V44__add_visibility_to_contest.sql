-- V44: 콘테스트 공개 상태(PRIVATE·TESTER_ONLY·PUBLIC). 기존 콘테스트는 PUBLIC으로 시작한다
-- contest의 FK 자식 테이블(contest_image·contest_tag·contest_winner·contest_participation·
-- contest_winner_announcement)까지 메타데이터 락을 잡으므로 대기를 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE contest
    ADD COLUMN visibility VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
    ALGORITHM = INSTANT;

SET SESSION lock_wait_timeout = DEFAULT;
