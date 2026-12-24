-- V45: 이벤트 당첨 수상 소감. 기존 당첨 행은 빈 문자열(소감 없음)로 시작한다
-- event_winner를 읽거나 쓴, 또는 FK 부모(event·event_participation) 행을 고치거나 지운 열린 트랜잭션을 기다리므로 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE event_winner
    ADD COLUMN acceptance_speech VARCHAR(1000) NOT NULL DEFAULT '',
    ALGORITHM = INSTANT;

SET SESSION lock_wait_timeout = DEFAULT;
