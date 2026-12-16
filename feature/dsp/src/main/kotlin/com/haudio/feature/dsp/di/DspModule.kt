package com.haudio.feature.dsp.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.haudio.core.source.api.DspPreferencesRepository
import com.haudio.feature.dsp.data.DataStoreDspPreferencesRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
public annotation class DspIoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
public annotation class DspDataStore

@Module
@InstallIn(SingletonComponent::class)
internal abstract class DspBindingsModule {

    @Binds
    @Singleton
    abstract fun bindDspPreferencesRepository(
        impl: DataStoreDspPreferencesRepository,
    ): DspPreferencesRepository
}

@Module
@InstallIn(SingletonComponent::class)
internal object DspDataStoreModule {

    @Provides
    @DspIoDispatcher
    fun provideDspIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    @DspDataStore
    fun provideDspPreferencesDataStore(
        @ApplicationContext context: Context,
        @DspIoDispatcher ioDispatcher: CoroutineDispatcher,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(SupervisorJob() + ioDispatcher),
        produceFile = { context.preferencesDataStoreFile("haudio_dsp_preferences") },
    )
}
