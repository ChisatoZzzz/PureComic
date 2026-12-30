package com.purecomic.core.network.client

/**
 * Attached to OkHttp requests via [okhttp3.Request.Builder.tag] so internal source identifiers
 * are available to interceptors without leaking custom HTTP headers to remote servers.
 */
data class RequestSourceTag(val sourceId: String)
