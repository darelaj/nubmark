package id.my.chromazone.nubmark.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.BuildProgress
import id.my.chromazone.nubmark.domain.model.BuildTransition
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.StageDirection
import id.my.chromazone.nubmark.domain.model.StageState
import id.my.chromazone.nubmark.domain.model.StageTemplate
import id.my.chromazone.nubmark.domain.model.buildProgress
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.KitInput
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomBuildRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, NubmarkDatabase::class.java,
    ).build()
    private val collection = CollectionUseCases(
        RoomCollectionRepository(database), Clock.fixed(Instant.EPOCH, ZoneOffset.UTC),
    )
    private val builds = RoomBuildRepository(database)
    private val owned = KitInput("Test kit", KitGrade.HG, KitStatus.BACKLOG)

    @After
    fun close() {
        database.close()
    }

    @Test
    fun activeBuildsCountOnlyApplicableStagesAndIncludeKitsWithoutStages() = runBlocking {
        val active = collection.createKit(owned)
        val completed = collection.createKit(owned.copy(name = "Completed kit"))
        collection.createKit(owned.copy(name = "Backlog kit"))
        collection.createKit(owned.copy(name = "Wishlist kit", status = KitStatus.WISHLIST))
        assertTrue(builds.observeActiveBuilds().first().isEmpty())

        assertTrue(builds.transition(active, BuildTransition.START, 20))
        val (done, skipped) = builds.observeStages(active).first()
        assertTrue(builds.setState(active, done.id, StageState.DONE, 21))
        assertTrue(builds.setState(active, skipped.id, StageState.SKIPPED, 22))
        assertTrue(builds.transition(completed, BuildTransition.START, 23))
        assertTrue(builds.transition(completed, BuildTransition.COMPLETE, 24))
        val legacy = UUID.randomUUID()
        database.kits().insert(
            KitEntity(legacy, "Legacy kit", KitGrade.HG, status = KitStatus.BUILDING, createdAt = 1, updatedAt = 1),
        )

        val list = builds.observeActiveBuilds().first()
        assertEquals(listOf(active, legacy), list.map { it.kit.id })
        assertEquals(listOf(BuildProgress(1, 6), BuildProgress(0, 0)), list.map { it.progress })
        assertTrue(builds.transition(active, BuildTransition.PAUSE, 25))
        assertEquals(listOf(legacy), builds.observeActiveBuilds().first().map { it.kit.id })
    }

    @Test
    fun onlyOneConcurrentStartCreatesTheTemplateAndWishlistCannotStart() = runBlocking {
        val kitId = collection.createKit(owned)
        val wish = collection.createKit(owned.copy(status = KitStatus.WISHLIST))
        assertFalse(builds.transition(wish, BuildTransition.START, 20))
        assertTrue(builds.observeStages(wish).first().isEmpty())

        val results = List(2) { async { builds.transition(kitId, BuildTransition.START, 20) } }.awaitAll()
        assertEquals(1, results.count { it })
        assertEquals(StageTemplate.entries, builds.observeStages(kitId).first().map { it.template })
        assertEquals(20L, collection.findKit(kitId)?.startedAt)
    }

    @Test
    fun finishingEveryStageDoesNotChangeStatusAndReopeningKeepsProgress() = runBlocking {
        val id = collection.createKit(owned)
        assertTrue(builds.transition(id, BuildTransition.START, 20))
        val stages = builds.observeStages(id).first()
        stages.forEach { assertTrue(builds.setState(id, it.id, StageState.DONE, 30)) }

        assertEquals(100, builds.observeStages(id).first().buildProgress().percent)
        assertEquals(KitStatus.BUILDING, collection.findKit(id)?.status)
        assertNull(collection.findKit(id)?.completedAt)
        assertTrue(builds.transition(id, BuildTransition.COMPLETE, 40))
        assertEquals(40L, collection.findKit(id)?.completedAt)
        assertTrue(builds.transition(id, BuildTransition.REOPEN, 50))
        assertEquals(20L, collection.findKit(id)?.startedAt)
        assertNull(collection.findKit(id)?.completedAt)
        assertEquals(stages.map { it.id }, builds.observeStages(id).first().map { it.id })
        assertEquals(100, builds.observeStages(id).first().buildProgress().percent)
    }

    @Test
    fun stageUpdatesPreserveProgressAndAreRestrictedToTheirActiveKit() = runBlocking {
        val id = collection.createKit(owned)
        val other = collection.createKit(owned.copy(name = "Different kit"))
        builds.transition(id, BuildTransition.START, 20)
        builds.transition(other, BuildTransition.START, 20)
        val (first, second, third) = builds.observeStages(id).first()
        assertFalse(builds.remove(other, first.id, 30))
        assertTrue(builds.setState(id, first.id, StageState.DONE, 31))
        assertTrue(builds.rename(id, first.id, "Preparations", 32))
        assertTrue(builds.move(id, first.id, StageDirection.DOWN, 33))
        assertTrue(builds.setState(id, second.id, StageState.SKIPPED, 34))
        assertTrue(builds.remove(id, third.id, 35))

        val updated = builds.observeStages(id).first()
        assertEquals(listOf(second.id, first.id), updated.take(2).map { it.id })
        assertEquals("Preparations", updated[1].name)
        assertEquals(20, updated.buildProgress().percent)
        assertEquals(31L, database.buildStages().find(id, first.id)?.completedAt)
        assertEquals(35L, collection.findKit(id)?.updatedAt)

        assertTrue(builds.transition(id, BuildTransition.PAUSE, 40))
        assertFalse(builds.rename(id, first.id, "Do not save", 41))
        assertTrue(builds.transition(id, BuildTransition.START, 50))
        assertEquals(updated, builds.observeStages(id).first())
        assertTrue(collection.removeKit(id))
        assertTrue(builds.observeStages(id).first().isEmpty())
    }
}
