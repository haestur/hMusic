package com.haudio.core.tags

import com.haudio.core.model.AudioTrack
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class TagRepository @Inject constructor(
    private val nativeTagBridge: NativeTagBridge,
) {
    public fun backendInfo(): String = nativeTagBridge.nativeGetBackendInfo()

    public fun canEditTrack(track: AudioTrack): Boolean =
        nativeTagBridge.nativeHasTagSupport(track.filePath.ifBlank { track.uri })
}
