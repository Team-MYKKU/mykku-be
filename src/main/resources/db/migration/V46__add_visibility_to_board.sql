-- V46: 게시판 공개 상태(PRIVATE·TESTER_ONLY·PUBLIC). 기존 게시판은 PUBLIC으로 시작한다
-- 피드는 게시판의 공개 상태를 따르므로 feed 표는 바꾸지 않는다
-- board의 FK 자식 테이블(feed·like_board)까지 메타데이터 락을 잡으므로 대기를 30초로 묶는다
SET SESSION lock_wait_timeout = 30;

ALTER TABLE board
    ADD COLUMN visibility VARCHAR(20) NOT NULL DEFAULT 'PUBLIC',
    ALGORITHM = INSTANT;

SET SESSION lock_wait_timeout = DEFAULT;
