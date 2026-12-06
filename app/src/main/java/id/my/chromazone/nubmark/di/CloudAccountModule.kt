package id.my.chromazone.nubmark.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import id.my.chromazone.nubmark.BuildConfig
import id.my.chromazone.nubmark.data.remote.CloudAccounts
import id.my.chromazone.nubmark.data.remote.KeystoreCloudSessionVault
import id.my.chromazone.nubmark.data.remote.createCloudApi
import java.time.Clock
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

@Module
@InstallIn(SingletonComponent::class)
internal object CloudAccountModule {
    @Provides
    @Singleton
    fun cloudAccounts(@ApplicationContext context: Context, clock: Clock): CloudAccounts {
        val url = BuildConfig.CLOUD_URL.toHttpUrlOrNull()
        return CloudAccounts(
            BuildConfig.CLOUD_URL,
            url?.let(::createCloudApi),
            KeystoreCloudSessionVault(context),
            clock,
            Dispatchers.IO,
        )
    }
}
