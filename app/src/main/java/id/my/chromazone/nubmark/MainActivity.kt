package id.my.chromazone.nubmark

import android.graphics.Color
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import id.my.chromazone.nubmark.core.navigation.NubmarkApp
import id.my.chromazone.nubmark.domain.usecase.KitPhotoUseCases
import id.my.chromazone.nubmark.domain.usecase.LocalBackupUseCases
import id.my.chromazone.nubmark.timer.BuildTimer
import id.my.chromazone.nubmark.ui.theme.NubmarkTheme
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject internal lateinit var photos: KitPhotoUseCases
    @Inject internal lateinit var timer: BuildTimer
    @Inject internal lateinit var backup: LocalBackupUseCases

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent {
            NubmarkTheme {
                NubmarkApp(onKitDeleted = {
                    cleanPhotoFiles()
                    lifecycleScope.launch {
                        try {
                            timer.recover()
                        } catch (exception: CancellationException) {
                            throw exception
                        } catch (exception: Exception) {
                            Log.w("NubmarkTimer", "Timer recovery can retry on the next launch.", exception)
                        }
                    }
                })
            }
        }
        cleanPhotoFiles()
    }

    private fun cleanPhotoFiles() {
        lifecycleScope.launch {
            try {
                backup.recover()
                photos.cleanOrphans()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w("NubmarkPhotos", "Photo cleanup can retry on the next launch.", exception)
            }
        }
    }
}
