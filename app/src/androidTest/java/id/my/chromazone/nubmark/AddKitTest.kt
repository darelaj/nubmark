package id.my.chromazone.nubmark

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.repository.RoomCollectionRepository
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.domain.usecase.KitInput
import id.my.chromazone.nubmark.domain.usecase.PurchaseDetails
import id.my.chromazone.nubmark.feature.kitform.AddKitEffect
import id.my.chromazone.nubmark.feature.kitform.AddKitRoute
import id.my.chromazone.nubmark.feature.kitform.AddKitViewModel
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.time.Clock
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddKitTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun collectionOpensFormThroughHiltAndShowsRequiredFieldErrors() {
        compose.onNodeWithText(string(R.string.tab_collection)).performClick()
        val add = hasContentDescription(string(R.string.form_title_collection)) or
            hasText(string(R.string.collection_first_kit))
        compose.waitUntil(timeoutMillis = 10_000) { compose.onAllNodes(add).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(add).performClick()
        compose.onNodeWithText(string(R.string.form_save_collection)).performScrollTo().performClick()
        compose.onNodeWithText(string(R.string.form_name_error)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(string(R.string.form_back)).performClick()
        compose.onNodeWithText(string(R.string.title_collection)).assertIsDisplayed()
    }

    @Test
    fun completedFormWritesOwnedKitAndPurchaseToRoom() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java).build()
        try {
            val useCases = CollectionUseCases(RoomCollectionRepository(database), Clock.systemUTC())
            val viewModel = AddKitViewModel(SavedStateHandle(mapOf("wishlist" to false)), useCases)
            val saved = AtomicBoolean(false)
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                compose.activity.setContent {
                    NubmarkTheme { AddKitRoute(onBack = {}, onSaved = { saved.set(true) }, viewModel = viewModel) }
                }
            }

            fill(R.string.form_name, "  Test Zaku  ")
            compose.onNodeWithContentDescription(string(R.string.form_grade)).performScrollTo().performClick()
            compose.onNodeWithText("HG").performClick()
            fill(R.string.form_scale, "1/144")
            fill(R.string.form_series, "Universal Century")
            fill(R.string.form_paid_price, "185000")
            compose.onNodeWithText(string(R.string.form_save_collection)).performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000) { saved.get() }

            runBlocking {
                val kit = useCases.observeCollection().first().owned.single()
                assertEquals("Test Zaku", kit.name)
                assertEquals(KitStatus.BACKLOG, kit.status)
                assertEquals("1/144", kit.scale)
                assertEquals("Universal Century", kit.series)
                assertEquals(185_000L, useCases.observeKitSpend(kit.id).first())
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun editFormLoadsExistingPriceAndRequiresConfirmationToDelete() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java).build()
        try {
            val collection = CollectionUseCases(RoomCollectionRepository(database), Clock.systemUTC())
            val id = runBlocking {
                collection.createKit(
                    KitInput("Owned Zaku", KitGrade.HG, KitStatus.BACKLOG, purchase = PurchaseDetails(185_000L)),
                )
            }
            val effect = AtomicReference<AddKitEffect>()

            fun openEditor() {
                val viewModel = AddKitViewModel(SavedStateHandle(mapOf("wishlist" to false, "kitId" to id.toString())), collection)
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    compose.activity.setContent {
                        NubmarkTheme { AddKitRoute(onBack = {}, onSaved = effect::set, viewModel = viewModel) }
                    }
                }
            }

            openEditor()
            compose.waitUntil(timeoutMillis = 5_000) {
                compose.onAllNodesWithText("185000").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription(string(R.string.form_paid_price))
                .performScrollTo().performTextReplacement("200000")
            compose.onNodeWithText(string(R.string.form_save_edit)).performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000) { effect.get() == AddKitEffect.SAVED }
            assertEquals(200_000L, runBlocking { collection.observeKitSpend(id).first() })

            openEditor()
            compose.waitUntil(timeoutMillis = 5_000) {
                compose.onAllNodesWithText(string(R.string.form_delete_kit)).fetchSemanticsNodes().isNotEmpty()
            }
            val delete = compose.onNodeWithText(string(R.string.form_delete_kit))
            delete.performScrollTo().performClick()
            compose.onNodeWithText(string(R.string.form_cancel)).performClick()
            assertEquals("Owned Zaku", runBlocking { collection.findKit(id)?.name })
            delete.performClick()
            compose.onNodeWithText(string(R.string.form_confirm_delete)).performClick()
            compose.waitUntil(timeoutMillis = 5_000) { effect.get() == AddKitEffect.DELETED }
            assertNull(runBlocking { collection.findKit(id) })
            assertEquals(200_000L, runBlocking { collection.observeTotalSpend().first() })
        } finally {
            database.close()
        }
    }

    @Test
    fun moveFormRecordsTheActualPriceAndStoreOnTheSameKit() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, NubmarkDatabase::class.java).build()
        try {
            val collection = CollectionUseCases(RoomCollectionRepository(database), Clock.systemUTC())
            val id = runBlocking {
                collection.createKit(KitInput("Wanted Zaku", KitGrade.HG, KitStatus.WISHLIST, targetPrice = 185_000L))
            }
            val route = SavedStateHandle(mapOf("wishlist" to true, "kitId" to id.toString(), "moveToCollection" to true))
            val viewModel = AddKitViewModel(route, collection)
            val effect = AtomicReference<AddKitEffect>()
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                compose.activity.setContent {
                    NubmarkTheme { AddKitRoute(onBack = {}, onSaved = effect::set, viewModel = viewModel) }
                }
            }

            compose.waitUntil(timeoutMillis = 5_000) {
                compose.onAllNodesWithText("Wanted Zaku").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("185000").assertDoesNotExist()
            fill(R.string.form_paid_price, "210000")
            fill(R.string.form_shop, "Kit shop")
            compose.onNodeWithText(string(R.string.wishlist_confirm_move)).performScrollTo().performClick()
            compose.waitUntil(timeoutMillis = 5_000) { effect.get() == AddKitEffect.MOVED }

            runBlocking {
                val snapshot = collection.observeCollection().first()
                val kit = snapshot.owned.single()
                assertEquals(0, snapshot.wishlist.size)
                assertEquals(id, kit.id)
                assertEquals(KitStatus.BACKLOG, kit.status)
                assertNull(kit.targetPrice)
                assertEquals("Kit shop", collection.findKitForEdit(id)?.purchase?.shop)
                assertEquals(210_000L, collection.observeTotalSpend().first())
            }
        } finally {
            database.close()
        }
    }

    private fun fill(label: Int, text: String) {
        compose.onNodeWithContentDescription(string(label)).performScrollTo().performTextInput(text)
    }

    private fun string(id: Int) = compose.activity.getString(id)
}
