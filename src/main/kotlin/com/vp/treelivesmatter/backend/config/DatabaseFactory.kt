package com.vp.treelivesmatter.backend.config

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.sql.Connection
import javax.sql.DataSource

object DatabaseFactory {
    lateinit var dataSource: HikariDataSource
        private set

    fun initialize() {
        val config = HikariConfig().apply {
            jdbcUrl = env("JDBC_DATABASE_URL", "jdbc:postgresql://localhost:5432/treelivesmatter")
            username = env("DB_USER", "postgres")
            password = env("DB_PASSWORD", "postgres")
            driverClassName = "org.postgresql.Driver"
            maximumPoolSize = env("DB_POOL_SIZE", "10").toIntOrNull()?.coerceIn(1, 30) ?: 10
            minimumIdle = 1
            connectionTimeout = 10_000
            poolName = "TreeLivesMatterPool"
        }
        dataSource = HikariDataSource(config)
        applySchema(dataSource)
    }

    fun close() {
        if (::dataSource.isInitialized) dataSource.close()
    }

    private fun applySchema(source: DataSource) {
        val schema = object {}.javaClass.getResourceAsStream("/schema.sql")
            ?.bufferedReader()
            ?.use { it.readText() }
            ?: error("schema.sql was not found in src/main/resources")

        source.connection.use { connection ->
            schema.split(';')
                .map(String::trim)
                .filter(String::isNotEmpty)
                .forEach { sql -> connection.createStatement().use { it.execute(sql) } }
        }
    }

    fun <T> transaction(block: (Connection) -> T): T {
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            try {
                val result = block(connection)
                connection.commit()
                return result
            } catch (error: Throwable) {
                connection.rollback()
                throw error
            } finally {
                connection.autoCommit = true
            }
        }
    }

    fun <T> read(block: (Connection) -> T): T = dataSource.connection.use(block)

    private fun env(name: String, default: String): String =
        System.getenv(name)?.takeIf(String::isNotBlank) ?: default
}
