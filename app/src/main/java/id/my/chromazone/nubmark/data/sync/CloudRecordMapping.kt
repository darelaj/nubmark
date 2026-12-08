package id.my.chromazone.nubmark.data.sync

import id.my.chromazone.nubmark.data.local.BuildLogEntity
import id.my.chromazone.nubmark.data.local.BuildSessionEntity
import id.my.chromazone.nubmark.data.local.BuildStageEntity
import id.my.chromazone.nubmark.data.local.ExpenseEntity
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.remote.CloudExpense
import id.my.chromazone.nubmark.data.remote.CloudJournal
import id.my.chromazone.nubmark.data.remote.CloudKit
import id.my.chromazone.nubmark.data.remote.CloudSession
import id.my.chromazone.nubmark.data.remote.CloudStage
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.StageState
import id.my.chromazone.nubmark.domain.model.StageTemplate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal fun KitEntity.cloudValues(includeCover: Boolean = false): JsonObject = buildJsonObject {
    put("name", name)
    put("grade", grade.name)
    put("status", status.name)
    put("series", series)
    put("scale", scale)
    put("targetPrice", targetPrice)
    put("rating", rating)
    put("notes", notes)
    put("startedAt", startedAt?.utcText())
    put("completedAt", completedAt?.utcText())
    if (includeCover) put("coverPhotoId", coverPhotoId?.toString())
}

internal fun BuildStageEntity.cloudValues(): JsonObject = buildJsonObject {
    put("template", template.name)
    put("position", position)
    put("state", state.name)
    put("name", name)
    put("completedAt", completedAt?.utcText())
}

internal fun BuildLogEntity.cloudValues(): JsonObject = buildJsonObject {
    put("loggedAt", loggedAt.utcText())
    put("title", title)
    put("body", body)
}

internal fun BuildSessionEntity.cloudValues(): JsonObject = buildJsonObject {
    put("startedAt", startedAt.utcText())
    put("endedAt", endedAt.utcText())
    put("durationMs", durationMs)
    put("note", note)
}

internal fun ExpenseEntity.cloudValues(includeKitLink: Boolean): JsonObject = buildJsonObject {
    if (includeKitLink) put("kitId", kitId?.toString())
    put("category", category.name)
    put("amount", amount)
    put("date", Instant.ofEpochMilli(date).atOffset(ZoneOffset.UTC).toLocalDate().toString())
    put("shop", shop)
    put("note", note)
}

internal fun CloudKit.toLocal(availableCoverId: UUID? = null): KitEntity = KitEntity(
    id = id.recordId(),
    name = name,
    grade = KitGrade.valueOf(grade),
    series = series,
    scale = scale,
    status = KitStatus.valueOf(status),
    targetPrice = targetPrice,
    rating = rating,
    notes = notes,
    startedAt = startedAt?.epochMillis(),
    completedAt = completedAt?.epochMillis(),
    createdAt = createdAt.epochMillis(),
    updatedAt = updatedAt.epochMillis(),
    coverPhotoId = availableCoverId?.takeIf { it.toString() == coverPhotoId },
)

internal fun CloudStage.toLocal(): BuildStageEntity = BuildStageEntity(
    id = id.recordId(),
    kitId = kitId.recordId(),
    template = StageTemplate.valueOf(template),
    name = name,
    position = position,
    state = StageState.valueOf(state),
    completedAt = completedAt?.epochMillis(),
    createdAt = createdAt.epochMillis(),
    updatedAt = updatedAt.epochMillis(),
)

internal fun CloudJournal.toLocal(): BuildLogEntity = BuildLogEntity(
    id = id.recordId(),
    kitId = kitId.recordId(),
    loggedAt = loggedAt.epochMillis(),
    title = title,
    body = body,
    createdAt = createdAt.epochMillis(),
    updatedAt = updatedAt.epochMillis(),
)

internal fun CloudSession.toLocal(): BuildSessionEntity = BuildSessionEntity(
    id = id.recordId(),
    kitId = kitId.recordId(),
    startedAt = startedAt.epochMillis(),
    endedAt = endedAt.epochMillis(),
    durationMs = durationMs,
    note = note,
    createdAt = createdAt.epochMillis(),
    updatedAt = updatedAt.epochMillis(),
)

internal fun CloudExpense.toLocal(): ExpenseEntity = ExpenseEntity(
    id = id.recordId(),
    kitId = kitId?.recordId(),
    category = ExpenseCategory.valueOf(category),
    amount = amount,
    date = LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    shop = shop,
    note = note,
    createdAt = createdAt.epochMillis(),
    updatedAt = updatedAt.epochMillis(),
)

internal fun String.recordId(): UUID = UUID.fromString(this).also { require(it.toString() == this) }

private fun String.epochMillis(): Long = Instant.parse(this).toEpochMilli()

private fun Long.utcText(): String = Instant.ofEpochMilli(this).toString()
