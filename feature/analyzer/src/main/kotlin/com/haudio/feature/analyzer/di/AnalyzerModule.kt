package com.haudio.feature.analyzer.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
public annotation class AnalyzerIoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
public annotation class AnalyzerDefaultDispatcher

@Module
@InstallIn(SingletonComponent::class)
internal object AnalyzerDispatchersModule {

    @Provides
    @AnalyzerIoDispatcher
    fun provideAnalyzerIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @AnalyzerDefaultDispatcher
    fun provideAnalyzerDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default
}
