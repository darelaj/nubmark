package id.my.chromazone.nubmark.data.remote

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonContentPolymorphicSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
internal class Credentials(val email: String, val password: String)

@Serializable
internal class RefreshCredential(val refreshToken: String)

@Serializable
internal class CloudTokenPair(
    val tokenType: String,
    val accessToken: String,
    val expiresIn: Int,
    val refreshToken: String,
)

@Serializable
internal class CloudAccount(val id: String, val email: String, val createdAt: String)

@Serializable
internal data class CloudError(val code: String, val message: String, val requestId: String)

@Serializable
internal enum class CloudEntity {
    @SerialName("kit") KIT,
    @SerialName("buildStage") STAGE,
    @SerialName("buildLogEntry") JOURNAL,
    @SerialName("buildSession") SESSION,
    @SerialName("expense") EXPENSE,
    @SerialName("kitPhoto") PHOTO,
}

@Serializable
internal enum class CloudAction {
    @SerialName("create") CREATE,
    @SerialName("update") UPDATE,
    @SerialName("delete") DELETE,
}

@Serializable
internal enum class CloudOutcome {
    @SerialName("applied") APPLIED,
    @SerialName("replayed") REPLAYED,
}

@Serializable
internal data class CloudOperation(
    val operationId: String,
    val entity: CloudEntity,
    val recordId: String,
    val action: CloudAction,
    val parentKitId: String? = null,
    val expectedRevision: Long? = null,
    val values: JsonObject? = null,
)

@Serializable
internal data class CloudPushBatch(val operations: List<CloudOperation>)

@Serializable
internal data class CloudAcknowledgment(
    val operationId: String,
    val entity: CloudEntity,
    val recordId: String,
    val revision: Long,
    val outcome: CloudOutcome,
)

@Serializable
internal data class CloudPushResult(val results: List<CloudAcknowledgment>)

@Serializable
internal data class CloudChangePage(
    val changes: List<CloudChange>,
    val nextCursor: String?,
    val hasMore: Boolean,
)

@Serializable(with = CloudChangeSerializer::class)
internal sealed interface CloudChange {
    val entity: CloudEntity

    @Serializable
    data class Kit(override val entity: CloudEntity, val record: CloudKit) : CloudChange

    @Serializable
    data class Stage(override val entity: CloudEntity, val record: CloudStage) : CloudChange

    @Serializable
    data class Journal(override val entity: CloudEntity, val record: CloudJournal) : CloudChange

    @Serializable
    data class Session(override val entity: CloudEntity, val record: CloudSession) : CloudChange

    @Serializable
    data class Expense(override val entity: CloudEntity, val record: CloudExpense) : CloudChange

    @Serializable
    data class Photo(override val entity: CloudEntity, val record: CloudPhoto) : CloudChange

    @Serializable
    data class Tombstone(
        override val entity: CloudEntity,
        val id: String,
        val revision: Long,
        val deletedAt: String,
    ) : CloudChange
}

internal object CloudChangeSerializer :
    JsonContentPolymorphicSerializer<CloudChange>(CloudChange::class) {
    override fun selectDeserializer(element: JsonElement): DeserializationStrategy<CloudChange> {
        val change = element as? JsonObject ?: throw SerializationException("Invalid sync change")
        if ("deletedAt" in change && "record" !in change) return CloudChange.Tombstone.serializer()
        return when ((change["entity"] as? JsonPrimitive)?.content) {
            "kit" -> CloudChange.Kit.serializer()
            "buildStage" -> CloudChange.Stage.serializer()
            "buildLogEntry" -> CloudChange.Journal.serializer()
            "buildSession" -> CloudChange.Session.serializer()
            "expense" -> CloudChange.Expense.serializer()
            "kitPhoto" -> CloudChange.Photo.serializer()
            else -> throw SerializationException("Unknown sync change entity")
        }
    }
}

@Serializable
internal data class CloudKit(
    val id: String,
    val revision: Long,
    val createdAt: String,
    val updatedAt: String,
    val name: String,
    val grade: String,
    val status: String,
    val series: String? = null,
    val scale: String? = null,
    val targetPrice: Long? = null,
    val rating: Int? = null,
    val notes: String? = null,
    val startedAt: String? = null,
    val completedAt: String? = null,
    val coverPhotoId: String? = null,
)

@Serializable
internal data class CloudStage(
    val id: String,
    val revision: Long,
    val createdAt: String,
    val updatedAt: String,
    val kitId: String,
    val template: String,
    val position: Int,
    val state: String,
    val name: String? = null,
    val completedAt: String? = null,
)

@Serializable
internal data class CloudJournal(
    val id: String,
    val revision: Long,
    val createdAt: String,
    val updatedAt: String,
    val kitId: String,
    val loggedAt: String,
    val body: String,
    val title: String? = null,
)

@Serializable
internal data class CloudSession(
    val id: String,
    val revision: Long,
    val createdAt: String,
    val updatedAt: String,
    val kitId: String,
    val startedAt: String,
    val endedAt: String,
    val durationMs: Long,
    val note: String? = null,
)

@Serializable
internal data class CloudExpense(
    val id: String,
    val revision: Long,
    val createdAt: String,
    val updatedAt: String,
    val category: String,
    val amount: Long,
    val date: String,
    val kitId: String? = null,
    val shop: String? = null,
    val note: String? = null,
)

@Serializable
internal data class CloudCover(val coverPhotoId: String?)

@Serializable
internal data class CloudPhoto(
    val id: String,
    val revision: Long,
    val createdAt: String,
    val updatedAt: String,
    val kitId: String,
    val type: String,
    val entryId: String? = null,
)
