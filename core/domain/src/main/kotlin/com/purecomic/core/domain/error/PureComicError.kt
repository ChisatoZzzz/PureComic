package com.purecomic.core.domain.error

sealed class PureComicException(
    override val message: String,
    override val cause: Throwable? = null,
) : Exception(message, cause)

class CloudflareChallengeException(
    val url: String,
    val statusCode: Int,
    val userAgent: String? = null,
    val host: String = "",
    val sourceId: String? = null,
    message: String = "Cloudflare challenge encountered (HTTP $statusCode) for $url",
) : PureComicException(message)

class ScriptTimeoutException(
    val timeoutMs: Long,
    message: String = "Script execution timed out after ${timeoutMs}ms",
) : PureComicException(message)

class ScriptSecurityException(
    val blockedClass: String,
    message: String = "Access to class '$blockedClass' is blocked by sandbox policy",
) : PureComicException(message)

class RuleParseException(
    val sourceId: String,
    val field: String,
    message: String,
    cause: Throwable? = null,
) : PureComicException(message, cause)

class NetworkException(
    val url: String,
    val statusCode: Int? = null,
    message: String,
    cause: Throwable? = null,
) : PureComicException(message, cause)

class SourceNotFoundException(
    val sourceId: String,
    message: String = "ComicSource not found: $sourceId",
) : PureComicException(message)
