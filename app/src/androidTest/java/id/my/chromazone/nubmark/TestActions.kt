package id.my.chromazone.nubmark

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performSemanticsAction

/**
 * Clicks a save button after typing. An opening keyboard still moves the form, so a tap at the
 * button's last known position can miss it.
 */
internal fun SemanticsNodeInteraction.performSave() {
    assertIsEnabled()
    performSemanticsAction(SemanticsActions.OnClick)
}
