package com.haudio.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

    private val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE tracks ADD COLUMN cover_version INTEGER NOT NULL DEFAULT 0")
        }
    }

    @Provides
    @Singleton
    public fun provideDatabase(
        @ApplicationContext context: Context,
    ): HAudioDatabase = Room.databaseBuilder(
        context = context,
        klass = HAudioDatabase::class.java,
        name = "haudio.db",
    )
        .addMigrations(MIGRATION_3_4)
        .fallbackToDestructiveMigration()
        .build()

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
