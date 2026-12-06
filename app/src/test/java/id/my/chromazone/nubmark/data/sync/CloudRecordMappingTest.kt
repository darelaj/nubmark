package id.my.chromazone.nubmark.data.sync

import id.my.chromazone.nubmark.data.remote.CloudChange
import id.my.chromazone.nubmark.data.remote.CloudEntity
import id.my.chromazone.nubmark.data.remote.CloudExpense
import id.my.chromazone.nubmark.data.remote.CloudJournal
import id.my.chromazone.nubmark.data.remote.CloudKit
import id.my.chromazone.nubmark.data.remote.CloudSession
import id.my.chromazone.nubmark.data.remote.CloudStage
import id.my.chromazone.nubmark.data.remote.cloudJson
import java.time.Instant
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class CloudRecordMappingTest {
    @Test
    fun kitMappingPreservesStatusAndDefersUnknownCover() {
        val item = CloudKit(KIT, 3, NOW, NOW, "Fixture", "HG", "BUILDING", coverPhotoId = LEAF)
        assertNull(item.toLocal().coverPhotoId)
        val local = item.toLocal(LEAF.recordId())
        assertEquals(LEAF, local.coverPhotoId.toString())
        val wire = local.cloudValues()
        assertEquals("BUILDING", wire.getValue("status").jsonPrimitive.content)
        assertEquals(JsonNull, wire["rating"])
        assertFalse("coverPhotoId" in wire)
        assertFalse("revision" in wire)
        assertEquals(LEAF, local.cloudValues(includeCover = true).getValue("coverPhotoId").jsonPrimitive.content)
        assertEquals(JsonNull, local.copy(coverPhotoId = null).cloudValues(includeCover = true)["coverPhotoId"])
    }

    @Test
    fun stagesJournalAndSessionsKeepTheirTimestampsAndMeasuredDuration() {
        val stage = CloudStage(LEAF, 1, NOW, NOW, KIT, "ARMOR", 2, "DONE", completedAt = NOW)
        assertEquals(NOW, stage.toLocal().cloudValues().getValue("completedAt").jsonPrimitive.content)
        assertFalse("kitId" in stage.toLocal().cloudValues())
        val journal = CloudJournal(LEAF, 1, NOW, NOW, KIT, NOW, "Fitted parts")
        assertEquals("Fitted parts", journal.toLocal().cloudValues().getValue("body").jsonPrimitive.content)
        val session = CloudSession(LEAF, 1, NOW, NOW, KIT, NOW, LATER, 22000)
        val wire = session.toLocal().cloudValues()
        assertEquals(22000L, wire.getValue("durationMs").jsonPrimitive.long)
        assertEquals(LATER, wire.getValue("endedAt").jsonPrimitive.content)
    }

    @Test
    fun expenseMappingLeavesIdrExactAndKeepsTheDateInUtc() {
        val expense = CloudExpense(LEAF, 1, NOW, NOW, "KIT", Long.MAX_VALUE, "2026-12-05", kitId = KIT)
        val local = expense.toLocal()
        assertEquals(Instant.parse("2026-12-05T00:00:00Z").toEpochMilli(), local.date)
        val create = local.cloudValues(includeKitLink = true)
        assertEquals(KIT, create.getValue("kitId").jsonPrimitive.content)
        assertEquals(Long.MAX_VALUE, create.getValue("amount").jsonPrimitive.long)
        assertEquals("2026-12-05", create.getValue("date").jsonPrimitive.content)
        assertFalse("kitId" in local.cloudValues(includeKitLink = false))
    }

    @Test
    fun mappingRejectsNoncanonicalIdentifiersBeforeTheyReachRoom() {
        assertThrows(IllegalArgumentException::class.java) { LEAF.uppercase().recordId() }
        assertThrows(IllegalArgumentException::class.java) { "1-1-1-1-1".recordId() }
    }

    @Test
    fun storedFeedChangesDecodeBackToTheirTypedRecordAndKeepTheWireEntity() {
        val original = CloudChange.Kit(
            CloudEntity.KIT, CloudKit(KIT, 3, NOW, NOW, "Fixture", "HG", "BUILDING"),
        )
        val decoded = cloudJson.decodeFromString<CloudChange>(original.wireBody())
        assertEquals(original, decoded)
        assertEquals(KIT to 3L, decoded.recordKey)
        assertEquals("kit", decoded.entity.wireName)
    }

    private companion object {
        const val KIT = "71b360c0-9a93-4bc1-9163-2267c0d80d92"
        const val LEAF = "dd482add-638e-4017-9586-ead89c2b2cca"
        const val NOW = "2026-12-05T20:00:00Z"
        const val LATER = "2026-12-05T20:02:00Z"
    }
}
