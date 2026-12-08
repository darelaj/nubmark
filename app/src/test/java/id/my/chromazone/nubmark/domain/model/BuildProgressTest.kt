package id.my.chromazone.nubmark.domain.model

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test

class BuildProgressTest {
    @Test
    fun skippingStagesChangesTheDenominatorAndRoundsThePercentage() {
        val stages = listOf(StageState.DONE, StageState.TODO, StageState.SKIPPED, StageState.DONE)
            .mapIndexed { index, state -> stage(index, state) }

        val progress = stages.buildProgress()
        assertEquals(2, progress.done)
        assertEquals(3, progress.applicable)
        assertEquals(67, progress.percent)
    }

    @Test
    fun emptyAndAllSkippedChecklistsHaveZeroPercentProgress() {
        assertEquals(0, emptyList<BuildStage>().buildProgress().percent)
        assertEquals(0, listOf(stage(0, StageState.SKIPPED)).buildProgress().percent)
    }

    @Test
    fun everyApplicableStageDoneYieldsOneHundredPercent() {
        assertEquals(100, listOf(stage(0, StageState.DONE), stage(1, StageState.SKIPPED)).buildProgress().percent)
    }

    private fun stage(index: Int, state: StageState) =
        BuildStage(UUID(0, index.toLong()), StageTemplate.entries[index], name = null, state = state)
}
