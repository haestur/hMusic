package com.haudio.core.network

import javax.inject.Inject
import javax.inject.Singleton

public enum class NetworkSourceType {
    SMB,
    WEBDAV,
    INTERNET_RADIO,
}

@Singleton
public class NetworkSourceRegistry @Inject constructor() {
    public fun supportedTypes(): List<NetworkSourceType> = NetworkSourceType.entries
}
