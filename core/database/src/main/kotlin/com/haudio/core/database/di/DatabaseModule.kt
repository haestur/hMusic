package com.haudio.core.database.di

import android.content.Context
import androidx.room.Room
import com.haudio.core.database.HAudioDatabase
import com.haudio.core.database.dao.FolderDao
import com.haudio.core.database.dao.NetworkSourceDao
import com.haudio.core.database.dao.PlaylistDao
import com.haudio.core.database.dao.RadioStationDao
import com.haudio.core.database.dao.TrackDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
public object DatabaseModule {

    @Provides
    @Singleton
    public fun provideDatabase(
        @ApplicationContext context: Context,
    ): HAudioDatabase = Room.databaseBuilder(
        context = context,
        klass = HAudioDatabase::class.java,
        name = "haudio.db",
    ).fallbackToDestructiveMigration().build()

    @Provides
    public fun provideTrackDao(database: HAudioDatabase): TrackDao = database.trackDao()

    @Provides
    public fun providePlaylistDao(database: HAudioDatabase): PlaylistDao = database.playlistDao()

    @Provides
    public fun provideFolderDao(database: HAudioDatabase): FolderDao = database.folderDao()

    @Provides
    public fun provideNetworkSourceDao(database: HAudioDatabase): NetworkSourceDao =
        database.networkSourceDao()

    @Provides
    public fun provideRadioStationDao(database: HAudioDatabase): RadioStationDao =
        database.radioStationDao()
}
