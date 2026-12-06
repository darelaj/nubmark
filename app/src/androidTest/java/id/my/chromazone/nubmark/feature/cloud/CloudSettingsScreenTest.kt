package id.my.chromazone.nubmark.feature.cloud

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.data.sync.CloudConflict
import id.my.chromazone.nubmark.data.sync.CloudConflictChoice
import id.my.chromazone.nubmark.domain.cloud.CloudAccountState
import id.my.chromazone.nubmark.domain.cloud.CloudPhotoQueue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CloudSettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun showsThePersistedPhotoQueueWhileCloudSyncIsEnabled() {
        compose.setContent {
            MaterialTheme {
                CloudSettingsScreen(
                    CloudSettingsState(
                        CloudAccountState.SignedIn("fixture@example.invalid", true),
                        photoQueue = CloudPhotoQueue(outgoing = 2, incoming = 1),
                    ),
                    onBack = {},
                    onEvent = {},
                )
            }
        }
        val resources = context.resources
        compose.onNodeWithText(resources.getQuantityString(R.plurals.cloud_photo_queue_outgoing, 2, 2))
            .performScrollTo().assertExists()
        compose.onNodeWithText(resources.getQuantityString(R.plurals.cloud_photo_queue_incoming, 1, 1))
            .performScrollTo().assertExists()
        compose.onNodeWithText(context.getString(R.string.cloud_photo_queue_empty)).assertDoesNotExist()
    }

    @Test
    fun reviewExplainsCloudDeletionBeforeDispatchingKeepOnDevice() {
        val conflict = CloudConflict("fixture-owner", "kit", "fixture-record", 2, 1, true, "Fixture kit")
        val events = mutableListOf<CloudSettingsEvent>()
        compose.setContent {
            MaterialTheme {
                CloudSettingsScreen(
                    CloudSettingsState(
                        CloudAccountState.SignedIn("fixture@example.invalid", true),
                        conflicts = listOf(conflict),
                    ),
                    onBack = {},
                    onEvent = { events.add(it) },
                )
            }
        }
        compose.onNodeWithText("Fixture kit").performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.cloud_conflict_review_deleted)).assertExists()
        compose.runOnIdle { assertEquals(emptyList<CloudSettingsEvent>(), events) }
        compose.onNodeWithText(context.getString(R.string.cloud_conflict_keep_device)).performClick()
        compose.runOnIdle {
            assertEquals(listOf(CloudSettingsEvent.Resolve(conflict, CloudConflictChoice.KEEP_DEVICE)), events)
        }
    }

    @Test
    fun uploadsRequireAnExplicitConfirmation() {
        val events = mutableListOf<CloudSettingsEvent>()
        compose.setContent {
            MaterialTheme {
                CloudSettingsScreen(
                    CloudSettingsState(CloudAccountState.SignedIn("fixture@example.invalid", false)),
                    onBack = {},
                    onEvent = { events.add(it) },
                )
            }
        }
        val review = context.getString(R.string.cloud_review_upload)
        compose.onNodeWithText(review).performScrollTo().performClick()
        compose.onNodeWithText(context.getString(R.string.cloud_cancel)).performClick()
        compose.runOnIdle { assertEquals(emptyList<CloudSettingsEvent>(), events) }
        compose.onNodeWithText(review).performClick()
        compose.onNodeWithText(context.getString(R.string.cloud_confirm_upload)).performClick()
        compose.runOnIdle { assertEquals(listOf(CloudSettingsEvent.SetConsent(true)), events) }
    }

    @Test
    fun guestCanReturnWithoutSubmittingCredentials() {
        var backPresses = 0
        val events = mutableListOf<CloudSettingsEvent>()
        compose.setContent {
            MaterialTheme {
                CloudSettingsScreen(
                    CloudSettingsState(CloudAccountState.Guest),
                    onBack = { backPresses++ },
                    onEvent = { events.add(it) },
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.cloud_continue_offline))
            .performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, backPresses)
            assertEquals(emptyList<CloudSettingsEvent>(), events)
        }
    }
}
