package id.my.chromazone.nubmark.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildProgressAllDoneTest {
    @Test
    fun allDoneNeedsAtLeastOneApplicableStage() {
        assertFalse(BuildProgress(0, 0).allDone)
        assertFalse(BuildProgress(6, 7).allDone)
        assertTrue(BuildProgress(7, 7).allDone)
    }
}
