package com.purecomic.core.network.di

import com.purecomic.core.domain.network.DomainHttpClient
import com.purecomic.core.network.cf.CfChallengeInterceptor
import com.purecomic.core.network.client.CfUserAgentAlignInterceptor
import com.purecomic.core.network.client.OkHttpDomainHttpClient
import com.purecomic.core.network.client.PerHostRateLimitInterceptor
import com.purecomic.core.network.coil.CoilImageLoaderFactory
import com.purecomic.core.network.cookie.FileCookiePersistenceStorage
import com.purecomic.core.network.cookie.PersistentCookieJar
import com.purecomic.core.network.cookie.WebViewCookieBridge
import com.purecomic.core.network.dns.CustomDns
import com.purecomic.core.network.dns.DohResolver
import com.purecomic.core.network.webdav.WebDavClient
import okhttp3.OkHttpClient
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import java.io.File
import java.util.concurrent.TimeUnit

val networkModule = module {
    single { DohResolver() }
    single { CustomDns(dohResolver = get()) }

    single {
        PersistentCookieJar(
            storage = FileCookiePersistenceStorage(
                File(androidContext().filesDir, "cookies/purecomic_cookies.json"),
            ),
        )
    }

    single { WebViewCookieBridge(get()) }

    single { PerHostRateLimitInterceptor(maxConcurrentPerHost = 4) }

    single { CfUserAgentAlignInterceptor(get()) }

    single { CfChallengeInterceptor() }

    single {
        OkHttpClient.Builder()
            .dns(get<CustomDns>())
            .cookieJar(get<PersistentCookieJar>())
            .addInterceptor(get<PerHostRateLimitInterceptor>())
            .addInterceptor(get<CfUserAgentAlignInterceptor>())
            .addInterceptor(get<CfChallengeInterceptor>())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    single<DomainHttpClient> { OkHttpDomainHttpClient(get()) }

    single { CoilImageLoaderFactory.create(androidContext(), get()) }

    single { WebDavClient(get()) }
}
