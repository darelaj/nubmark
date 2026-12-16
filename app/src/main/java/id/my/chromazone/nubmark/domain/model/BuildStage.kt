package id.my.chromazone.nubmark.domain.model

import java.util.UUID
import kotlin.math.roundToInt

internal enum class StageTemplate {
    UNBOXING, FRAME, ARMOR, WEAPONS, DETAILING, FINISH, FINAL_PHOTOS,
}

internal enum class StageState { TODO, DONE, SKIPPED }

internal data class BuildStage(
    val id: UUID,
    val template: StageTemplate,
    val name: String?,
    val state: StageState,
)

internal data class BuildProgress(val done: Int, val applicable: Int) {
    val percent: Int
        get() = if (applicable == 0) 0 else (100.0 * done / applicable).roundToInt()
}

internal data class ActiveBuild(val kit: Kit, val progress: BuildProgress)

internal fun List<BuildStage>.buildProgress() = BuildProgress(
    done = count { it.state == StageState.DONE },
    applicable = count { it.state != StageState.SKIPPED },
)

internal enum class BuildTransition(val from: KitStatus, val to: KitStatus) {
    START(KitStatus.BACKLOG, KitStatus.BUILDING),
    PAUSE(KitStatus.BUILDING, KitStatus.BACKLOG),
    COMPLETE(KitStatus.BUILDING, KitStatus.COMPLETED),
    REOPEN(KitStatus.COMPLETED, KitStatus.BUILDING),
}

internal enum class StageDirection(val offset: Int) { UP(-1), DOWN(1) }

internal val BuildProgress.allDone: Boolean
    get() = applicable > 0 && done == applicable
