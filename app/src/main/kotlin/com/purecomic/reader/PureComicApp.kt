package com.purecomic.reader

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.purecomic.core.data.di.dataModule
import com.purecomic.core.network.di.networkModule
import com.purecomic.feature.reader.di.readerModule
import com.purecomic.reader.data.SourceRuntimeManager
import com.purecomic.reader.di.appModule
import com.purecomic.reader.diagnostics.LocalCrashLogger
import com.purecomic.reader.security.AppLockManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class PureComicApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        LocalCrashLogger.install(this)
        startKoin {
            androidContext(this@PureComicApp)
            modules(
                networkModule,
                dataModule,
                readerModule,
                appModule,
            )
        }
        SingletonImageLoader.setSafe { get<ImageLoader>() }
        ProcessLifecycleOwner.get().lifecycle.addObserver(get<AppLockManager>())
        appScope.launch {
            get<SourceRuntimeManager>().syncFromDatabase()
        }
    }
}
