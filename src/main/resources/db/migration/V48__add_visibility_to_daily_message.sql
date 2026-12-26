-- V48: 하루 덕담 공개 상태(PRIVATE·TESTER_ONLY·PUBLIC). 기존 덕담은 PUBLIC으로 시작한다
-- daily_message의 FK 자식 테이블(daily_message_comment)까지 메타데이터 락을 잡으므로 대기를 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE daily_message
    ADD COLUMN visibility VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
    ALGORITHM = INSTANT;

SET SESSION lock_wait_timeout = DEFAULT;
