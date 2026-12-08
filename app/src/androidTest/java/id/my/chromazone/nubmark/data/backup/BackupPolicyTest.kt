package id.my.chromazone.nubmark.data.backup

import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.domain.model.KIT_PHOTO_DIRECTORY
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
class BackupPolicyTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun cloudRulesExcludeAppDataAndDeviceTransferKeepsTheDatabaseWithPhotos() {
        val domains = setOf(
            "root", "file", "database", "sharedpref", "external",
            "device_root", "device_file", "device_database", "device_sharedpref",
        )
        val excluded = domains.mapTo(hashSetOf()) { Rule("exclude", it, ".") }
        assertEquals(excluded, rules(R.xml.backup_rules).getValue("legacy"))
        val modern = rules(R.xml.data_extraction_rules)
        assertEquals(excluded, modern.getValue("cloud-backup"))

        val database = context.getDatabasePath("nubmark.db")
        val media = File(context.filesDir, KIT_PHOTO_DIRECTORY)
        val transfer = modern.getValue("device-transfer")
        assertEquals(setOf(Rule("include", "database", database.name), Rule("include", "file", media.name)), transfer)

        val activeTimer = context.preferencesDataStoreFile("nubmark_timer").relativeTo(context.filesDir)
        assertEquals("datastore/nubmark_timer.preferences_pb", activeTimer.invariantSeparatorsPath)
        assertFalse(transfer.any { it.domain == "file" && (activeTimer.path == it.path || activeTimer.path.startsWith(it.path + "/")) })
    }

    private fun rules(resource: Int): Map<String, Set<Rule>> {
        val parser = context.resources.getXml(resource)
        val result = mutableMapOf<String, MutableSet<Rule>>()
        var section = "legacy"
        try {
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType != XmlPullParser.START_TAG) continue
                when (parser.name) {
                    "cloud-backup", "device-transfer" -> section = parser.name
                    "include", "exclude" -> result.getOrPut(section) { mutableSetOf() }.add(
                        Rule(parser.name, parser.getAttributeValue(null, "domain"), parser.getAttributeValue(null, "path")),
                    )
                }
            }
        } finally {
            parser.close()
        }
        return result
    }

    private data class Rule(val action: String, val domain: String, val path: String)
}
