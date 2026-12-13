package app.daybook.data

import app.cash.sqldelight.Transacter
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import java.util.concurrent.locks.ReentrantLock

/**
 * Lets one thread write at a time.
 *
 * The JDBC driver gives each thread its own SQLite connection and starts transactions
 * with a plain (deferred) BEGIN. Two such transactions that both read and then write
 * can't wait for each other: SQLite fails the second at once with SQLITE_BUSY rather
 * than deadlock. With background sync writing while the UI does, that would surface as
 * random failed saves. Holding this lock for every outermost transaction, and for each
 * write outside one, removes the collision; reads outside transactions still run in
 * parallel. (The iOS driver already funnels writes through one connection.)
 */
class SerializedWriteDriver(private val delegate: SqlDriver) : SqlDriver by delegate {
    private val writeLock = ReentrantLock()

    override fun newTransaction(): QueryResult<Transacter.Transaction> {
        val outermost = delegate.currentTransaction() == null
        if (outermost) writeLock.lock()
        val transaction = try {
            delegate.newTransaction().value
        } catch (e: Throwable) {
            if (outermost) writeLock.unlock()
            throw e
        }
        if (outermost) {
            // Exactly one of these runs when the outermost transaction ends.
            transaction.afterCommit { writeLock.unlock() }
            transaction.afterRollback { writeLock.unlock() }
        }
        return QueryResult.Value(transaction)
    }

    override fun execute(
        identifier: Int?,
        sql: String,
        parameters: Int,
        binders: (SqlPreparedStatement.() -> Unit)?,
    ): QueryResult<Long> {
        writeLock.lock()
        try {
            return delegate.execute(identifier, sql, parameters, binders)
        } finally {
            writeLock.unlock()
        }
    }

}
