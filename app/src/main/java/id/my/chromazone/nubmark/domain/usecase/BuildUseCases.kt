package id.my.chromazone.nubmark.domain.usecase

import id.my.chromazone.nubmark.domain.model.BuildStage
import id.my.chromazone.nubmark.domain.model.BuildTransition
import id.my.chromazone.nubmark.domain.model.StageDirection
import id.my.chromazone.nubmark.domain.model.StageState
import id.my.chromazone.nubmark.domain.repository.BuildRepository
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal const val MAX_STAGE_NAME_LENGTH = 80

internal class BuildUseCases(
    private val repository: BuildRepository,
    private val clock: Clock,
) {
    fun observeActiveBuilds() = repository.observeActiveBuilds()

    fun observeActiveProgress() = observeActiveBuilds().map { builds ->
        builds.associate { it.kit.id to it.progress }
    }

    fun observeStages(kitId: UUID): Flow<List<BuildStage>> = repository.observeStages(kitId)

    suspend fun transition(kitId: UUID, transition: BuildTransition): Boolean =
        repository.transition(kitId, transition, clock.millis())

    suspend fun setState(kitId: UUID, stageId: UUID, state: StageState): Boolean =
        repository.setState(kitId, stageId, state, clock.millis())

    suspend fun rename(kitId: UUID, stageId: UUID, name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.length > MAX_STAGE_NAME_LENGTH) return false
        return repository.rename(kitId, stageId, trimmed.ifEmpty { null }, clock.millis())
    }

    suspend fun move(kitId: UUID, stageId: UUID, direction: StageDirection): Boolean =
        repository.move(kitId, stageId, direction, clock.millis())

    suspend fun remove(kitId: UUID, stageId: UUID): Boolean =
        repository.remove(kitId, stageId, clock.millis())
}
