package id.my.chromazone.nubmark.data.backup

import id.my.chromazone.nubmark.data.local.BuildLogEntity
import id.my.chromazone.nubmark.data.local.BuildSessionEntity
import id.my.chromazone.nubmark.data.local.BuildStageEntity
import id.my.chromazone.nubmark.data.local.ExpenseEntity
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.KitPhotoEntity
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.StageState
import id.my.chromazone.nubmark.domain.model.StageTemplate
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import java.util.UUID
import kotlinx.serialization.Serializable

internal data class BackupSnapshot(
    val kits: List<KitEntity>,
    val stages: List<BuildStageEntity>,
    val journal: List<BuildLogEntity>,
    val sessions: List<BuildSessionEntity>,
    val expenses: List<ExpenseEntity>,
    val photos: List<KitPhotoEntity>,
) {
    fun toArchive() = BackupRecords(
        kits = kits.map {
            BackupKit(
                it.id.toString(), it.name, it.grade.name, it.series, it.scale, it.status.name, it.targetPrice,
                it.rating, it.notes, it.startedAt, it.completedAt, it.createdAt, it.updatedAt, it.coverPhotoId?.toString(),
            )
        },
        stages = stages.map {
            BackupStage(
                it.id.toString(), it.kitId.toString(), it.template.name, it.name, it.position, it.state.name,
                it.completedAt, it.createdAt, it.updatedAt,
            )
        },
        journal = journal.map {
            BackupJournal(it.id.toString(), it.kitId.toString(), it.loggedAt, it.title, it.body, it.createdAt, it.updatedAt)
        },
        sessions = sessions.map {
            BackupSession(
                it.id.toString(), it.kitId.toString(), it.startedAt, it.endedAt, it.durationMs, it.note, it.createdAt, it.updatedAt,
            )
        },
        expenses = expenses.map {
            BackupExpense(
                it.id.toString(), it.kitId?.toString(), it.category.name, it.amount, it.date, it.shop, it.note,
                it.createdAt, it.updatedAt,
            )
        },
        photos = photos.map {
            BackupPhoto(it.id.toString(), it.kitId.toString(), it.type.name, it.entryId?.toString(), it.createdAt, it.updatedAt)
        },
    )
}

@Serializable
internal data class BackupRecords(
    val kits: List<BackupKit>,
    val stages: List<BackupStage>,
    val journal: List<BackupJournal>,
    val sessions: List<BackupSession>,
    val expenses: List<BackupExpense>,
    val photos: List<BackupPhoto>,
) {
    fun toSnapshot(): BackupSnapshot {
        val checkedKits = kits.map(BackupKit::toEntity).associateByUnique(KitEntity::id)
        val ownedIds = checkedKits.values.filter { it.status != KitStatus.WISHLIST }.mapTo(hashSetOf(), KitEntity::id)
        val checkedStages = stages.map(BackupStage::toEntity).associateByUnique(BuildStageEntity::id)
        val checkedJournal = journal.map(BackupJournal::toEntity).associateByUnique(BuildLogEntity::id)
        val checkedSessions = sessions.map(BackupSession::toEntity).associateByUnique(BuildSessionEntity::id)
        val checkedExpenses = expenses.map(BackupExpense::toEntity).associateByUnique(ExpenseEntity::id)
        val checkedPhotos = photos.map(BackupPhoto::toEntity).associateByUnique(KitPhotoEntity::id)

        require(checkedStages.values.all { it.kitId in ownedIds && it.position >= 0 })
        require(checkedJournal.values.all { it.kitId in ownedIds && it.body.isNotBlank() })
        require(checkedSessions.values.all { it.kitId in ownedIds && it.durationMs >= 0 && it.endedAt >= it.startedAt })
        require(checkedExpenses.values.all { (it.kitId == null || it.kitId in ownedIds) && it.amount >= 0 })
        val purchases = checkedExpenses.values.filter { it.category == ExpenseCategory.KIT && it.kitId != null }
        require(purchases.distinctBy(ExpenseEntity::kitId).size == purchases.size)
        require(checkedPhotos.values.all {
            it.kitId in ownedIds && (it.entryId == null || checkedJournal[it.entryId]?.kitId == it.kitId)
        })
        require(checkedKits.values.all {
            it.name.isNotBlank() && (it.targetPrice == null || it.targetPrice >= 0) &&
                (it.coverPhotoId == null || checkedPhotos[it.coverPhotoId]?.kitId == it.id)
        })

        return BackupSnapshot(
            checkedKits.values.toList(), checkedStages.values.toList(), checkedJournal.values.toList(),
            checkedSessions.values.toList(), checkedExpenses.values.toList(), checkedPhotos.values.toList(),
        )
    }
}

@Serializable
internal data class BackupKit(
    val id: String,
    val name: String,
    val grade: String,
    val series: String? = null,
    val scale: String? = null,
    val status: String,
    val targetPrice: Long? = null,
    val rating: Int? = null,
    val notes: String? = null,
    val startedAt: Long? = null,
    val completedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val coverPhotoId: String? = null,
) {
    fun toEntity() = KitEntity(
        canonicalUuid(id), name, KitGrade.valueOf(grade), series, scale, KitStatus.valueOf(status), targetPrice,
        rating, notes, startedAt, completedAt, createdAt, updatedAt, coverPhotoId?.let(::canonicalUuid),
    )
}

@Serializable
internal data class BackupStage(
    val id: String,
    val kitId: String,
    val template: String,
    val name: String? = null,
    val position: Int,
    val state: String,
    val completedAt: Long? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun toEntity() = BuildStageEntity(
        canonicalUuid(id), canonicalUuid(kitId), StageTemplate.valueOf(template), name, position,
        StageState.valueOf(state), completedAt, createdAt, updatedAt,
    )
}

@Serializable
internal data class BackupJournal(
    val id: String,
    val kitId: String,
    val loggedAt: Long,
    val title: String? = null,
    val body: String,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun toEntity() = BuildLogEntity(canonicalUuid(id), canonicalUuid(kitId), loggedAt, title, body, createdAt, updatedAt)
}

@Serializable
internal data class BackupSession(
    val id: String,
    val kitId: String,
    val startedAt: Long,
    val endedAt: Long,
    val durationMs: Long,
    val note: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun toEntity() = BuildSessionEntity(
        canonicalUuid(id), canonicalUuid(kitId), startedAt, endedAt, durationMs, note, createdAt, updatedAt,
    )
}

@Serializable
internal data class BackupExpense(
    val id: String,
    val kitId: String? = null,
    val category: String,
    val amount: Long,
    val date: Long,
    val shop: String? = null,
    val note: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun toEntity() = ExpenseEntity(
        canonicalUuid(id), kitId?.let(::canonicalUuid), ExpenseCategory.valueOf(category), amount, date,
        shop, note, createdAt, updatedAt,
    )
}

@Serializable
internal data class BackupPhoto(
    val id: String,
    val kitId: String,
    val type: String,
    val entryId: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun toEntity(): KitPhotoEntity {
        val uuid = canonicalUuid(id)
        return KitPhotoEntity(
            uuid, canonicalUuid(kitId), KitPhotoType.valueOf(type), entryId?.let(::canonicalUuid),
            kitPhotoPath(uuid, thumbnail = false), kitPhotoPath(uuid, thumbnail = true), createdAt, updatedAt,
        )
    }
}

internal fun canonicalUuid(value: String): UUID = UUID.fromString(value).also { require(it.toString() == value) }

private fun <T> List<T>.associateByUnique(id: (T) -> UUID): Map<UUID, T> =
    associateBy(id).also { require(it.size == size) }
