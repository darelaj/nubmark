package id.my.chromazone.nubmark

import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.KitEntity
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.repository.RoomBuildRepository
import id.my.chromazone.nubmark.data.repository.RoomCollectionRepository
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.usecase.BuildUseCases
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.KitInput
import id.my.chromazone.nubmark.feature.collection.KitListRoute
import id.my.chromazone.nubmark.feature.collection.KitListViewModel
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KitListTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun ownedKitsAppearFromRoomAndSearchCombinesWithStatus() = withDatabase { database, collection ->
        runBlocking {
            collection.createKit(KitInput("Backlog Zaku", KitGrade.HG, KitStatus.BACKLOG, scale = "1/144"))
            collection.createKit(KitInput("Wishlist Zaku", KitGrade.RG, KitStatus.WISHLIST))
            database.kits().insert(
                KitEntity(
                    id = UUID.randomUUID(),
                    name = "Finished Zaku",
                    grade = KitGrade.MG,
                    status = KitStatus.COMPLETED,
                    completedAt = 100L,
                    createdAt = 100L,
                    updatedAt = 100L,
                ),
            )
        }
        openList(database, collection, wishlist = false)
        waitForText(collectionCount(2))
        compose.onNodeWithText("Backlog Zaku").assertIsDisplayed()
        compose.onNodeWithText("Finished Zaku").assertIsDisplayed()
        compose.onNodeWithText("Wishlist Zaku").assertDoesNotExist()

        val search = compose.onNodeWithContentDescription(string(R.string.search_collection))
        search.performClick().performTextReplacement("backlog")
        waitForText(collectionCount(1))
        compose.onNodeWithText("Backlog Zaku").assertExists()
        compose.onNodeWithText("Finished Zaku").assertDoesNotExist()

        compose.onNode(hasText(string(R.string.status_completed)) and hasClickAction()).performClick()
        waitForText(string(R.string.kit_list_no_results))
        compose.onNodeWithText(string(R.string.kit_list_clear)).performScrollTo().performClick()
        waitForText(collectionCount(2))
        compose.onNodeWithText("Backlog Zaku").assertExists()
        compose.onNodeWithText("Finished Zaku").assertExists()
    }

    @Test
    fun searchGradeAndStatusCombineInALargeCollection() = withDatabase { database, collection ->
        runBlocking {
            database.withTransaction {
                repeat(520) { index ->
                    database.kits().insert(
                        KitEntity(
                            id = UUID.randomUUID(),
                            name = "Sample kit $index",
                            grade = KitGrade.HG,
                            status = KitStatus.BACKLOG,
                            createdAt = index.toLong(),
                            updatedAt = index.toLong(),
                        ),
                    )
                }
                database.kits().insert(
                    KitEntity(
                        id = UUID.randomUUID(),
                        name = "Sample finished model",
                        grade = KitGrade.MG,
                        status = KitStatus.COMPLETED,
                        completedAt = 1,
                        createdAt = 1,
                        updatedAt = 1,
                    ),
                )
            }
            collection.createKit(KitInput("Sample backlog model", KitGrade.MG, KitStatus.BACKLOG))
            collection.createKit(KitInput("Sample wanted model", KitGrade.MG, KitStatus.WISHLIST))
        }

        val started = SystemClock.elapsedRealtime()
        openList(database, collection, wishlist = false)
        waitForText(collectionCount(522))
        waitForText("Sample kit 519")
        val loaded = SystemClock.elapsedRealtime()
        compose.onNodeWithContentDescription(string(R.string.search_collection)).performTextReplacement("Sample")
        compose.onNodeWithText(string(R.string.kit_list_all_grades)).performClick()
        val filterOption = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
        compose.onNode(hasText(KitGrade.MG.name) and filterOption).performClick()
        waitForText(collectionCount(2))
        waitForText("Sample backlog model")
        compose.onNodeWithText("Sample kit 519").assertDoesNotExist()
        compose.onNode(hasText(string(R.string.status_completed)) and filterOption).performClick()
        waitForText(collectionCount(1))
        waitForText("Sample finished model")
        compose.onNodeWithText("Sample backlog model").assertDoesNotExist()
        compose.onNodeWithText("Sample wanted model").assertDoesNotExist()
        Log.i("NubmarkCollectionTest", "522 owned kits loaded in ${loaded - started} ms. " +
            "Search and filter UI checks took ${SystemClock.elapsedRealtime() - loaded} ms.")

        compose.onNodeWithContentDescription(string(R.string.search_collection))
            .performClick().performTextReplacement("missing")
        waitForText(string(R.string.kit_list_no_results))
        compose.onNodeWithText(string(R.string.kit_list_clear)).performScrollTo().performClick()
        waitForText(collectionCount(522))
        compose.onNodeWithText(string(R.string.kit_list_all_grades)).assertIsDisplayed()
        compose.onNodeWithText("Sample kit 519").assertExists()
    }

    @Test
    fun wishlistShowsItsOwnKitsAndSortsByTargetPrice() = withDatabase { database, collection ->
        val lowerId = runBlocking {
            collection.createKit(KitInput("Owned Test Kit", KitGrade.HG, KitStatus.BACKLOG))
            collection.createKit(KitInput("Higher Target", KitGrade.MG, KitStatus.WISHLIST, targetPrice = 600_000L))
            collection.createKit(KitInput("Lower Target", KitGrade.HG, KitStatus.WISHLIST, targetPrice = 200_000L))
        }
        var selectedId: UUID? = null
        openList(database, collection, wishlist = true, onMove = { selectedId = it.id })
        waitForText("Lower Target")
        compose.onNodeWithText("Owned Test Kit").assertDoesNotExist()
        compose.onNodeWithText(string(R.string.sort_target_price)).performClick()
        val lower = compose.onNodeWithText("Lower Target").fetchSemanticsNode().boundsInRoot.top
        val higher = compose.onNodeWithText("Higher Target").fetchSemanticsNode().boundsInRoot.top
        assertTrue(lower < higher)
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.wishlist_move_named, "Lower Target"))
            .performClick()
        compose.runOnIdle { assertEquals(lowerId, selectedId) }
    }

    private fun openList(
        database: NubmarkDatabase,
        collection: CollectionUseCases,
        wishlist: Boolean,
        onMove: (Kit) -> Unit = {},
    ) {
        val builds = BuildUseCases(RoomBuildRepository(database), Clock.systemUTC())
        val viewModel = KitListViewModel(collection, builds, SavedStateHandle())
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            compose.activity.setContent {
                NubmarkTheme {
                    KitListRoute(wishlist, onAdd = {}, onKitClick = {}, onMove = onMove, viewModel = viewModel)
                }
            }
        }
    }

    private fun withDatabase(action: (NubmarkDatabase, CollectionUseCases) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java).build()
        try {
            action(database, CollectionUseCases(RoomCollectionRepository(database), Clock.systemUTC()))
        } finally {
            database.close()
        }
    }

    private fun string(id: Int) = compose.activity.getString(id)

    private fun collectionCount(count: Int): String =
        compose.activity.resources.getQuantityString(R.plurals.collection_kit_count, count, count)

    private fun waitForText(text: String) {
        compose.waitUntil(30_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text).assertIsDisplayed()
    }
}
