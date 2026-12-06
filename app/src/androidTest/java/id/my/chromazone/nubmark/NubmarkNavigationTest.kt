package id.my.chromazone.nubmark

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NubmarkNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun everyTabOpensItsDestinationAndShowsItsSelection() {
        val destinations = listOf(
            R.string.tab_home to R.string.app_name,
            R.string.tab_collection to R.string.title_collection,
            R.string.tab_wishlist to R.string.title_wishlist,
            R.string.tab_builds to R.string.title_builds,
            R.string.tab_profile to R.string.title_profile,
        )

        for ((tab, title) in destinations + destinations.first()) {
            val item = compose.onNodeWithText(compose.activity.getString(tab))
            item.performClick().assertIsSelected()
            compose.onNodeWithText(compose.activity.getString(title)).assertIsDisplayed()
        }
    }

    @Test
    fun buildsWrenchTabSelectsBuildsAndThenReturnsToItsUnselectedState() {
        val builds = compose.onNodeWithText(compose.activity.getString(R.string.tab_builds))
        builds.assertIsDisplayed().assertIsNotSelected()
        builds.performClick().assertIsSelected()
        compose.onNodeWithText(compose.activity.getString(R.string.title_builds)).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.tab_home)).performClick()
        builds.assertIsDisplayed().assertIsNotSelected()
    }

    @Test
    fun profileShowsLocalPrivacyInformationAndReturnsToProfile() {
        compose.onNodeWithText(compose.activity.getString(R.string.tab_profile)).performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.about_title)).performScrollTo().performClick()
        val expectedVersion = compose.activity.getString(R.string.about_version, BuildConfig.VERSION_NAME)
        compose.onNodeWithText(expectedVersion).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.about_backups)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.form_back)).performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.title_profile)).assertIsDisplayed()
    }
}
