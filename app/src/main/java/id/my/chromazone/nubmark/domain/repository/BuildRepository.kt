package id.my.chromazone.nubmark.domain.repository

import id.my.chromazone.nubmark.domain.model.ActiveBuild
import id.my.chromazone.nubmark.domain.model.BuildStage
import id.my.chromazone.nubmark.domain.model.BuildTransition
import id.my.chromazone.nubmark.domain.model.StageDirection
import id.my.chromazone.nubmark.domain.model.StageState
import java.util.UUID
import kotlinx.coroutines.flow.Flow

internal interface BuildRepository {
    fun observeActiveBuilds(): Flow<List<ActiveBuild>>
    fun observeStages(kitId: UUID): Flow<List<BuildStage>>
    suspend fun transition(kitId: UUID, transition: BuildTransition, updatedAt: Long): Boolean
    suspend fun setState(kitId: UUID, stageId: UUID, state: StageState, updatedAt: Long): Boolean
    suspend fun rename(kitId: UUID, stageId: UUID, name: String?, updatedAt: Long): Boolean
    suspend fun move(kitId: UUID, stageId: UUID, direction: StageDirection, updatedAt: Long): Boolean
    suspend fun remove(kitId: UUID, stageId: UUID, updatedAt: Long): Boolean
}
