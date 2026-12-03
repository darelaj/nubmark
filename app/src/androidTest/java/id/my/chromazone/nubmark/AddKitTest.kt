package id.my.chromazone.nubmark

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.data.local.NubmarkDatabase
import id.my.chromazone.nubmark.data.repository.RoomCollectionRepository
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.domain.usecase.CollectionUseCases
import id.my.chromazone.nubmark.feature.kitform.AddKitRoute
import id.my.chromazone.nubmark.feature.kitform.AddKitViewModel
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.time.Clock
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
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
        compose.onNodeWithContentDescription(string(R.string.form_title_collection)).performClick()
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

    private fun fill(label: Int, text: String) {
        compose.onNodeWithContentDescription(string(label)).performScrollTo().performTextInput(text)
    }

    private fun string(id: Int) = compose.activity.getString(id)
}
