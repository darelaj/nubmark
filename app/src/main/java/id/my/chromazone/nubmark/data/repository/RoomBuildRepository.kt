package id.my.chromazone.nubmark.data.repository

import androidx.room.withTransaction
import id.my.chromazone.nubmark.data.local.BuildStageEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.ActiveBuild
import id.my.chromazone.nubmark.domain.model.BuildProgress
import id.my.chromazone.nubmark.domain.model.BuildStage
import id.my.chromazone.nubmark.domain.model.BuildTransition
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.StageDirection
import id.my.chromazone.nubmark.domain.model.StageState
import id.my.chromazone.nubmark.domain.model.StageTemplate
import id.my.chromazone.nubmark.domain.repository.BuildRepository
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class RoomBuildRepository(private val database: NubmarkDatabase) : BuildRepository {
    private val kits = database.kits()
    private val stages = database.buildStages()

    override fun observeActiveBuilds(): Flow<List<ActiveBuild>> =
        stages.observeActiveBuilds().map { rows ->
            rows.map { ActiveBuild(it.kit.toDomain(), BuildProgress(it.done, it.applicable)) }
        }

    override fun observeStages(kitId: UUID): Flow<List<BuildStage>> =
        stages.observeForKit(kitId).map { rows ->
            rows.map { BuildStage(it.id, it.template, it.name, it.state) }
        }

    override suspend fun transition(kitId: UUID, transition: BuildTransition, updatedAt: Long): Boolean =
        database.withTransaction {
            val kit = kits.findById(kitId) ?: return@withTransaction false
            if (kit.status != transition.from) return@withTransaction false

            val now = maxOf(updatedAt, kit.updatedAt)
            val firstBuild = transition.to == KitStatus.BUILDING && kit.startedAt == null
            if (firstBuild && stages.findForKit(kitId).isEmpty()) {
                stages.insert(StageTemplate.entries.mapIndexed { position, template ->
                    BuildStageEntity(
                        id = UUID.randomUUID(),
                        kitId = kitId,
                        template = template,
                        position = position,
                        createdAt = now,
                        updatedAt = now,
                    )
                })
            }
            kits.update(
                kit.copy(
                    status = transition.to,
                    startedAt = if (firstBuild) now else kit.startedAt,
                    completedAt = now.takeIf { transition.to == KitStatus.COMPLETED },
                    updatedAt = now,
                ),
            )
            true
        }

    override suspend fun setState(kitId: UUID, stageId: UUID, state: StageState, updatedAt: Long): Boolean =
        mutateStage(kitId, stageId, updatedAt) { stage, now ->
            if (stage.state == state) return@mutateStage false
            stages.update(stage.copy(state = state, completedAt = now.takeIf { state == StageState.DONE }, updatedAt = now))
            true
        }

    override suspend fun rename(kitId: UUID, stageId: UUID, name: String?, updatedAt: Long): Boolean =
        mutateStage(kitId, stageId, updatedAt) { stage, now ->
            if (stage.name == name) return@mutateStage false
            stages.update(stage.copy(name = name, updatedAt = now))
            true
        }

    override suspend fun move(kitId: UUID, stageId: UUID, direction: StageDirection, updatedAt: Long): Boolean =
        mutateStage(kitId, stageId, updatedAt) { stage, now ->
            val ordered = stages.findForKit(kitId)
            val index = ordered.indexOfFirst { it.id == stageId }
            val neighbor = ordered.getOrNull(index + direction.offset) ?: return@mutateStage false
            stages.update(
                stage.copy(position = neighbor.position, updatedAt = now),
                neighbor.copy(position = stage.position, updatedAt = maxOf(neighbor.updatedAt, now)),
            )
            true
        }

    override suspend fun remove(kitId: UUID, stageId: UUID, updatedAt: Long): Boolean =
        mutateStage(kitId, stageId, updatedAt) { stage, _ ->
            stages.delete(stage)
            true
        }

    private suspend fun mutateStage(
        kitId: UUID,
        stageId: UUID,
        updatedAt: Long,
        applyMutation: suspend (BuildStageEntity, Long) -> Boolean,
    ): Boolean = database.withTransaction {
        val kit = kits.findById(kitId) ?: return@withTransaction false
        if (kit.status != KitStatus.BUILDING) return@withTransaction false
        val stage = stages.find(kitId, stageId) ?: return@withTransaction false
        val now = maxOf(updatedAt, kit.updatedAt, stage.updatedAt)
        if (applyMutation(stage, now)) kits.update(kit.copy(updatedAt = now))
        true
    }
}
