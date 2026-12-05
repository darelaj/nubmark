package id.my.chromazone.nubmark

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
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
        compose.onNodeWithText("Backlog Zaku").assertIsDisplayed()
        compose.onNodeWithText("Finished Zaku").assertIsDisplayed()
        compose.onNodeWithText("Wishlist Zaku").assertDoesNotExist()

        val search = compose.onNodeWithContentDescription(string(R.string.search_collection))
        search.performTextReplacement("backlog")
        compose.onNodeWithText("Backlog Zaku").assertIsDisplayed()
        compose.onNodeWithText("Finished Zaku").assertDoesNotExist()

        compose.onNode(hasText(string(R.string.status_completed)) and hasClickAction()).performClick()
        compose.onNodeWithText(string(R.string.kit_list_no_results)).assertIsDisplayed()
        compose.onNodeWithText(string(R.string.kit_list_clear)).performClick()
        compose.onNodeWithText("Backlog Zaku").assertIsDisplayed()
        compose.onNodeWithText("Finished Zaku").assertIsDisplayed()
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
}
