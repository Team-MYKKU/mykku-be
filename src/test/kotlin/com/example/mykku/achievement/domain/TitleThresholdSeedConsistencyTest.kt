package com.example.mykku.achievement.domain

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.role.domain.MigratedRoleNames
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import javax.sql.DataSource

@DisplayName("TitleThreshold 시드 일관성 테스트")
class TitleThresholdSeedConsistencyTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dataSource: DataSource

    @Test
    @DisplayName("모든 TitleThreshold.roleName은 전체 마이그레이션을 빈 스키마에 적용한 role 테이블에 있다")
    fun everyRoleNameIsSeededInMigration() {
        val migratedNames = MigratedRoleNames.read(dataSource)

        val missing = TitleThreshold.entries
            .map { it.roleName }
            .filter { it !in migratedNames }

        assertThat(missing)
            .withFailMessage(MISSING_MESSAGE, missing)
            .isEmpty()
    }

    private companion object {
        const val MISSING_MESSAGE = "전체 마이그레이션을 적용한 role에 없는 칭호 이름: %s " +
            "(적용된 마이그레이션은 고치지 말고 새 버전 마이그레이션으로 시드한다)"
    }
}
