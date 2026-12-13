package app.daybook.data

import app.daybook.data.db.DaybookDatabase
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The database file is used from several threads at once: the UI's writes and background
 * sync. Each thread gets its own SQLite connection, so two transactions that read and
 * then write can collide.
 */
class ConcurrentWritesTest {
    private val file = File.createTempFile("daybook-concurrency", ".db").also { it.delete() }

    @AfterTest fun cleanUp() {
        listOf("", "-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }
    }

    @Test fun overlappingReadThenWriteTransactionsBothCommit() {
        val db = DaybookDatabase(createDriver(file))
        val firstHasWritten = CountDownLatch(1)
        val secondHasRead = CountDownLatch(1)
        var failure: Throwable? = null

        val first = thread {
            db.transaction {
                db.courseQueries.selectAll().executeAsList()
                db.courseQueries.insert("c1", "Algebra", null, null, false, 1, 1)
                firstHasWritten.countDown()
                // Waits for the second only until it is clear the second can't proceed.
                secondHasRead.await(500, TimeUnit.MILLISECONDS)
            }
        }
        val second = thread {
            try {
                firstHasWritten.await()
                db.transaction {
                    db.courseQueries.selectAll().executeAsList()
                    secondHasRead.countDown()
                    db.courseQueries.insert("c2", "History", null, null, false, 1, 1)
                }
            } catch (t: Throwable) {
                failure = t
                secondHasRead.countDown()
            }
        }
        first.join()
        second.join()
        assertNull(failure, "the second writer waits its turn instead of failing: $failure")
        assertEquals(2, db.courseQueries.selectAll().executeAsList().size)
    }
}
