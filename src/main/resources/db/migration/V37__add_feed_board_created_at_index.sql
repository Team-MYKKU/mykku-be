-- V37: 게시판별 글 최신순 목록·건수·조건 삭제용 복합 인덱스 (온라인 DDL, 기존 idx_feed_board_id는 그대로 둔다)
ALTER TABLE feed
    ADD INDEX idx_feed_board_id_created_at_id (board_id, created_at, id),
    ALGORITHM = INPLACE,
    LOCK = NONE;
