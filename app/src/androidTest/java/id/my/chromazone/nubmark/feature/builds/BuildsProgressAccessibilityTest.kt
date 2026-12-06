package id.my.chromazone.nubmark.feature.builds

import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import id.my.chromazone.nubmark.core.ui.localizedPercent
import id.my.chromazone.nubmark.domain.model.ActiveBuild
import id.my.chromazone.nubmark.domain.model.BuildProgress
import id.my.chromazone.nubmark.domain.model.Kit
import id.my.chromazone.nubmark.domain.model.KitGrade
import id.my.chromazone.nubmark.domain.model.KitStatus
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import java.util.UUID
import org.junit.Rule
import org.junit.Test

class BuildsProgressAccessibilityTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun exposesTheProgressRangeWithoutRepeatingTheDecorativePercentageText() {
        val progress = BuildProgress(done = 1, applicable = 4)
        lateinit var visiblePercentage: String
        val kit = Kit(
            UUID(0, 1), "Fixture build", KitGrade.HG, status = KitStatus.BUILDING,
            createdAt = 0, updatedAt = 0,
        )
        compose.setContent {
            visiblePercentage = progress.localizedPercent()
            NubmarkTheme {
                BuildsScreen(BuildsState.Ready(listOf(ActiveBuild(kit, progress))), {}, {}, {})
            }
        }

        compose.onNode(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0.25f, 0f..1f),
            ),
            useUnmergedTree = true,
        ).assertExists()
        compose.runOnIdle { check(visiblePercentage.isNotBlank()) }
        compose.onNodeWithText(visiblePercentage).assertDoesNotExist()
    }
}
