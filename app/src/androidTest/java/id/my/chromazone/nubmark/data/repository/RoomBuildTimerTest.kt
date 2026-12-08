package id.my.chromazone.nubmark.data.repository

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.BuildTransition
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.KitInput
import id.my.chromazone.nubmark.timer.ActiveTimer
import id.my.chromazone.nubmark.timer.BuildTimer
import id.my.chromazone.nubmark.timer.TimerClock
import id.my.chromazone.nubmark.timer.TimerCommand
import id.my.chromazone.nubmark.timer.TimerReading
import id.my.chromazone.nubmark.timer.TimerStateStore
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomBuildTimerTest {
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, NubmarkDatabase::class.java,
    ).build()
    private val repository = RoomCollectionRepository(database)
    private val builds = RoomBuildRepository(database)
    private val sessions = RoomBuildSessionRepository(database, builds)
    private val collection = CollectionUseCases(repository, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
    private val store = TestTimerStore()
    private var reading = TimerReading(wallMs = 50_000, elapsedMs = 5_000, bootCount = 1)
    private val clock = TimerClock { reading }

    @After
    fun close() = database.close()

    @Test
    fun oneTimerRecoversWithinABootAndSavesActiveTimeOnly() = runBlocking {
        val first = collection.createKit(KitInput("First", KitGrade.HG, KitStatus.BACKLOG))
        val second = collection.createKit(KitInput("Second", KitGrade.HG, KitStatus.BACKLOG))
        val timer = timer()
        assertFalse(timer.command(first, TimerCommand.Start))
        assertTrue(timer.transition(first, BuildTransition.START))
        assertTrue(timer.transition(second, BuildTransition.START))
        val start = listOf(first, second).map { id -> async { timer.command(id, TimerCommand.Start) } }.awaitAll()
        assertEquals(1, start.count { it })
        val owner = checkNotNull(store.state.value).kitId
        advance(5_000)
        val reopened = timer()
        assertEquals(5_000L, reopened.display.first()?.durationMs)
        assertTrue(reopened.transition(owner, BuildTransition.PAUSE))
        assertEquals(KitStatus.BACKLOG, collection.findKit(owner)?.status)
        advance(10_000)
        assertEquals(5_000L, reopened.display.first()?.durationMs)
        assertFalse(reopened.command(owner, TimerCommand.Resume))
        assertTrue(reopened.transition(owner, BuildTransition.START))
        assertTrue(reopened.command(owner, TimerCommand.Resume))
        advance(2_000)
        assertTrue(reopened.command(owner, TimerCommand.Stop))
        assertNull(store.state.value)
        assertFalse(reopened.command(owner, TimerCommand.Stop))
        assertEquals(listOf(7_000L), sessions.observeSessions(owner).first().map { it.durationMs })
    }

    @Test
    fun rebootRecoveryRequiresReviewAndPreservesThePausedDuration() = runBlocking {
        val kit = collection.createKit(KitInput("Kit", KitGrade.HG, KitStatus.BACKLOG))
        val original = timer()
        assertTrue(original.transition(kit, BuildTransition.START))
        assertTrue(original.command(kit, TimerCommand.Start))
        advance(3_000)
        assertTrue(original.command(kit, TimerCommand.Pause))
        assertTrue(original.command(kit, TimerCommand.Resume))

        reading = reading.copy(elapsedMs = 30_000, wallMs = 80_000, bootCount = 2)
        val reopened = timer()
        val paused = checkNotNull(reopened.display.first())
        assertEquals(3_000L, paused.durationMs)
        assertTrue(paused.timer.needsReview)
        assertFalse(reopened.command(kit, TimerCommand.Stop))
        assertFalse(reopened.transition(kit, BuildTransition.COMPLETE))
        assertTrue(reopened.command(kit, TimerCommand.Review(23_000)))
        assertTrue(reopened.transition(kit, BuildTransition.COMPLETE))
        assertEquals(KitStatus.COMPLETED, collection.findKit(kit)?.status)
        assertEquals(listOf(23_000L), sessions.observeSessions(kit).first().map { it.durationMs })
    }

    @Test
    fun finishCanRetryAfterRoomCommitWithoutDuplicatingASession() = runBlocking {
        val kit = collection.createKit(KitInput("Kit", KitGrade.HG, KitStatus.BACKLOG))
        val original = timer()
        assertTrue(original.transition(kit, BuildTransition.START))
        assertTrue(original.command(kit, TimerCommand.Start))
        val sessionId = checkNotNull(store.state.value).id
        advance(4_000)
        store.interruptClear = true

        assertTrue(runCatching { original.transition(kit, BuildTransition.COMPLETE) }.exceptionOrNull() is IOException)
        assertEquals(KitStatus.COMPLETED, collection.findKit(kit)?.status)
        assertNotNull(store.state.value?.finish)
        assertEquals(sessionId, sessions.observeSessions(kit).first().single().id)

        timer().recover()
        assertNull(store.state.value)
        assertEquals(listOf(sessionId), sessions.observeSessions(kit).first().map { it.id })
        assertTrue(collection.removeKit(kit))
        assertTrue(sessions.observeSessions(kit).first().isEmpty())
    }

    private fun advance(duration: Long) {
        reading = reading.copy(wallMs = reading.wallMs + duration, elapsedMs = reading.elapsedMs + duration)
    }

    private fun timer() = BuildTimer(store, sessions, repository, builds, clock)

    private class TestTimerStore : TimerStateStore {
        override val state = MutableStateFlow<ActiveTimer?>(null)
        var interruptClear = false

        override suspend fun write(timer: ActiveTimer?) {
            if (timer == null && interruptClear) {
                interruptClear = false
                throw IOException("Synthetic interruption before clearing timer state.")
            }
            state.value = timer
        }
    }
}
