-- V40: 게시판 표시 순서(display_order)와 게시판별 고정 글(pinned_feed_id, 게시판당 최대 1개)
-- board를 바꾸는 ALTER는 FK 자식 테이블(feed·like_board)의 메타데이터 락까지 잡으므로 ALTER를 한 번으로 묶고,
-- 시작·끝의 메타데이터 락을 긴 트랜잭션 뒤에서 무기한 기다리지 않도록 이 세션의 대기를 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE board
    ADD COLUMN display_order INT NOT NULL DEFAULT 0,
    ADD COLUMN pinned_feed_id BIGINT NULL,
    ADD INDEX idx_board_pinned_feed_id (pinned_feed_id),
    ADD CONSTRAINT fk_board_pinned_feed FOREIGN KEY (pinned_feed_id) REFERENCES feed (id) ON DELETE SET NULL;

-- 기존 게시판은 지금 앱 목록 순서(id 오름차순) 그대로 1부터 매긴다
UPDATE board AS b
    JOIN (SELECT id, ROW_NUMBER() OVER (ORDER BY id) AS seq FROM board) AS ordered ON ordered.id = b.id
SET b.display_order = ordered.seq;

SET SESSION lock_wait_timeout = DEFAULT;
