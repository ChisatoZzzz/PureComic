package com.purecomic.core.domain.network

enum class HttpMethod {
    GET,
    POST,
    HEAD,
}

data class HttpRequest(
    val url: String,
    val method: HttpMethod = HttpMethod.GET,
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val contentType: String? = null,
    val sourceId: String? = null,
)

data class HttpResponse(
    val url: String,
    val statusCode: Int,
    val headers: Map<String, List<String>> = emptyMap(),
    val body: String = "",
) {
    val isSuccessful: Boolean get() = statusCode in 200..299

    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()
}

interface DomainHttpClient {
    suspend fun execute(request: HttpRequest): HttpResponse
}
