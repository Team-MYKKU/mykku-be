-- V36: 게시판별 글 최신순 목록·건수·조건 삭제용 복합 인덱스 (온라인 DDL, 기존 idx_feed_board_id는 그대로 둔다)
-- 시작·끝의 메타데이터 락을 긴 트랜잭션 뒤에서 무기한 기다리지 않도록 이 세션의 대기를 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE feed
    ADD INDEX idx_feed_board_id_created_at_id (board_id, created_at, id),
    ALGORITHM = INPLACE,
    LOCK = NONE;

SET SESSION lock_wait_timeout = DEFAULT;
