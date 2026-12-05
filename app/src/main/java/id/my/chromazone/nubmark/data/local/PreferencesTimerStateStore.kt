package id.my.chromazone.nubmark.data.local

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import id.my.chromazone.nubmark.timer.ActiveTimer
import id.my.chromazone.nubmark.timer.TimerFinish
import id.my.chromazone.nubmark.timer.TimerReading
import id.my.chromazone.nubmark.timer.TimerStateStore
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.map

private val Context.timerStore by preferencesDataStore(name = "nubmark_timer")

private val timerId = stringPreferencesKey("timer_id")
private val kitId = stringPreferencesKey("kit_id")
private val startedAt = longPreferencesKey("started_at")
private val accumulated = longPreferencesKey("accumulated_ms")
private val resumeWall = longPreferencesKey("resumed_wall_ms")
private val resumeElapsed = longPreferencesKey("resumed_elapsed_ms")
private val resumeBoot = intPreferencesKey("resumed_boot_count")
private val review = booleanPreferencesKey("needs_review")
private val endedAt = longPreferencesKey("ended_at")
private val completeKit = booleanPreferencesKey("complete_kit")

internal class PreferencesTimerStateStore(context: Context) : TimerStateStore {
    private val store = context.applicationContext.timerStore

    override val state = store.data.map { prefs ->
        val id = prefs[timerId] ?: return@map null
        val anchor = prefs[resumeElapsed]?.let { elapsed ->
            TimerReading(prefs.required(resumeWall), elapsed, prefs[resumeBoot])
        }
        ActiveTimer(
            id = UUID.fromString(id),
            kitId = UUID.fromString(prefs.required(kitId)),
            startedAt = prefs.required(startedAt),
            accumulatedMs = prefs.required(accumulated),
            anchor = anchor,
            needsReview = prefs[review] == true,
            finish = prefs[endedAt]?.let { TimerFinish(it, prefs[completeKit] == true) },
        )
    }

    override suspend fun write(timer: ActiveTimer?) {
        store.edit { prefs ->
            prefs.clear()
            if (timer == null) return@edit

            prefs[timerId] = timer.id.toString()
            prefs[kitId] = timer.kitId.toString()
            prefs[startedAt] = timer.startedAt
            prefs[accumulated] = timer.accumulatedMs
            prefs[review] = timer.needsReview
            timer.anchor?.let { anchor ->
                prefs[resumeWall] = anchor.wallMs
                prefs[resumeElapsed] = anchor.elapsedMs
                anchor.bootCount?.let { prefs[resumeBoot] = it }
            }
            timer.finish?.let { finish ->
                prefs[endedAt] = finish.endedAt
                prefs[completeKit] = finish.completeKit
            }
        }
    }
}

private fun <T> Preferences.required(key: Preferences.Key<T>): T =
    this[key] ?: throw IOException("Incomplete timer state.")
