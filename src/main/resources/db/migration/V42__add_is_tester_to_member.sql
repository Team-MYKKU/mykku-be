-- V42: 어드민이 지정하는 테스터 회원. 기존 회원은 모두 테스터가 아니다
-- member는 FK 자식 테이블이 많아 ALTER가 그 테이블들의 메타데이터 락까지 잡는다.
-- 긴 트랜잭션 뒤에서 무기한 기다리지 않도록 이 세션의 대기를 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE member
    ADD COLUMN is_tester BOOLEAN NOT NULL DEFAULT FALSE,
    ALGORITHM = INSTANT;

SET SESSION lock_wait_timeout = DEFAULT;
