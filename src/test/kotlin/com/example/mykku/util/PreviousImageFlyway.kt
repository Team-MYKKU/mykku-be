package com.example.mykku.util

import org.flywaydb.core.Flyway
import org.springframework.boot.jdbc.DataSourceBuilder
import org.springframework.core.io.ClassPathResource
import org.springframework.jdbc.datasource.SimpleDriverDataSource
import java.io.File
import javax.sql.DataSource

object PreviousImageFlyway {

    fun copyMigrationsBefore(version: Int, target: File): List<String> {
        val all = ClassPathResource(MIGRATIONS).file.listFiles().orEmpty()
        val previous = all.filter { versionOf(it.name) < version }
        previous.forEach { it.copyTo(File(target, it.name)) }
        return previous.map { it.name }
    }

    fun of(testDataSource: DataSource, schema: String, migrations: File): Flyway {
        return Flyway.configure().dataSource(scratchDataSource(testDataSource)).schemas(schema)
            .baselineOnMigrate(true).baselineVersion("0")
            .locations("filesystem:${migrations.absolutePath}").load()
    }

    fun scratchDataSource(testDataSource: DataSource): DataSource =
        DataSourceBuilder.derivedFrom(testDataSource).type(SimpleDriverDataSource::class.java).build()

    private fun versionOf(fileName: String): Int = fileName.removePrefix("V").substringBefore("__").toInt()

    private const val MIGRATIONS = "db/migration"
}
