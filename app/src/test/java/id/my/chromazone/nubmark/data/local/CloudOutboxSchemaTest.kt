package id.my.chromazone.nubmark.data.local

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudOutboxSchemaTest {
    @Test
    fun everySyncableTableCapturesInsertsUpdatesAndDeletes() {
        val statements = changeCaptureStatements()
        assertEquals(18, statements.size)
        for (source in SyncSource.entries) {
            for (event in listOf("INSERT", "UPDATE", "DELETE")) {
                assertTrue(statements.any { "AFTER $event ON ${source.table}\n" in it })
            }
        }
        System.getenv("NUBMARK_TEST_OUTBOX_SQL")?.let { path ->
            File(path).writeText(
                (cloudOutboxTableStatements + statements).joinToString(";\n", postfix = ";\n"),
            )
        }
    }
}
