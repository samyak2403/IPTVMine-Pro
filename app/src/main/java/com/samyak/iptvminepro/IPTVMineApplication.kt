package com.samyak.iptvminepro

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.samyak.iptvminepro.network.DnsPreferenceManager
import com.samyak.player.net.SharedPlayerHttpClient

class IPTVMineApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        DnsPreferenceManager.init(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient {
                SharedPlayerHttpClient.newImageClient(DnsPreferenceManager.appDns)
            }
            .crossfade(true)
            .build()
    }
}
