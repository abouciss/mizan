package app.daybook.server

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import javax.sql.DataSource

data class DatabaseConfig(val url: String, val user: String, val password: String, val maxPoolSize: Int = 10)

fun dataSource(config: DatabaseConfig): HikariDataSource = HikariDataSource(
    HikariConfig().apply {
        jdbcUrl = config.url
        username = config.user
        password = config.password
        maximumPoolSize = config.maxPoolSize
        isAutoCommit = false
        transactionIsolation = "TRANSACTION_READ_COMMITTED"
    },
)

/** Runs [block] in one transaction: committed if it returns, rolled back if it throws. */
fun <T> DataSource.transaction(block: (Connection) -> T): T = connection.use { c ->
    c.autoCommit = false
    try {
        block(c).also { c.commit() }
    } catch (e: Throwable) {
        c.rollback()
        throw e
    }
}

fun Connection.update(sql: String, vararg args: Any?): Int = prepare(sql, args).use { it.executeUpdate() }

fun <T> Connection.query(sql: String, vararg args: Any?, row: (ResultSet) -> T): List<T> =
    prepare(sql, args).use { s -> s.executeQuery().use { rs -> buildList { while (rs.next()) add(row(rs)) } } }

fun <T> Connection.queryOne(sql: String, vararg args: Any?, row: (ResultSet) -> T): T? = query(sql, *args, row = row).firstOrNull()

private fun Connection.prepare(sql: String, args: Array<out Any?>): PreparedStatement =
    prepareStatement(sql).apply { args.forEachIndexed { i, a -> setObject(i + 1, a) } }

/**
 * Schema migrations, applied in order at startup. Each entry is one version; never edit
 * a released one, add a new one. An advisory lock keeps two servers starting together
 * from migrating at once.
 */
private val migrations: List<List<String>> = listOf(
    listOf(
        """
        CREATE TABLE users (
            id UUID PRIMARY KEY,
            email TEXT NOT NULL UNIQUE,
            password_hash BYTEA NOT NULL,
            password_salt BYTEA NOT NULL,
            password_iterations INT NOT NULL,
            -- The account's change counter: every accepted write takes the next value.
            last_seq BIGINT NOT NULL DEFAULT 0,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now()
        )
        """,
        """
        CREATE TABLE sessions (
            token_hash BYTEA PRIMARY KEY,
            user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            device_name TEXT,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            last_used_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            expires_at TIMESTAMPTZ NOT NULL
        )
        """,
        "CREATE INDEX sessions_user ON sessions(user_id)",
        """
        CREATE TABLE records (
            user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            entity TEXT NOT NULL,
            id TEXT NOT NULL,
            version BIGINT NOT NULL,
            seq BIGINT NOT NULL,
            -- A deletion is a tombstone: kept, so devices that were offline learn of it.
            deleted BOOLEAN NOT NULL,
            data JSONB,
            updated_by_device TEXT,
            updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            PRIMARY KEY (user_id, entity, id)
        )
        """,
        "CREATE UNIQUE INDEX records_user_seq ON records(user_id, seq)",
        """
        CREATE TABLE mutations (
            user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
            mutation_id TEXT NOT NULL,
            entity TEXT NOT NULL,
            id TEXT NOT NULL,
            version BIGINT NOT NULL,
            created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
            PRIMARY KEY (user_id, mutation_id)
        )
        """,
    ),
)

fun migrate(dataSource: DataSource) = dataSource.transaction { c ->
    c.createStatement().use { s ->
        s.execute("SELECT pg_advisory_xact_lock(7031)")
        s.execute("CREATE TABLE IF NOT EXISTS schema_version (version INT NOT NULL)")
    }
    val current = c.queryOne("SELECT max(version) FROM schema_version") { it.getInt(1) } ?: 0
    migrations.drop(current).forEachIndexed { i, statements ->
        c.createStatement().use { s -> statements.forEach { s.execute(it.trimIndent()) } }
        c.update("INSERT INTO schema_version(version) VALUES (?)", current + i + 1)
    }
}
