package com.example

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class VortexApplication : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader {
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTvDevice = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

        val dispatcher = Dispatcher().apply {
            // Limit concurrent image decodes on Android TV so slow CPUs stay responsive for navigation
            maxRequests = if (isTvDevice) 16 else 40
            maxRequestsPerHost = if (isTvDevice) 6 else 10
        }
        return ImageLoader.Builder(this)
            .allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            .allowRgb565(true)
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(if (isTvDevice) 0.18 else 0.28)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(if (isTvDevice) 96L * 1024L * 1024L else 160L * 1024L * 1024L)
                    .build()
            }
            .okHttpClient {
                OkHttpClient.Builder()
                    .dispatcher(dispatcher)
                    .connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(10, TimeUnit.SECONDS)
                    .retryOnConnectionFailure(true)
                    .build()
            }
            .respectCacheHeaders(false)
            .build()
    }
}
