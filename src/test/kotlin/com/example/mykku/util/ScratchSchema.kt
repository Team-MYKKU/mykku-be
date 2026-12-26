package com.example.mykku.util

import com.example.mykku.config.fork.ForkSchema
import org.flywaydb.core.Flyway
import org.springframework.boot.jdbc.DataSourceBuilder
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.SimpleDriverDataSource
import javax.sql.DataSource

class ScratchSchema(testDataSource: DataSource, suffix: String) : AutoCloseable {

    private val dataSource: DataSource =
        DataSourceBuilder.derivedFrom(testDataSource).type(SimpleDriverDataSource::class.java).build()

    private val jdbc = JdbcTemplate(dataSource)

    private val forkSchema: String = checkNotNull(jdbc.queryForObject(CURRENT_SCHEMA, String::class.java))

    val name: String = forkSchema + suffix

    init {
        dataSource.connection.use { ForkSchema(it).recreate(name, likeSchema = forkSchema) }
    }

    fun migrateTo(version: String) {
        flyway().target(version).load().migrate()
    }

    fun repair() {
        flyway().load().repair()
    }

    fun table(table: String): String = "`$name`.`$table`"

    fun update(sql: String, vararg args: Any?): Int = jdbc.update(sql, *args)

    fun rows(sql: String): List<List<Any?>> = jdbc.query(sql) { row, _ ->
        (1..row.metaData.columnCount).map { row.getObject(it) }
    }

    private fun flyway() = Flyway.configure().dataSource(dataSource).schemas(name).locations(MIGRATIONS)

    override fun close() {
        jdbc.execute("DROP DATABASE IF EXISTS `$name`")
    }

    private companion object {
        const val CURRENT_SCHEMA = "SELECT DATABASE()"
        const val MIGRATIONS = "classpath:db/migration"
    }
}
