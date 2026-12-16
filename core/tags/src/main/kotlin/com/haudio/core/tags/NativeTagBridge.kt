package com.haudio.core.tags

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
public class NativeTagBridge @Inject constructor() {

    public external fun nativeGetBackendInfo(): String

    public external fun nativeHasTagSupport(filePath: String): Boolean

    public companion object {
        init {
            System.loadLibrary("haudio_tags")
        }
    }
}
