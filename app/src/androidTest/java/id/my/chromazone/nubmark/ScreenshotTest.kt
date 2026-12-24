package id.my.chromazone.nubmark

import android.app.LocaleManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.LocaleList
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.BuildLogEntity
import id.my.chromazone.nubmark.data.local.BuildSessionEntity
import id.my.chromazone.nubmark.data.local.BuildStageEntity
import id.my.chromazone.nubmark.data.local.ExpenseEntity
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.KitPhotoEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitPhotoType
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.model.StageState
import id.my.chromazone.nubmark.domain.model.StageTemplate
import id.my.chromazone.nubmark.domain.model.kitPhotoPath
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Saves pictures of the main screens for people to review. It compares nothing, but it fails when
 * something on those screens can be tapped and has no text for a screen reader.
 *
 * Gradle passes the output directory and copies the pictures to
 * `app/build/outputs/connected_android_test_additional_output`.
 */
@SdkSuppress(minSdkVersion = 33)
@RunWith(AndroidJUnit4::class)
class ScreenshotTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun english() = capture("en", fontScale = 1f)

    @Test
    fun englishLargeText() = capture("en", fontScale = 2f)

    @Test
    fun indonesian() = capture("id", fontScale = 1f)

    @Test
    fun indonesianLargeText() = capture("id", fontScale = 2f)

    private fun capture(language: String, fontScale: Float) {
        val output = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        assumeTrue("Requires the output directory that Gradle passes", output != null)
        val directory = File(output!!, "$language-font-${(fontScale * 100).toInt()}")
        check(directory.isDirectory || directory.mkdirs()) { "Cannot create $directory" }

        val locales = context.getSystemService(LocaleManager::class.java)
        val previousLocales = locales.applicationLocales
        val previousScale = shell("settings get system font_scale").toFloatOrNull() ?: 1f
        val fixture = Fixture()
        val database = NubmarkDatabase.open(context)
        try {
            runBlocking { fixture.insert(database) }
            locales.applicationLocales = LocaleList.forLanguageTags(language)
            shell("settings put system font_scale $fontScale")
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitUntil(timeoutMillis = 30_000) {
                    var ready = false
                    scenario.onActivity {
                        val current = it.resources.configuration
                        ready = current.fontScale == fontScale &&
                            current.locales[0].language == Locale.forLanguageTag(language).language
                    }
                    ready
                }
                Tour(directory, language, fixture.building.name, fixture.completed.name).run()
            }
        } finally {
            try {
                shell("settings put system font_scale $previousScale")
                locales.applicationLocales = previousLocales
            } finally {
                try {
                    runBlocking { fixture.delete(database) }
                } finally {
                    database.close()
                }
            }
        }
    }

    private inner class Tour(
        private val directory: File,
        language: String,
        private val buildingKit: String,
        private val completedKit: String,
    ) {
        private val strings = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
        )
        private val vertical = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        private var number = 0
        private val unlabeled = mutableListOf<String>()

        fun run() {
            waitForText(string(R.string.home_total_kits))
            capturePages("home", limit = 5)
            openTab(R.string.tab_collection, buildingKit)
            capturePages("collection", limit = 2)
            openTab(R.string.tab_wishlist, WISHLIST_KIT)
            capturePages("wishlist", limit = 2)

            openTab(R.string.tab_builds, buildingKit)
            press(buildingKit)
            val detail = kitDetail()
            detail.performScrollToKey("kitOverview")
            waitForText(string(R.string.timer_start))
            press(string(R.string.timer_start))
            waitForText(string(R.string.timer_pause))
            detail.performScrollToIndex(0)
            capturePages("kit-detail")
            listOf(
                "journal" to R.string.kit_detail_journal,
                "photos" to R.string.kit_detail_photos,
                "notes" to R.string.kit_detail_notes,
            ).forEach { (name, label) ->
                detail.performScrollToKey("detailTabs")
                compose.onNode(hasText(string(label)) and isSelectable())
                    .performSemanticsAction(SemanticsActions.OnClick)
                capturePages("kit-$name", limit = 2)
            }
            back()
            waitForText(string(R.string.timer_title))
            capturePages("builds", limit = 2)

            openTab(R.string.tab_profile, string(R.string.statistics_title))
            capturePages("profile", limit = 2)
            press(string(R.string.statistics_title))
            waitForText(string(R.string.statistics_grade))
            capturePages("statistics")
            back()
            waitForText(string(R.string.expense_title))
            press(string(R.string.expense_title))
            waitForText(string(R.string.expense_total))
            capturePages("expenses", limit = 2)
            back()
            waitForText(string(R.string.about_title))
            press(string(R.string.about_title))
            waitForText(string(R.string.about_policy))
            capturePages("about", limit = 2)
            back()

            openTab(R.string.tab_home, string(R.string.home_total_kits))
            press(completedKit)
            val completed = kitDetail()
            capturePages("completed-kit", limit = 2)
            completed.performScrollToKey("kitOverview")
            press(string(R.string.build_card_share))
            waitForText(string(R.string.build_card_send))
            number++
            save("%02d-build-card-1.png".format(Locale.ROOT, number))
            press(string(R.string.form_close))
            back()
            waitForText(string(R.string.home_total_kits))
            compose.onNodeWithContentDescription(string(R.string.form_title_collection))
                .performSemanticsAction(SemanticsActions.OnClick)
            waitForText(string(R.string.form_save_collection))
            capturePages("add-kit")
            check(unlabeled.isEmpty()) { "No screen reader text for: ${unlabeled.joinToString()}" }
        }

        private fun kitDetail(): SemanticsNodeInteraction {
            waitForText(string(R.string.kit_detail_title))
            // The photo pager also scrolls to an index, but sideways.
            val page = hasScrollToIndexAction() and vertical
            compose.waitUntil(timeoutMillis = 30_000) { compose.onAllNodes(page).fetchSemanticsNodes().size == 1 }
            return compose.onNode(page)
        }

        private fun string(id: Int) = strings.getString(id)

        private fun waitForText(text: String) {
            compose.waitUntil(timeoutMillis = 30_000) {
                compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        }

        private fun openTab(tab: Int, expected: String) {
            compose.onNode(hasText(string(tab)) and isSelectable()).performSemanticsAction(SemanticsActions.OnClick)
            waitForText(expected)
        }

        private fun back() {
            compose.onNodeWithContentDescription(string(R.string.form_back))
                .performSemanticsAction(SemanticsActions.OnClick)
        }

        private fun press(text: String) {
            compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
        }

        /** Saves the visible part, then scrolls down and repeats until the end or [limit]. */
        private fun capturePages(name: String, limit: Int = 4) {
            number++
            for (page in 1..limit) {
                save("%02d-%s-%d.png".format(Locale.ROOT, number, name, page))
                val before = compose.onAllNodes(vertical).fetchSemanticsNodes().firstOrNull() ?: return
                val position = before.config[SemanticsProperties.VerticalScrollAxisRange].value()
                val distance = before.size.height * 0.8f
                compose.onAllNodes(vertical).onFirst()
                    .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
                compose.waitForIdle()
                val after = compose.onAllNodes(vertical).fetchSemanticsNodes().firstOrNull() ?: return
                if (after.config[SemanticsProperties.VerticalScrollAxisRange].value() == position) return
            }
        }

        private fun save(file: String) {
            val loading = SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate,
            )
            compose.waitUntil(timeoutMillis = 30_000) {
                compose.onAllNodes(loading).fetchSemanticsNodes().isEmpty()
            }
            compose.waitForIdle()
            compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { node ->
                val texts = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                if (texts.all { it.isBlank() }) unlabeled += "$file at ${node.boundsInRoot}"
            }
            // Photos load in the background, and the emulator shows a finished frame slightly later.
            SystemClock.sleep(300)
            val picture = checkNotNull(instrumentation.uiAutomation.takeScreenshot()) { "No screenshot for $file" }
            try {
                File(directory, file).outputStream().use {
                    check(picture.compress(Bitmap.CompressFormat.PNG, 100, it)) { "Cannot save $file" }
                }
            } finally {
                picture.recycle()
            }
        }
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader().use { it.readText().trim() }

    private inner class Fixture {
        private val photos = List(3) { UUID.randomUUID() }
        val building = kit("Gundam Barbatos Lupus Rex", KitGrade.MG, "1/100", KitStatus.BUILDING, 5).copy(
            series = "Iron-Blooded Orphans",
            notes = "Panel line with dark gray. Matte top coat after the decals are dry.",
            startedAt = DAY,
            coverPhotoId = photos[0],
        )
        val completed = kit("RX-78-2 Gundam", KitGrade.RG, "1/144", KitStatus.COMPLETED, 4)
            .copy(startedAt = DAY - 30 * DAY_MS, completedAt = DAY - 9 * DAY_MS, coverPhotoId = photos[1])
        private val kits = listOf(
            building,
            completed,
            kit("Zaku II Char Aznable Custom Ver. 2.0 Limited Clear Color", KitGrade.HG, "1/144", KitStatus.BACKLOG, 3),
            kit("Sazabi", KitGrade.SD, null, KitStatus.BACKLOG, 2),
            kit(WISHLIST_KIT, KitGrade.PG, "1/60", KitStatus.WISHLIST, 1).copy(targetPrice = 3_850_000),
            kit("Sinanju", KitGrade.MG, "1/100", KitStatus.WISHLIST, 0).copy(targetPrice = 1_150_000),
        )
        private val expenses = listOf(
            expense(building.id, ExpenseCategory.KIT, 785_000, "Hobby shop"),
            expense(completed.id, ExpenseCategory.KIT, 425_000, null),
            expense(null, ExpenseCategory.PAINT, 96_000, "Paint corner"),
            expense(null, ExpenseCategory.TOOL, 1_250_000, null),
        )

        suspend fun insert(database: NubmarkDatabase) {
            kits.forEach { database.kits().insert(it) }
            expenses.forEach { database.expenses().insert(it) }
            database.buildStages().insert(
                StageTemplate.entries.mapIndexed { index, template ->
                    BuildStageEntity(
                        id = UUID.randomUUID(),
                        kitId = building.id,
                        template = template,
                        position = index,
                        state = if (index < 3) StageState.DONE else StageState.TODO,
                        completedAt = DAY.takeIf { index < 3 },
                        createdAt = DAY,
                        updatedAt = DAY,
                    )
                },
            )
            listOf("Inner frame" to "Finished both legs.", "Armor" to "Test fit before painting the chest parts.")
                .forEachIndexed { index, (title, body) ->
                    val time = DAY + index * DAY_MS
                    database.buildLogs().insert(
                        BuildLogEntity(UUID.randomUUID(), building.id, time, title, body, time, time),
                    )
                }
            val sessions = listOf(building to 5_400_000L, building to 2_715_000L, completed to 27_900_000L)
            sessions.forEach { (kit, duration) ->
                database.buildSessions().insert(
                    BuildSessionEntity(
                        UUID.randomUUID(), kit.id, DAY, DAY + duration, duration, createdAt = DAY, updatedAt = DAY,
                    ),
                )
            }
            photo(database, photos[0], building.id, KitPhotoType.BOX, 900, 1200, "#C62828")
            photo(database, photos[1], completed.id, KitPhotoType.FINAL, 900, 1200, "#1565C0")
            photo(database, photos[2], building.id, KitPhotoType.WIP, 1200, 900, "#2E7D32")
        }

        suspend fun delete(database: NubmarkDatabase) {
            expenses.forEach { database.expenses().delete(it) }
            kits.forEach { database.kits().delete(it) }
            photos.forEach {
                File(context.filesDir, kitPhotoPath(it, thumbnail = false)).parentFile?.deleteRecursively()
            }
        }

        private suspend fun photo(
            database: NubmarkDatabase,
            id: UUID,
            kitId: UUID,
            type: KitPhotoType,
            width: Int,
            height: Int,
            color: String,
        ) {
            val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val paint = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, width.toFloat(), height.toFloat(), Color.parseColor(color), Color.LTGRAY,
                        Shader.TileMode.CLAMP,
                    )
                }
                Canvas(picture).drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                listOf(false, true).forEach { thumbnail ->
                    val file = File(context.filesDir, kitPhotoPath(id, thumbnail))
                    file.parentFile?.mkdirs()
                    file.outputStream().use { check(picture.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
                }
            } finally {
                picture.recycle()
            }
            database.kitPhotos().insert(
                KitPhotoEntity(
                    id, kitId, type, null, kitPhotoPath(id, thumbnail = false), kitPhotoPath(id, thumbnail = true),
                    DAY, DAY,
                ),
            )
        }

        private fun kit(name: String, grade: KitGrade, scale: String?, status: KitStatus, order: Int) = KitEntity(
            id = UUID.randomUUID(),
            name = name,
            grade = grade,
            scale = scale,
            status = status,
            createdAt = DAY,
            updatedAt = DAY + order,
        )

        private fun expense(kitId: UUID?, category: ExpenseCategory, amount: Long, shop: String?) =
            ExpenseEntity(UUID.randomUUID(), kitId, category, amount, DAY, shop, createdAt = DAY, updatedAt = DAY)
    }

    private companion object {
        const val DAY_MS = 86_400_000L

        /** 2026-12-01 at noon UTC. */
        const val DAY = 1_796_126_400_000L
        const val WISHLIST_KIT = "Unicorn Gundam Perfectibility"
    }
}
