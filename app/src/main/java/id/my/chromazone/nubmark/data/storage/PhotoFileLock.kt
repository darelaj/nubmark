package id.my.chromazone.nubmark.data.storage

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex

@Singleton
internal class PhotoFileLock @Inject constructor() {
    val mutex = Mutex()
}
