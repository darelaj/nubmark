package id.my.chromazone.nubmark.timer

import id.my.chromazone.nubmark.domain.model.BuildSession
import id.my.chromazone.nubmark.domain.model.BuildTransition
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.repository.BuildRepository
import id.my.chromazone.nubmark.domain.repository.CollectionRepository
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal sealed interface TimerCommand {
    data object Start : TimerCommand
    data object Pause : TimerCommand
    data object Resume : TimerCommand
    data object Stop : TimerCommand
    data class Review(val durationMs: Long) : TimerCommand
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class BuildTimer(
    private val store: TimerStateStore,
    private val sessions: BuildSessionRepository,
    private val collection: CollectionRepository,
    private val builds: BuildRepository,
    private val clock: TimerClock,
) {
    private val operations = Mutex()

    val display = store.state.onStart { recover() }.flatMapLatest { timer ->
        flow {
            if (timer == null) {
                emit(null)
                return@flow
            }

            while (true) {
                val duration = timer.durationAt(clock.read())
                if (duration == null) {
                    recover()
                    return@flow
                }
                emit(TimerDisplay(timer, duration))
                if (timer.anchor == null) return@flow
                delay(1_000)
            }
        }
    }

    fun observeSessions(kitId: UUID) = sessions.observeSessions(kitId)

    suspend fun recover() {
        operations.withLock { recoverLocked(clock.read(), store.state.first()) }
    }

    suspend fun runWhileIdle(action: suspend () -> Unit): Boolean = operations.withLock {
        if (recoverLocked(clock.read(), store.state.first()) != null) return@withLock false
        action()
        true
    }

    suspend fun command(kitId: UUID, command: TimerCommand): Boolean = operations.withLock {
        val now = clock.read()
        val previous = store.state.first()
        val timer = recoverLocked(now, previous)
        if (command == TimerCommand.Start) {
            if (timer != null || collection.findKit(kitId)?.status != KitStatus.BUILDING) return@withLock false
            store.write(ActiveTimer(UUID.randomUUID(), kitId, now.wallMs, anchor = now))
            return@withLock true
        }
        if (timer == null && previous?.kitId == kitId && previous.finish != null && command == TimerCommand.Stop) {
            return@withLock true
        }
        if (timer?.kitId != kitId) return@withLock false

        when (command) {
            TimerCommand.Start -> false
            TimerCommand.Pause -> {
                if (timer.anchor == null) return@withLock false
                store.write(timer.pause(now))
                true
            }
            TimerCommand.Resume -> {
                if (timer.needsReview || timer.anchor != null ||
                    collection.findKit(kitId)?.status != KitStatus.BUILDING
                ) return@withLock false
                store.write(timer.copy(anchor = now))
                true
            }
            TimerCommand.Stop -> finishLocked(timer, now, completeKit = false)
            is TimerCommand.Review -> {
                if (!timer.needsReview || command.durationMs < 0) return@withLock false
                store.write(timer.copy(accumulatedMs = command.durationMs, needsReview = false))
                true
            }
        }
    }

    suspend fun transition(kitId: UUID, transition: BuildTransition): Boolean = operations.withLock {
        val now = clock.read()
        val timer = recoverLocked(now, store.state.first())
        if (timer?.kitId == kitId && collection.findKit(kitId)?.status == transition.from) {
            when (transition) {
                BuildTransition.PAUSE -> store.write(timer.pause(now))
                BuildTransition.COMPLETE -> return@withLock finishLocked(timer, now, completeKit = true)
                BuildTransition.START, BuildTransition.REOPEN -> Unit
            }
        }
        builds.transition(kitId, transition, now.wallMs)
    }

    private suspend fun recoverLocked(now: TimerReading, stored: ActiveTimer?): ActiveTimer? {
        val timer = stored ?: return null
        val kit = collection.findKit(timer.kitId)
        if (kit == null || kit.status == KitStatus.WISHLIST) {
            store.write(null)
            return null
        }
        if (timer.finish != null && commitFinish(timer, timer.finish)) return null

        val recovered = if (timer.anchor != null && (kit.status != KitStatus.BUILDING || timer.durationAt(now) == null)) {
            timer.pause(now)
        } else {
            timer
        }.copy(finish = null)
        if (recovered != timer) store.write(recovered)
        return recovered
    }

    private suspend fun finishLocked(timer: ActiveTimer, now: TimerReading, completeKit: Boolean): Boolean {
        val paused = timer.pause(now)
        if (paused.needsReview) return false

        val finish = TimerFinish(now.wallMs.coerceAtLeast(timer.startedAt), completeKit)
        store.write(paused.copy(finish = finish))
        return commitFinish(paused, finish)
    }

    private suspend fun commitFinish(timer: ActiveTimer, finish: TimerFinish): Boolean {
        val session = BuildSession(timer.id, timer.kitId, timer.startedAt, finish.endedAt, timer.accumulatedMs)
        if (!sessions.save(session, finish.completeKit)) return false
        store.write(null)
        return true
    }
}
