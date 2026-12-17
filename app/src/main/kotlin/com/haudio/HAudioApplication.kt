package com.haudio

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.haudio.artwork.AudioArtworkFetcher
import com.haudio.core.database.dao.TrackDao
import com.haudio.core.tags.TagRepository
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class HAudioApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var trackDao: TrackDao

    @Inject
    lateinit var tagRepository: TagRepository

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(
                    AudioArtworkFetcher.Factory(
                        context = applicationContext,
                        trackDao = trackDao,
                        tagRepository = tagRepository,
                    ),
                )
            }
            .crossfade(true)
            .build()
    }
}
