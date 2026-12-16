package com.haudio.feature.tageditor.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
public annotation class TagEditorIoDispatcher

@Module
@InstallIn(SingletonComponent::class)
internal object TagEditorDispatchersModule {

    @Provides
    @TagEditorIoDispatcher
    fun provideTagEditorIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}
