package id.my.chromazone.nubmark

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.printToString
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.BuildSessionEntity
import id.my.chromazone.nubmark.data.local.ExpenseEntity
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.domain.model.ExpenseCategory
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import java.io.File
import java.text.NumberFormat
import java.util.Currency
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun wishlistOnlyHomeOffersFirstKitAndUpdatesWhenItIsSaved() {
        val wish = kit("Wishlisted kit", KitStatus.WISHLIST, 1)
        val newName = "First owned kit ${UUID.randomUUID().toString().take(8)}"
        withKits(wish, cleanupName = newName) {
            waitForText(string(R.string.home_empty_title))
            compose.onNodeWithText(string(R.string.home_total_kits)).assertDoesNotExist()
            compose.onNodeWithText(wish.name).assertDoesNotExist()
            compose.onNodeWithText(string(R.string.collection_first_kit)).performScrollTo().performClick()

            compose.onNodeWithContentDescription(string(R.string.form_name)).performScrollTo().performTextInput(newName)
            compose.onNodeWithContentDescription(string(R.string.form_grade)).performScrollTo().performClick()
            compose.onNodeWithText("HG").performClick()
            compose.onNodeWithContentDescription(string(R.string.form_scale)).performScrollTo().performTextInput("1/144")
            compose.onNodeWithText(string(R.string.form_save_collection)).performScrollTo().performSave()

            waitForText(newName)
            assertCount(R.string.home_total_kits, "1")
            assertCount(R.string.status_backlog, "1")
            assertCount(R.string.status_building, "0")
            assertCount(R.string.status_completed, "0")
            compose.onNodeWithText(wish.name).assertDoesNotExist()
        }
    }

    @Test
    fun homeCountsAllOwnedKitsAndOpensKitDetailAndStatusFilters() {
        val old = kit("Old backlog kit", KitStatus.BACKLOG, 100)
        val backlog = kit("Recent backlog kit", KitStatus.BACKLOG, 200)
        val building = kit("Current build", KitStatus.BUILDING, 300)
        val completed = kit("Latest completed kit", KitStatus.COMPLETED, 400)
            .copy(series = "Test series", notes = "Test finishing notes")
        val wish = kit("Newer Wishlist kit", KitStatus.WISHLIST, 500)
        withKits(old, backlog, building, completed, wish) {
            waitForText(string(R.string.home_total_kits))
            assertCount(R.string.home_total_kits, "4")
            assertCount(R.string.status_backlog, "2")
            assertCount(R.string.status_building, "1")
            assertCount(R.string.status_completed, "1")

            compose.onNodeWithText(completed.name).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(building.name).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(backlog.name).performScrollTo().assertIsDisplayed()
            assertTrue(positionOf(completed.name) < positionOf(building.name))
            assertTrue(positionOf(building.name) < positionOf(backlog.name))
            compose.onNodeWithText(old.name).assertDoesNotExist()
            compose.onNodeWithText(wish.name).assertDoesNotExist()

            compose.onNodeWithText(completed.name).performScrollTo().performClick()
            waitForText(string(R.string.kit_detail_title))
            compose.onNodeWithText(completed.name).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Test series").performScrollTo().assertIsDisplayed()
            openDetailTab(R.string.kit_detail_notes)
            compose.onNodeWithText("Test finishing notes").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(string(R.string.kit_edit)).performClick()
            waitForText(string(R.string.form_title_edit))
            val editedName = "Renamed completed kit"
            compose.onNodeWithContentDescription(string(R.string.form_name))
                .performScrollTo().performTextReplacement(editedName)
            compose.onNodeWithText(string(R.string.form_save_edit)).performScrollTo().performSave()
            waitForText(string(R.string.kit_detail_title))
            waitForText(editedName)
            compose.onNodeWithText(editedName).performScrollTo().assertIsDisplayed()
            compose.onNodeWithContentDescription(string(R.string.form_back)).performClick()

            compose.onNode(hasText(string(R.string.status_building)) and hasText("1") and hasClickAction())
                .performScrollTo().performClick()
            waitForText(building.name)
            compose.onNodeWithText(string(R.string.tab_collection)).assertIsSelected()
            compose.onNode(hasText(string(R.string.status_building)) and isSelectable()).assertIsSelected()
            compose.onNodeWithText(backlog.name).assertDoesNotExist()

            compose.onNodeWithText(building.name).performClick()
            waitForText(string(R.string.kit_detail_title))
            compose.onNodeWithText(building.name).assertIsDisplayed()
            compose.onNodeWithText(string(R.string.kit_edit)).performClick()
            waitForText(string(R.string.form_delete_kit))
            compose.onNodeWithText(string(R.string.form_delete_kit)).performScrollTo().performClick()
            compose.onNodeWithText(string(R.string.form_confirm_delete)).performClick()
            waitForText(string(R.string.kit_list_no_results))
            compose.onNodeWithText(string(R.string.tab_collection)).assertIsSelected()
        }
    }

    @Test
    fun startingABuildShowsPersistedStagesAndOnlyApplicableStagesCount() {
        val backlog = kit("Build checklist kit", KitStatus.BACKLOG, 100)
        withKits(backlog) {
            waitForText(backlog.name)
            compose.onNodeWithText(backlog.name).performScrollTo().performClick()
            waitForText(string(R.string.build_start))
            compose.onNodeWithText(string(R.string.build_start)).performScrollTo().performClick()
            val unboxing = string(R.string.build_stage_unboxing)
            val frame = string(R.string.build_stage_frame)
            waitForText(unboxing)
            compose.onNodeWithContentDescription(unboxing).performScrollTo().performClick()
            waitForText(context.resources.getQuantityString(R.plurals.build_stage_progress, 7, 1, 7, 14))
            compose.onNodeWithContentDescription(context.getString(R.string.build_stage_options, frame))
                .performScrollTo().performClick()
            compose.onNodeWithText(string(R.string.build_stage_skip)).performClick()
            val expected = context.resources.getQuantityString(R.plurals.build_stage_progress, 6, 1, 6, 17)
            waitForText(expected)
            compose.onNodeWithText(expected).performScrollTo().assertIsDisplayed()

            compose.onNodeWithContentDescription(string(R.string.form_back)).performClick()
            waitForText(backlog.name)
            compose.onNodeWithText(backlog.name).performScrollTo().performClick()
            waitForText(expected)
            compose.onNodeWithText(expected).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun buildsTabShowsOnlyActiveKitsAndSharesSavedProgressWithCollectionAndHome() {
        val backlog = kit("Ready to build", KitStatus.BACKLOG, 100)
        val other = kit("Later backlog kit", KitStatus.BACKLOG, 90)
        val completed = kit("Finished build", KitStatus.COMPLETED, 80)
        val wish = kit("Wishlist model", KitStatus.WISHLIST, 70)
        withKits(backlog, other, completed, wish) {
            waitForText(string(R.string.tab_builds))
            compose.onNodeWithText(string(R.string.tab_builds)).performClick()
            waitForText(string(R.string.empty_builds))
            compose.onNodeWithText(string(R.string.builds_browse_collection)).performClick()
            waitForText(backlog.name)
            compose.onNodeWithText(backlog.name).performClick()
            waitForText(string(R.string.build_start))
            compose.onNodeWithText(string(R.string.build_start)).performScrollTo().performClick()
            val unboxing = string(R.string.build_stage_unboxing)
            waitForText(unboxing)
            compose.onNodeWithContentDescription(unboxing).performScrollTo().performClick()
            val stageProgress = context.resources.getQuantityString(R.plurals.build_stage_progress, 7, 1, 7, 14)
            waitForText(stageProgress)
            compose.onNodeWithContentDescription(string(R.string.form_back)).performClick()

            val percent = NumberFormat.getPercentInstance(context.resources.configuration.locales[0]).format(0.14)
            val progressCard = hasText(backlog.name) and hasText(percent) and hasClickAction()
            compose.waitUntil(timeoutMillis = 30_000) { compose.onAllNodes(progressCard).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(progressCard).assertIsDisplayed()
            compose.onNodeWithText(string(R.string.tab_home)).performClick()
            compose.waitUntil(timeoutMillis = 30_000) { compose.onAllNodes(progressCard).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(progressCard).performScrollTo().assertIsDisplayed()

            compose.onNodeWithText(string(R.string.tab_builds)).performClick()
            val stagesCompleted = context.getString(R.string.builds_stages_completed, 1, 7)
            waitForText(stagesCompleted)
            compose.onNodeWithText(other.name).assertDoesNotExist()
            compose.onNodeWithText(completed.name).assertDoesNotExist()
            compose.onNodeWithText(wish.name).assertDoesNotExist()
            // Builds announces progress through the ring, so its card has no percentage text.
            compose.onNode(hasText(backlog.name) and hasText(stagesCompleted) and hasClickAction())
                .assertIsDisplayed().performClick()
            waitForText(stageProgress)
            compose.onNodeWithText(stageProgress).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun timerCanBePausedResumedAndSavedFromTheLauncherAndMiniPlayer() {
        val active = kit("Timed kit", KitStatus.BUILDING, 1_000).copy(startedAt = 1_000)
        withKits(active) {
            waitForText(active.name)
            compose.onNodeWithText(active.name).performScrollTo().performClick()
            waitForText(string(R.string.timer_start))
            compose.onNodeWithText(string(R.string.timer_start)).performScrollTo().performClick()
            waitForText(string(R.string.timer_pause))
            compose.onNodeWithContentDescription(string(R.string.form_back)).performClick()

            waitForText(string(R.string.timer_title))
            compose.onNode(hasText(string(R.string.timer_title)) and hasClickAction()).performClick()
            waitForText(string(R.string.timer_pause))
            compose.onNodeWithText(string(R.string.timer_pause)).performScrollTo().performClick()
            waitForText(string(R.string.timer_resume))
            compose.onNodeWithText(string(R.string.timer_resume)).performScrollTo().performClick()
            waitForText(string(R.string.timer_pause))
            compose.onNodeWithText(string(R.string.timer_stop)).performScrollTo().performClick()
            compose.onNodeWithText(string(R.string.timer_save_session)).performClick()
            waitForText(string(R.string.timer_start))

            val database = NubmarkDatabase.open(context)
            val saved = try {
                runBlocking { database.buildSessions().observeForKit(active.id).first().single() }
            } finally {
                database.close()
            }
            assertEquals(active.id, saved.kitId)
            assertTrue(saved.durationMs > 0)
            val detailList = compose.onNode(hasScrollToIndexAction())
            detailList.performScrollToKey("detailTabs")
            compose.onNodeWithText(string(R.string.kit_detail_journal)).performClick()
            detailList.performScrollToKey("sessions-heading")
            compose.onNodeWithText(string(R.string.timer_sessions)).assertIsDisplayed()
            compose.onNodeWithText(string(R.string.timer_sessions_empty)).assertDoesNotExist()
        }
    }

    @Test
    fun profileAndKitDetailShowTheCorrectExpenseTotals() {
        val owned = kit("Kit with expense", KitStatus.BACKLOG, 1_000)
        val shop = "Expense test ${UUID.randomUUID()}"
        val locale = context.resources.configuration.locales[0]
        val rupiah = NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance("IDR")
            maximumFractionDigits = 0
            minimumFractionDigits = 0
        }

        try {
            withKits(owned) {
                waitForText(string(R.string.tab_profile))
                compose.onNodeWithText(string(R.string.tab_profile)).performClick()
                waitForText(string(R.string.expense_title))
                compose.onNodeWithText(string(R.string.expense_title)).performClick()
                waitForText(string(R.string.expense_empty))
                saveExpense("12000", shop, R.string.expense_category_paint)
                waitForText(rupiah.format(12_000))
                compose.onNodeWithContentDescription(string(R.string.form_back)).performClick()

                compose.onNodeWithText(string(R.string.tab_home)).performClick()
                waitForText(owned.name)
                compose.onNodeWithText(owned.name).performScrollTo().performClick()
                waitForText(string(R.string.kit_detail_notes))
                openDetailTab(R.string.kit_detail_notes)
                compose.onNodeWithText(string(R.string.expense_view_kit)).performScrollTo().performClick()
                waitForText(string(R.string.expense_empty))
                saveExpense("34000", shop, R.string.expense_category_tool)
                waitForText(rupiah.format(34_000))
                compose.onNodeWithText(rupiah.format(12_000)).assertDoesNotExist()
                repeat(2) { compose.onNodeWithContentDescription(string(R.string.form_back)).performClick() }

                compose.onNodeWithText(string(R.string.tab_profile)).performClick()
                compose.onNodeWithText(string(R.string.expense_title)).performClick()
                waitForText(rupiah.format(46_000))
                waitForText(string(R.string.expense_category_paint))
                waitForText(string(R.string.expense_category_tool))
            }
        } finally {
            val database = NubmarkDatabase.open(context)
            try {
                runBlocking {
                    database.expenses().observeLedger(null).first().map { it.expense }
                        .filter { it.shop == shop }.forEach { database.expenses().delete(it) }
                }
            } finally {
                database.close()
            }
        }
    }

    @Test
    fun homeAndProfileShowSavedStatisticsWithoutWishlistGrades() {
        val backlog = kit("Owned HG", KitStatus.BACKLOG, 100)
        val completed = kit("Owned MG", KitStatus.COMPLETED, 200).copy(grade = KitGrade.MG, completedAt = 200)
        val wishlist = kit("Wanted PG", KitStatus.WISHLIST, 300).copy(grade = KitGrade.PG)
        val expenseId = UUID.randomUUID()
        val locale = context.resources.configuration.locales[0]
        val money = NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance("IDR")
            maximumFractionDigits = 0
            minimumFractionDigits = 0
        }.format(175_000)
        val time = context.getString(R.string.timer_duration, 0, 45, 0)
        try {
            withKits(backlog, completed, wishlist, seed = { database ->
                database.expenses().insert(ExpenseEntity(expenseId, null, ExpenseCategory.TOOL, 175_000, 1, createdAt = 1, updatedAt = 1))
                database.buildSessions().insert(
                    BuildSessionEntity(UUID.randomUUID(), completed.id, 100, 2_700_100, 2_700_000, createdAt = 200, updatedAt = 200),
                )
            }) {
                waitForText(string(R.string.home_statistics_heading))
                assertCount(R.string.home_total_kits, "2")
                compose.onNodeWithText(time).performScrollTo().assertIsDisplayed()
                compose.onNodeWithText(money).performScrollTo().assertIsDisplayed()
                compose.onNodeWithText(string(R.string.home_open_statistics)).performScrollTo().performClick()
                waitForText(string(R.string.statistics_grade))
                compose.onNodeWithText("HG").performScrollTo().assertIsDisplayed()
                compose.onNodeWithText("MG").performScrollTo().assertIsDisplayed()
                compose.onNodeWithText("PG").assertDoesNotExist()
                compose.onNodeWithText(time).performScrollTo().assertIsDisplayed()
                compose.onNodeWithContentDescription(string(R.string.form_back)).performClick()

                compose.onNodeWithText(string(R.string.tab_profile)).performClick()
                compose.onNodeWithText(string(R.string.statistics_title)).performClick()
                waitForText(string(R.string.statistics_activity))
                compose.onNodeWithText(money).performScrollTo().assertIsDisplayed()
            }
        } finally {
            val database = NubmarkDatabase.open(context)
            try {
                runBlocking { database.expenses().findById(expenseId)?.let { database.expenses().delete(it) } }
            } finally {
                database.close()
            }
        }
    }

    private fun saveExpense(amount: String, shop: String, category: Int) {
        compose.onNodeWithText(string(R.string.expense_add)).performScrollTo().performClick()
        compose.onNodeWithText(string(category)).performScrollTo().performClick()
        compose.onNodeWithContentDescription(string(R.string.expense_amount)).performScrollTo().performTextInput(amount)
        compose.onNodeWithContentDescription(string(R.string.expense_shop)).performScrollTo().performTextInput(shop)
        compose.onNodeWithText(string(R.string.expense_save)).performSave()
    }

    @Test
    fun journalCanSaveAndDeleteAnEntryFromKitDetail() {
        val backlog = kit("Journal kit", KitStatus.BACKLOG, 100)
        withKits(backlog) {
            waitForText(backlog.name)
            compose.onNodeWithText(backlog.name).performScrollTo().performClick()
            waitForText(string(R.string.kit_detail_journal))
            openDetailTab(R.string.kit_detail_journal)
            waitForText(string(R.string.journal_empty))
            compose.onNodeWithText(string(R.string.journal_add)).performScrollTo().performClick()

            val title = "First coat"
            val body = "Painted the inner frame."
            compose.onNodeWithContentDescription(string(R.string.journal_title)).performTextReplacement(title)
            compose.onNodeWithContentDescription(string(R.string.journal_body)).performTextReplacement(body)
            compose.onNodeWithText(string(R.string.journal_save)).performSave()
            val entry = hasText(title) and hasText(body) and hasClickAction()
            compose.waitUntil(timeoutMillis = 30_000) { compose.onAllNodes(entry).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(entry).performScrollTo().assertIsDisplayed().performClick()

            waitForText(string(R.string.journal_edit))
            compose.onNodeWithText(string(R.string.journal_remove)).performScrollTo().performClick()
            compose.onNodeWithText(string(R.string.form_confirm_delete)).performClick()
            waitForText(string(R.string.journal_empty))
            compose.onNode(entry).assertDoesNotExist()
        }
    }

    @SdkSuppress(minSdkVersion = 33)
    @Test
    fun photosTabImportsThePickersResultAndRemovesTheCover() {
        val kit = kit("Photo gallery kit", KitStatus.BACKLOG, 100)
        val fixture = File.createTempFile("picker-photo", ".jpg", context.cacheDir)
        val bitmap = Bitmap.createBitmap(48, 32, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.BLUE)
            fixture.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it)) }
        } finally {
            bitmap.recycle()
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val monitor = instrumentation.addMonitor(
            IntentFilter(MediaStore.ACTION_PICK_IMAGES).apply { addDataType("image/*") },
            Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(Uri.fromFile(fixture))),
            true,
        )

        try {
            withKits(kit) {
                waitForText(kit.name)
                compose.onNodeWithText(kit.name).performScrollTo().performClick()
                waitForText(string(R.string.kit_detail_photos))
                openDetailTab(R.string.kit_detail_photos)
                waitForText(string(R.string.photo_add))
                compose.onNodeWithText(string(R.string.photo_add)).performScrollTo().performClick()
                compose.onNodeWithText(string(R.string.photo_type_box)).performClick()
                waitForText(string(R.string.photo_cover))
                assertEquals(1, monitor.hits)
                compose.onNodeWithText(string(R.string.photo_remove)).performScrollTo().performClick()
                compose.onNodeWithText(string(R.string.form_confirm_delete)).performClick()
                waitForText(string(R.string.photo_empty))
            }
        } finally {
            instrumentation.removeMonitor(monitor)
            fixture.delete()
        }
    }

    @Test
    fun kitDetailTabsShowWholeSingleLineLabels() {
        val owned = kit("Kit detail tabs fixture", KitStatus.BACKLOG, 100)
        val tabs = listOf(
            R.string.kit_detail_overview,
            R.string.kit_detail_journal,
            R.string.kit_detail_photos,
            R.string.kit_detail_notes,
        )
        val args = InstrumentationRegistry.getArguments()
        withKits(owned) {
            val configuration = context.resources.configuration
            args.getString("nubmarkExpectedLanguage")?.let {
                assertEquals(it, configuration.locales[0].language)
            }
            args.getString("nubmarkExpectedFontScale")?.let {
                assertEquals(it.toFloat(), configuration.fontScale, 0.01f)
                assertTrue(configuration.screenWidthDp <= 360)
            }
            compose.onNodeWithText(string(R.string.tab_collection)).performClick()
            waitForText(owned.name)
            compose.onNodeWithText(owned.name).performScrollTo().performClick()
            waitForText(string(R.string.kit_edit))
            compose.onNode(hasScrollToIndexAction()).performScrollToKey("detailTabs")

            for (id in tabs + tabs.first()) {
                val label = string(id)
                val tab = compose.onNode(hasText(label) and isSelectable())
                tab.performClick().assertIsSelected().assertIsDisplayed()
                val node = tab.fetchSemanticsNode()
                assertTrue("Selected tab is fully visible: $label", node.boundsInRoot.width >= node.size.width - 1)

                val layouts = mutableListOf<TextLayoutResult>()
                compose.onNodeWithText(label, useUnmergedTree = true)
                    .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                val layout = layouts.single()
                assertEquals("Label stays on one line: $label", 1, layout.lineCount)
                assertEquals(label, layout.layoutInput.text.text)
                // The semantics action measures the text again without a width limit, so compare the line itself.
                val textWidth = layout.getLineRight(0) - layout.getLineLeft(0)
                assertTrue(
                    "Label is not clipped: $label (${layout.size}, text width: $textWidth, " +
                        "height overflow: ${layout.didOverflowHeight})",
                    textWidth <= layout.size.width + 1 && !layout.didOverflowHeight,
                )
            }
        }
    }

    /**
     * Scrolls the page, not the tab row. Rounding can leave the last tab 1px outside a row that cannot
     * scroll, and performScrollTo() on that tab never returns.
     */
    private fun openDetailTab(label: Int) {
        compose.onNode(hasScrollToIndexAction()).performScrollToKey("detailTabs")
        compose.onNodeWithText(string(label)).performClick()
    }

    private fun assertCount(label: Int, count: String) {
        val tile = hasText(string(label)) and hasText(count) and hasClickAction()
        compose.waitUntil(timeoutMillis = 30_000) { compose.onAllNodes(tile).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(tile).performScrollTo().assertIsDisplayed()
    }

    private fun positionOf(text: String) =
        compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    private fun waitForText(text: String) {
        try {
            compose.waitUntil(timeoutMillis = 30_000) {
                compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (exception: ComposeTimeoutException) {
            throw AssertionError("Expected to see \"$text\". Current UI:\n${compose.onRoot().printToString()}", exception)
        }
    }

    private fun kit(name: String, status: KitStatus, updatedAt: Long) = KitEntity(
        id = UUID.randomUUID(),
        name = name,
        grade = KitGrade.HG,
        scale = "1/144",
        status = status,
        createdAt = updatedAt,
        updatedAt = updatedAt,
    )

    private fun withKits(
        vararg kits: KitEntity,
        cleanupName: String? = null,
        seed: suspend (NubmarkDatabase) -> Unit = {},
        action: () -> Unit,
    ) {
        // Launch the normal activity against its Room database on a fresh debug installation.
        val database = NubmarkDatabase.open(context)
        try {
            runBlocking {
                kits.forEach { database.kits().insert(it) }
                seed(database)
            }
            ActivityScenario.launch(MainActivity::class.java).use { action() }
        } finally {
            try {
                runBlocking {
                    kits.forEach { database.kits().delete(it) }
                    if (cleanupName != null) {
                        database.kits().observeAll().first().firstOrNull { it.name == cleanupName }
                            ?.let { database.kits().delete(it) }
                    }
                }
            } finally {
                database.close()
            }
        }
    }

    private fun string(id: Int) = context.getString(id)
}
