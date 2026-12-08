package id.my.chromazone.nubmark.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NubmarkMigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        NubmarkDatabase::class.java,
    )

    @Test
    fun migration10To11NeverPreapprovesPhotoReplacement() {
        val name = "migration-10-11"
        helper.createDatabase(name, 10).use { database ->
            database.execSQL(
                """INSERT INTO sync_inbox (accountId, entity, recordId, revision, body, conflict, keptLocal)
                    VALUES ('fixture', 'kitPhoto', 'photo', 5, '{}', 1, 1)""",
            )
        }
        helper.runMigrationsAndValidate(name, 11, true).use { database ->
            database.query("SELECT revision, conflict, keptLocal, replaceLocalPhoto FROM sync_inbox").use { cursor ->
                check(cursor.moveToFirst())
                assertEquals(5, cursor.getInt(0))
                assertEquals(1, cursor.getInt(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals(0, cursor.getInt(3))
            }
        }
    }

    @Test
    fun migration9To10PreservesUnreviewedConflicts() {
        val name = "migration-9-10"
        helper.createDatabase(name, 9).use { database ->
            database.execSQL(
                """INSERT INTO sync_inbox (accountId, entity, recordId, revision, body, conflict)
                    VALUES ('fixture', 'kit', 'record', 4, '{}', 1)""",
            )
        }
        helper.runMigrationsAndValidate(name, 10, true).use { database ->
            database.query("SELECT body, revision, conflict, keptLocal FROM sync_inbox").use { cursor ->
                check(cursor.moveToFirst())
                assertEquals("{}", cursor.getString(0))
                assertEquals(4, cursor.getInt(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals(0, cursor.getInt(3))
            }
        }
    }

    @Test
    fun versionTwoAddsEmptyStagesAndPreservesTheOwnedKitAndItsExpense() {
        val name = "migration-1-2"
        val kitId = "00000000-0000-0000-0000-000000000001"
        val expenseId = "00000000-0000-0000-0000-000000000002"
        helper.createDatabase(name, 1).use { database ->
            database.execSQL(
                "INSERT INTO kits (id, name, grade, status, createdAt, updatedAt) VALUES (?, ?, 'HG', 'BACKLOG', 10, 20)",
                arrayOf(kitId, "Test kit"),
            )
            database.execSQL(
                "INSERT INTO expenses (id, kitId, category, amount, date, createdAt, updatedAt) VALUES (?, ?, 'KIT', 240000, 10, 10, 20)",
                arrayOf(expenseId, kitId),
            )
        }

        helper.runMigrationsAndValidate(name, 2, true).use { database ->
            database.query("SELECT name, status FROM kits WHERE id = ?", arrayOf(kitId)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Test kit", cursor.getString(0))
                assertEquals("BACKLOG", cursor.getString(1))
            }
            database.query("SELECT kitId, amount FROM expenses WHERE id = ?", arrayOf(expenseId)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(kitId, cursor.getString(0))
                assertEquals(240_000L, cursor.getLong(1))
            }
            database.query("SELECT COUNT(*) FROM build_stages").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test
    fun versionThreeAddsAnEmptyJournalAndPreservesExistingBuildStages() {
        val name = "migration-2-3"
        val kitId = "00000000-0000-0000-0000-000000000001"
        val stageId = "00000000-0000-0000-0000-000000000002"
        helper.createDatabase(name, 2).use { database ->
            database.execSQL(
                "INSERT INTO kits (id, name, grade, status, startedAt, createdAt, updatedAt) VALUES (?, 'Test kit', 'HG', 'BUILDING', 10, 10, 20)",
                arrayOf(kitId),
            )
            database.execSQL(
                "INSERT INTO build_stages (id, kitId, template, position, state, completedAt, createdAt, updatedAt) VALUES (?, ?, 'UNBOXING', 0, 'DONE', 20, 10, 20)",
                arrayOf(stageId, kitId),
            )
        }
        helper.runMigrationsAndValidate(name, 3, true).use { database ->
            database.query("SELECT state, completedAt FROM build_stages WHERE id = ?", arrayOf(stageId)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("DONE", cursor.getString(0))
                assertEquals(20L, cursor.getLong(1))
            }
            database.query("SELECT COUNT(*) FROM build_logs").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test
    fun versionFourAddsPhotosAndACoverReferenceWithoutChangingTheJournal() {
        val name = "migration-3-4"
        val kitId = "00000000-0000-0000-0000-000000000001"
        val entryId = "00000000-0000-0000-0000-000000000002"
        helper.createDatabase(name, 3).use { database ->
            database.execSQL(
                "INSERT INTO kits (id, name, grade, status, createdAt, updatedAt) VALUES (?, 'Test kit', 'HG', 'BACKLOG', 10, 20)",
                arrayOf(kitId),
            )
            database.execSQL(
                "INSERT INTO build_logs (id, kitId, loggedAt, body, createdAt, updatedAt) VALUES (?, ?, 10, 'Test note', 10, 20)",
                arrayOf(entryId, kitId),
            )
        }
        helper.runMigrationsAndValidate(name, 4, true).use { database ->
            database.query("SELECT coverPhotoId FROM kits WHERE id = ?", arrayOf(kitId)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertTrue(cursor.isNull(0))
            }
            database.query("SELECT body FROM build_logs WHERE id = ?", arrayOf(entryId)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Test note", cursor.getString(0))
            }
            database.query("SELECT COUNT(*) FROM kit_photos").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }

    @Test
    fun versionFiveAddsSessionsWhilePreservingExistingPhotoReferences() {
        val name = "migration-4-5"
        val kitId = "00000000-0000-0000-0000-000000000001"
        val photoId = "00000000-0000-0000-0000-000000000002"
        helper.createDatabase(name, 4).use { database ->
            database.execSQL(
                "INSERT INTO kits (id, name, grade, status, createdAt, updatedAt, coverPhotoId) VALUES (?, 'Test kit', 'HG', 'BUILDING', 10, 20, ?)",
                arrayOf(kitId, photoId),
            )
            database.execSQL(
                "INSERT INTO kit_photos (id, kitId, type, relativePath, thumbnailPath, createdAt, updatedAt) VALUES (?, ?, 'BOX', ?, ?, 10, 20)",
                arrayOf(photoId, kitId, "kit-photos/$photoId/image.jpg", "kit-photos/$photoId/thumbnail.jpg"),
            )
        }
        helper.runMigrationsAndValidate(name, 5, true).use { database ->
            database.query("SELECT p.id FROM kits k JOIN kit_photos p ON p.id = k.coverPhotoId WHERE k.id = ?", arrayOf(kitId))
                .use { cursor ->
                    assertTrue(cursor.moveToFirst())
                    assertEquals(photoId, cursor.getString(0))
                }
            database.query("SELECT COUNT(*) FROM build_sessions").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }


    @Test
    fun versionSixPreservesLocalRecordsAndDoesNotQueueGuestWrites() {
        val name = "migration-5-6"
        val kitId = "00000000-0000-0000-0000-000000000005"
        helper.createDatabase(name, 5).use { database ->
            database.execSQL(
                "INSERT INTO kits (id, name, grade, status, createdAt, updatedAt) VALUES (?, 'Local kit', 'HG', 'BACKLOG', 10, 20)",
                arrayOf(kitId),
            )
        }
        helper.runMigrationsAndValidate(name, 6, true, cloudOutboxMigration).use { database ->
            database.query("SELECT name FROM kits WHERE id = ?", arrayOf(kitId)).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Local kit", cursor.getString(0))
            }
            database.execSQL("UPDATE kits SET name = 'Edited offline' WHERE id = ?", arrayOf(kitId))
            database.query("SELECT COUNT(*) FROM sync_outbox").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
            database.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'sync_%'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(18, cursor.getInt(0))
            }
        }
    }

    @Test
    fun versionSevenPreservesQueuedEditsAndAddsReceiptStorage() {
        val name = "migration-6-7"
        helper.createDatabase(name, 6).use { database ->
            database.execSQL(
                "INSERT INTO sync_outbox VALUES ('fixture', 'kit', 'synthetic', NULL, 0, 3)",
            )
        }
        helper.runMigrationsAndValidate(name, 7, true).use { database ->
            database.query("SELECT generation FROM sync_outbox").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(3, cursor.getInt(0))
            }
            database.query("SELECT COUNT(*) FROM sync_push_leases").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(0, cursor.getInt(0))
            }
        }
    }
}
