package id.my.chromazone.nubmark.data.sync

import id.my.chromazone.nubmark.data.remote.CloudChange
import id.my.chromazone.nubmark.data.remote.CloudEntity
import id.my.chromazone.nubmark.data.remote.cloudJson
import kotlinx.serialization.json.JsonPrimitive

internal val CloudEntity.wireName: String
    get() = (cloudJson.encodeToJsonElement(CloudEntity.serializer(), this) as JsonPrimitive).content

internal val CloudChange.recordKey: Pair<String, Long>
    get() = when (this) {
        is CloudChange.Kit -> record.id to record.revision
        is CloudChange.Stage -> record.id to record.revision
        is CloudChange.Journal -> record.id to record.revision
        is CloudChange.Session -> record.id to record.revision
        is CloudChange.Expense -> record.id to record.revision
        is CloudChange.Photo -> record.id to record.revision
        is CloudChange.Tombstone -> id to revision
    }

internal fun CloudChange.wireBody(): String = when (this) {
    is CloudChange.Kit -> cloudJson.encodeToString(CloudChange.Kit.serializer(), this)
    is CloudChange.Stage -> cloudJson.encodeToString(CloudChange.Stage.serializer(), this)
    is CloudChange.Journal -> cloudJson.encodeToString(CloudChange.Journal.serializer(), this)
    is CloudChange.Session -> cloudJson.encodeToString(CloudChange.Session.serializer(), this)
    is CloudChange.Expense -> cloudJson.encodeToString(CloudChange.Expense.serializer(), this)
    is CloudChange.Photo -> cloudJson.encodeToString(CloudChange.Photo.serializer(), this)
    is CloudChange.Tombstone -> cloudJson.encodeToString(CloudChange.Tombstone.serializer(), this)
}
