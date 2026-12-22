-- V45: 이벤트 당첨 수상 소감. 기존 당첨 행은 빈 문자열(소감 없음)로 시작한다
-- event_winner를 읽거나 쓰는 열린 트랜잭션이 있으면 메타데이터 락을 기다리고 뒤 요청도 줄을 서므로 대기를 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE event_winner
    ADD COLUMN acceptance_speech VARCHAR(1000) NOT NULL DEFAULT '',
    ALGORITHM = INSTANT;

SET SESSION lock_wait_timeout = DEFAULT;
