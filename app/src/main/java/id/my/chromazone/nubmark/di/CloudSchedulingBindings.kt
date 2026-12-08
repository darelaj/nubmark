package id.my.chromazone.nubmark.di

import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import id.my.chromazone.nubmark.data.sync.CloudWorkScheduler

@Module
@InstallIn(SingletonComponent::class)
internal abstract class CloudSchedulingBindings {
    @BindsOptionalOf
    abstract fun cloudScheduler(): CloudWorkScheduler
}
