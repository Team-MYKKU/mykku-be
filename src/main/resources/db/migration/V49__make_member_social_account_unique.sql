-- V49: 같은 소셜 계정(provider, social_id)의 회원 행이 둘 생기지 않도록 V38의 비유니크 인덱스를 UNIQUE 인덱스로 바꾼다 (BUG-01)
-- EMAIL 회원은 social_id가 NULL이라 이 제약에 걸리지 않는다. 같은 값의 행이 이미 있으면 ALTER 전체가 1062로 실패하고 인덱스는 그대로 남는다
-- 시작·끝의 메타데이터 락을 긴 트랜잭션 뒤에서 무기한 기다리지 않도록 이 세션의 대기를 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE member
    DROP INDEX idx_member_provider_social_id,
    ADD UNIQUE INDEX uk_member_provider_social_id (provider, social_id),
    ALGORITHM = INPLACE,
    LOCK = NONE;

SET SESSION lock_wait_timeout = DEFAULT;
