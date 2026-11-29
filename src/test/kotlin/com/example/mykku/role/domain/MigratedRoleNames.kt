package com.example.mykku.role.domain

import com.example.mykku.config.fork.ForkSchema
import org.flywaydb.core.Flyway
import org.springframework.boot.jdbc.DataSourceBuilder
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SimpleDriverDataSource
import javax.sql.DataSource

object MigratedRoleNames {

    private const val SCHEMA_SUFFIX = "_role_seed"
    private const val MIGRATIONS = "classpath:db/migration"
    private const val CURRENT_SCHEMA = "SELECT DATABASE()"

    fun read(testDataSource: DataSource): List<String> {
        val dataSource = DataSourceBuilder.derivedFrom(testDataSource).type(SimpleDriverDataSource::class.java).build()
        val jdbc = JdbcTemplate(dataSource)
        val forkSchema = checkNotNull(jdbc.queryForObject(CURRENT_SCHEMA, String::class.java))
        val schema = forkSchema + SCHEMA_SUFFIX
        dataSource.connection.use { ForkSchema(it).recreate(schema, likeSchema = forkSchema) }
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).locations(MIGRATIONS).load().migrate()
            return jdbc.queryForList("SELECT name FROM `$schema`.role", String::class.java).requireNoNulls()
        } finally {
            jdbc.execute("DROP DATABASE IF EXISTS `$schema`")
        }
    }
}
