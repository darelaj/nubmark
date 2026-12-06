package id.my.chromazone.nubmark.data.sync

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.KitPhotoEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.local.RoomCloudOutbox
import id.my.chromazone.nubmark.data.local.RoomCloudSyncProgress
import id.my.chromazone.nubmark.data.local.cloudOutboxCallback
import id.my.chromazone.nubmark.data.remote.CloudChange
import id.my.chromazone.nubmark.data.remote.CloudChangePage
import id.my.chromazone.nubmark.data.remote.CloudEntity
import id.my.chromazone.nubmark.data.remote.CloudKit
import id.my.chromazone.nubmark.data.remote.CloudStage
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import id.my.chromazone.nubmark.domain.model.KitStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomCloudPullTest {
    @Test
    fun preservesConflictingLocalEditsAndAppliesNewRecordsWithoutEchoingThem() = runBlocking {
        val db = database()
        try {
            val outbox = RoomCloudOutbox(db)
            val pull = RoomCloudPull(db)
            val progress = RoomCloudSyncProgress(db)
            db.kits().insert(
                KitEntity(
                    id = LOCAL.recordId(), name = "Local edit", grade = KitGrade.HG,
                    status = KitStatus.BACKLOG, createdAt = 1L, updatedAt = 1L,
                ),
            )
            outbox.beginCapture(OWNER)
            val remote = listOf(
                CloudChange.Kit(CloudEntity.KIT, cloudKit(LOCAL, "Remote edit")),
                CloudChange.Stage(
                    CloudEntity.STAGE,
                    CloudStage(CHILD, 1, NOW, NOW, OTHER, "ARMOR", 0, "TODO"),
                ),
                CloudChange.Kit(CloudEntity.KIT, cloudKit(OTHER, "Remote kit", COVER)),
            )
            assertTrue(pull.storePage(OWNER, null, CloudChangePage(remote, "first", false)))
            pull.applyPending(OWNER)
            assertEquals("first", progress.cursor(OWNER))
            assertEquals("Local edit", db.kits().findById(LOCAL.recordId())?.name)
            assertEquals("Remote kit", db.kits().findById(OTHER.recordId())?.name)
            assertNull(db.kits().findById(OTHER.recordId())?.coverPhotoId)
            assertTrue(db.cloudSyncInbox().find(OWNER, "kit", LOCAL)?.conflict == true)
            assertEquals(1L, progress.remoteRevision(OWNER, "buildStage", CHILD)?.revision)
            assertEquals(LOCAL, outbox.pending(OWNER).single().recordId)

            outbox.applyWithoutCapture {
                db.kitPhotos().insert(
                    KitPhotoEntity(
                        id = COVER.recordId(), kitId = OTHER.recordId(), type = KitPhotoType.WIP,
                        entryId = null, relativePath = "fixture.jpg", thumbnailPath = "thumb.jpg",
                        createdAt = 1L, updatedAt = 1L,
                    ),
                )
            }
            pull.applyPending(OWNER)
            assertEquals(COVER.recordId(), db.kits().findById(OTHER.recordId())?.coverPhotoId)
            assertEquals(LOCAL, outbox.pending(OWNER).single().recordId)
        } finally {
            db.close()
        }
    }

    @Test
    fun remoteKitDeletionWaitsWhenTheUserHasPendingChildEdits() = runBlocking {
        val db = database()
        try {
            val outbox = RoomCloudOutbox(db)
            val pull = RoomCloudPull(db)
            outbox.beginCapture(OWNER)
            val stage = CloudChange.Stage(
                CloudEntity.STAGE,
                CloudStage(CHILD, 1, NOW, NOW, OTHER, "ARMOR", 0, "TODO"),
            )
            val initial = listOf(CloudChange.Kit(CloudEntity.KIT, cloudKit(OTHER, "Remote kit")), stage)
            assertTrue(pull.storePage(OWNER, null, CloudChangePage(initial, "first", false)))
            pull.applyPending(OWNER)
            val saved = requireNotNull(db.buildStages().find(OTHER.recordId(), CHILD.recordId()))
            db.buildStages().update(saved.copy(name = "Local stage edit"))
            val deleted = CloudChange.Tombstone(CloudEntity.KIT, OTHER, 2, NOW)
            assertTrue(pull.storePage(OWNER, "first", CloudChangePage(listOf(deleted), "second", false)))
            pull.applyPending(OWNER)
            assertEquals("Remote kit", db.kits().findById(OTHER.recordId())?.name)
            assertEquals("Local stage edit", db.buildStages().find(OTHER.recordId(), CHILD.recordId())?.name)
            assertTrue(db.cloudSyncInbox().find(OWNER, "kit", OTHER)?.conflict == true)
        } finally {
            db.close()
        }
    }

    @Test
    fun matchingLocalAndRemoteDeletionsResolveWithoutAConflict() = runBlocking {
        val db = database()
        try {
            val outbox = RoomCloudOutbox(db)
            val pull = RoomCloudPull(db)
            val progress = RoomCloudSyncProgress(db)
            outbox.beginCapture(OWNER)
            val initial = CloudChange.Kit(CloudEntity.KIT, cloudKit(OTHER, "Remote kit"))
            assertTrue(pull.storePage(OWNER, null, CloudChangePage(listOf(initial), "first", false)))
            pull.applyPending(OWNER)
            db.kits().deleteById(OTHER.recordId())
            val local = outbox.pending(OWNER).single()
            progress.freeze(local, "deletion", "{}")
            val deleted = CloudChange.Tombstone(CloudEntity.KIT, OTHER, 2, NOW)
            assertTrue(pull.storePage(OWNER, "first", CloudChangePage(listOf(deleted), "second", false)))
            pull.applyPending(OWNER)
            assertTrue(outbox.pending(OWNER).isEmpty())
            assertNull(db.cloudSyncInbox().find(OWNER, "kit", OTHER))
            assertTrue(progress.remoteRevision(OWNER, "kit", OTHER)?.deleted == true)
        } finally {
            db.close()
        }
    }

    @Test
    fun conflictChoiceChecksTheLatestLocalGenerationAndAccountBeforeAcceptingCloud() = runBlocking {
        val db = database()
        try {
            val outbox = RoomCloudOutbox(db)
            val pull = RoomCloudPull(db)
            val conflicts = RoomCloudConflicts(db)
            outbox.beginCapture(OWNER)
            val initial = CloudChange.Kit(CloudEntity.KIT, cloudKit(LOCAL, "Original"))
            assertTrue(pull.storePage(OWNER, null, CloudChangePage(listOf(initial), "first", false)))
            pull.applyPending(OWNER)
            val kit = requireNotNull(db.kits().findById(LOCAL.recordId()))
            db.kits().update(kit.copy(name = "First local edit"))
            val edited = initial.copy(record = initial.record.copy(revision = 2, name = "Cloud edit"))
            assertTrue(pull.storePage(OWNER, "first", CloudChangePage(listOf(edited), "second", false)))
            pull.applyPending(OWNER)
            val stale = conflicts.observe(OWNER).first().single()
            db.kits().update(kit.copy(name = "Latest local edit"))

            assertEquals(
                CloudConflictResult.UPDATED,
                conflicts.resolve(OWNER, stale, CloudConflictChoice.USE_CLOUD),
            )
            val current = conflicts.observe(OWNER).first().single()
            assertEquals(
                CloudConflictResult.UPDATED,
                conflicts.resolve("another-owner", current, CloudConflictChoice.USE_CLOUD),
            )
            assertEquals("Latest local edit", db.kits().findById(kit.id)?.name)
            assertEquals(
                CloudConflictResult.RESOLVED,
                conflicts.resolve(OWNER, current, CloudConflictChoice.USE_CLOUD),
            )
            assertEquals("Cloud edit", db.kits().findById(kit.id)?.name)
            assertTrue(outbox.pending(OWNER).isEmpty())
            assertTrue(conflicts.observe(OWNER).first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun keepDeviceRebasesPendingEditAgainstTheReviewedCloudRevision() = runBlocking {
        val db = database()
        try {
            val outbox = RoomCloudOutbox(db)
            val pull = RoomCloudPull(db)
            val progress = RoomCloudSyncProgress(db)
            val conflicts = RoomCloudConflicts(db)
            db.kits().insert(KitEntity(LOCAL.recordId(), "Device", KitGrade.HG, status = KitStatus.BACKLOG, createdAt = 1, updatedAt = 1))
            outbox.beginCapture(OWNER)
            val pending = outbox.pending(OWNER).single()
            val lease = requireNotNull(progress.freeze(pending, "previous-operation", "{}"))
            progress.block(lease)
            val edited = CloudChange.Kit(CloudEntity.KIT, cloudKit(LOCAL, "Cloud").copy(revision = 3))
            assertTrue(pull.storePage(OWNER, null, CloudChangePage(listOf(edited), "first", false)))
            pull.applyPending(OWNER)

            assertEquals(
                CloudConflictResult.RESOLVED,
                conflicts.resolve(OWNER, conflicts.observe(OWNER).first().single(), CloudConflictChoice.KEEP_DEVICE),
            )
            assertEquals("Device", db.kits().findById(LOCAL.recordId())?.name)
            assertEquals(3L, progress.remoteRevision(OWNER, "kit", LOCAL)?.revision)
            assertNull(db.cloudSyncProgress().lease(OWNER, "kit", LOCAL))
            assertEquals(pending, db.cloudOutbox().nextForPush(OWNER, retryOnly = false))
        } finally {
            db.close()
        }
    }

    @Test
    fun keepingDeletedKitPreservesItsChildrenAndBlocksTheirPush() = runBlocking {
        val db = database()
        try {
            val outbox = RoomCloudOutbox(db)
            val pull = RoomCloudPull(db)
            val conflicts = RoomCloudConflicts(db)
            outbox.beginCapture(OWNER)
            val stage = CloudChange.Stage(
                CloudEntity.STAGE, CloudStage(CHILD, 1, NOW, NOW, OTHER, "ARMOR", 0, "TODO"),
            )
            val initial = listOf(CloudChange.Kit(CloudEntity.KIT, cloudKit(OTHER, "Remote kit")), stage)
            assertTrue(pull.storePage(OWNER, null, CloudChangePage(initial, "first", false)))
            pull.applyPending(OWNER)
            val saved = requireNotNull(db.buildStages().find(OTHER.recordId(), CHILD.recordId()))
            db.buildStages().update(saved.copy(name = "Device stage"))
            val deletions = listOf(
                CloudChange.Tombstone(CloudEntity.STAGE, CHILD, 2, NOW),
                CloudChange.Tombstone(CloudEntity.KIT, OTHER, 2, NOW),
            )
            assertTrue(pull.storePage(OWNER, "first", CloudChangePage(deletions, "second", false)))
            pull.applyPending(OWNER)
            val selected = conflicts.observe(OWNER).first().single()
            assertTrue(selected.deletedInCloud)
            assertEquals(
                CloudConflictResult.HAS_CHILD_EDITS,
                conflicts.resolve(OWNER, selected, CloudConflictChoice.USE_CLOUD),
            )
            assertEquals(
                CloudConflictResult.RESOLVED,
                conflicts.resolve(OWNER, selected, CloudConflictChoice.KEEP_DEVICE),
            )
            pull.applyPending(OWNER)
            assertEquals("Device stage", db.buildStages().find(OTHER.recordId(), CHILD.recordId())?.name)
            assertTrue(conflicts.observe(OWNER).first().isEmpty())
            assertNull(db.cloudOutbox().nextForPush(OWNER, retryOnly = false))
        } finally {
            db.close()
        }
    }

    @Test
    fun useCloudForAPhotoDeletionQueuesTheFileOperationAfterReview() = runBlocking {
        val db = database()
        try {
            val outbox = RoomCloudOutbox(db)
            val pull = RoomCloudPull(db)
            val conflicts = RoomCloudConflicts(db)
            outbox.beginCapture(OWNER)
            val kit = CloudChange.Kit(CloudEntity.KIT, cloudKit(LOCAL, "Fixture kit"))
            assertTrue(pull.storePage(OWNER, null, CloudChangePage(listOf(kit), "first", false)))
            pull.applyPending(OWNER)
            db.kitPhotos().insert(
                KitPhotoEntity(
                    COVER.recordId(), LOCAL.recordId(), KitPhotoType.WIP, null,
                    "fixture.jpg", "thumb.jpg", 1, 1,
                ),
            )
            val deleted = CloudChange.Tombstone(CloudEntity.PHOTO, COVER, 2, NOW)
            assertTrue(pull.storePage(OWNER, "first", CloudChangePage(listOf(deleted), "second", false)))
            pull.applyPending(OWNER)
            val conflict = conflicts.observe(OWNER).first().single()
            assertEquals(
                CloudConflictResult.RESOLVED,
                conflicts.resolve(OWNER, conflict, CloudConflictChoice.USE_CLOUD),
            )
            assertTrue(outbox.pending(OWNER).isEmpty())
            assertTrue(conflicts.observe(OWNER).first().isEmpty())
            assertEquals(COVER, db.cloudSyncInbox().pendingPhotos(OWNER).single().recordId)
            assertTrue(db.kitPhotos().findById(COVER.recordId()) != null)
        } finally {
            db.close()
        }
    }

    private fun database(): NubmarkDatabase {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java)
            .addCallback(cloudOutboxCallback)
            .build()
    }

    private fun cloudKit(id: String, name: String, cover: String? = null) =
        CloudKit(id, 1, NOW, NOW, name, "HG", "BACKLOG", coverPhotoId = cover)

    private companion object {
        const val OWNER = "fixture-account"
        const val LOCAL = "005577aa-2134-4356-8968-010101010101"
        const val OTHER = "bb5577aa-2134-4356-8968-010101010101"
        const val CHILD = "dd482add-638e-4017-9586-ead89c2b2cca"
        const val COVER = "71b360c0-9a93-4bc1-9163-2267c0d80d92"
        const val NOW = "2026-12-06T00:00:00Z"
    }
}
