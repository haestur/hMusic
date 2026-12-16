package com.haudio.feature.library.di

import com.haudio.core.source.api.LocalLibraryScanner
import com.haudio.feature.library.scanner.AndroidMediaSourceReader
import com.haudio.feature.library.scanner.IncrementalLibraryScanner
import com.haudio.feature.library.scanner.MediaSourceReader
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal abstract class LibraryModule {

    @Binds
    @Singleton
    abstract fun bindMediaSourceReader(impl: AndroidMediaSourceReader): MediaSourceReader

    @Binds
    @Singleton
    abstract fun bindLocalLibraryScanner(impl: IncrementalLibraryScanner): LocalLibraryScanner
}
