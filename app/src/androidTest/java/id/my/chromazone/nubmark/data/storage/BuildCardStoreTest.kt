package id.my.chromazone.nubmark.data.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import id.my.chromazone.nubmark.domain.model.BuildCardContent
import id.my.chromazone.nubmark.domain.model.BuildCardFact
import java.io.File
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BuildCardStoreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = BuildCardStore(context, Clock.systemUTC(), Dispatchers.IO)
    private val photoName = "build-card-test-${UUID.randomUUID()}.jpg"
    private val files = mutableListOf(File(context.filesDir, photoName))
    private val content = BuildCardContent(
        name = "Fixture kit",
        details = "MG · 1/100",
        facts = listOf(BuildCardFact("Finished", "1 Dec 2026"), BuildCardFact("Build time", "07:45:00")),
        tagline = "Every build leaves a mark.",
        photoPath = null,
    )

    @After
    fun deleteFiles() {
        files.forEach(File::delete)
    }

    @Test
    fun drawsThePhotoAndLetsTheShareSheetReadTheCard() {
        savePhoto(width = 1200, height = 900)
        val file = render(content.copy(photoPath = photoName))
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
        val card = context.contentResolver.openInputStream(uri).use { checkNotNull(BitmapFactory.decodeStream(it)) }

        assertEquals("image/jpeg", context.contentResolver.getType(uri))
        assertEquals(1080, card.width)
        assertTrue("Photo color expected", Color.red(card.getPixel(540, 400)) > 200)
        assertTrue("Photo color expected", Color.blue(card.getPixel(540, 400)) < 60)
        assertEquals(Color.WHITE, card.getPixel(20, card.height - 20))
    }

    @Test
    fun givesAPortraitPhotoMoreHeight() {
        savePhoto(width = 900, height = 1200)
        val portrait = decode(render(content.copy(photoPath = photoName)))
        val withoutPhoto = decode(render(content))
        // 1350 pixels of photo against the 810 pixel placeholder.
        assertEquals(540, portrait.height - withoutPhoto.height)
    }

    @Test
    fun limitsLongTextAndAcceptsMissingFacts() {
        val card = decode(render(content.copy(name = "Very long kit name ".repeat(40), facts = emptyList())))
        assertEquals(1080, card.width)
        assertTrue("Unexpected height ${card.height}", card.height in 1000..1300)
    }

    @Test
    fun keepsRecentCardsAndDeletesOldOnes() {
        val recent = render(content)
        val old = render(content)
        assertTrue(old.setLastModified(System.currentTimeMillis() - 2 * 86_400_000L))
        render(content)
        assertTrue(recent.exists())
        assertFalse(old.exists())
    }

    @Test
    fun cannotShareOtherCachedFiles() {
        assertThrows(IllegalArgumentException::class.java) {
            FileProvider.getUriForFile(
                context, "${context.packageName}.share", File(context.cacheDir, "nubmark-export-test.zip"),
            )
        }
    }

    private fun render(card: BuildCardContent): File = runBlocking { store.render(card) }.also(files::add)

    private fun decode(file: File): Bitmap = checkNotNull(BitmapFactory.decodeFile(file.path))

    private fun savePhoto(width: Int, height: Int) {
        val photo = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        files.first().outputStream().use { check(photo.compress(Bitmap.CompressFormat.JPEG, 95, it)) }
    }
}
