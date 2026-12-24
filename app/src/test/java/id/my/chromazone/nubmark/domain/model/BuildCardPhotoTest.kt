package id.my.chromazone.nubmark.domain.model

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BuildCardPhotoTest {
    private val box = photo(1, KitPhotoType.BOX)
    private val newFinal = photo(2, KitPhotoType.FINAL)
    private val oldFinal = photo(3, KitPhotoType.FINAL)
    private val wip = photo(4, KitPhotoType.WIP)

    @Test
    fun prefersTheNewestFinalPhotoOverAnotherKindOfCover() {
        assertEquals(newFinal, listOf(box, newFinal, oldFinal).buildCardPhoto(box.id))
    }

    @Test
    fun keepsTheChosenCoverWhenItIsAFinalPhoto() {
        assertEquals(oldFinal, listOf(box, newFinal, oldFinal).buildCardPhoto(oldFinal.id))
    }

    @Test
    fun fallsBackToTheCoverAndThenTheNewestPhoto() {
        assertEquals(wip, listOf(box, wip).buildCardPhoto(wip.id))
        assertEquals(box, listOf(box, wip).buildCardPhoto(null))
        assertNull(emptyList<KitPhoto>().buildCardPhoto(null))
    }

    private fun photo(id: Long, type: KitPhotoType) = KitPhoto(UUID(0, id), type, null, "image", "thumbnail")
}
