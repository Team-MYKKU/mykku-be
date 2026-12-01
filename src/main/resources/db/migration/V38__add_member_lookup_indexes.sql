-- V38: 회원 식별 조회(소셜 로그인 provider·social_id, 이메일 인증 email, 닉네임 중복 확인 nickname)용 비유니크 인덱스 (온라인 DDL, 컬럼 정의·콜레이션은 그대로 둔다)
-- 시작·끝의 메타데이터 락을 긴 트랜잭션 뒤에서 무기한 기다리지 않도록 이 세션의 대기를 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE member
    ADD INDEX idx_member_provider_social_id (provider, social_id),
    ADD INDEX idx_member_email (email),
    ADD INDEX idx_member_nickname (nickname),
    ALGORITHM = INPLACE,
    LOCK = NONE;

SET SESSION lock_wait_timeout = DEFAULT;
