package com.example.mykku.util.dbclean

data class CleanupProblem(val table: String, val kind: CleanupProblemKind, val detail: String = "") {

    override fun toString(): String = "$table: ${kind.description}" + if (detail.isEmpty()) "" else " ($detail)"
}

enum class CleanupProblemKind(val description: String) {
    UNLISTED_TABLE("정리 대상 목록(SchemaTables 캐시)에 없는 테이블"),
    ROWS_LEFT("정리 뒤 행이 남음"),
    AUTO_INCREMENT_LEFT("정리 뒤 다음 AUTO_INCREMENT가 1이 아님"),
    WRITTEN_SINCE_TRUNCATE("마지막 TRUNCATE 뒤 커밋된 쓰기가 있는데 TRUNCATE하지 않음(UPDATE_TIME)"),
    WRITE_COUNT_MISSING("performance_schema에 쓰기 기록이 없음"),
    WRITTEN_DURING_CLEANUP("정리하는 동안 다른 연결이 씀")
}
