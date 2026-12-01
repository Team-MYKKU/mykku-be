-- V39: 같은 FCM token 조회(findByToken·deleteByToken)의 전체 스캔을 없애는 token 비유니크 인덱스 (온라인 DDL, 기존 인덱스·제약은 그대로 둔다)
-- 시작·끝의 메타데이터 락을 긴 트랜잭션 뒤에서 무기한 기다리지 않도록 이 세션의 대기를 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE fcm_token
    ADD INDEX idx_fcm_token_token (token),
    ALGORITHM = INPLACE,
    LOCK = NONE;

SET SESSION lock_wait_timeout = DEFAULT;
