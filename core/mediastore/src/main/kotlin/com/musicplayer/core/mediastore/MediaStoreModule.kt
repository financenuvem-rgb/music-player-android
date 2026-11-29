package com.musicplayer.core.mediastore

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class MediaStoreModule {
    @Binds abstract fun audioSource(impl: MediaStoreScanner): AudioSource
}
