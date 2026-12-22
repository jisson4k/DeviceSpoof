package com.devicespoof.module

import android.app.Application
import android.util.Log
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

/**
 * 模块 App 进程入口：连接 LSPosed 框架服务（libxposed service），
 * 用于把配置写入框架的远程偏好，供目标应用进程读取。
 */
class App : Application() {

    override fun onCreate() {
        super.onCreate()
        L10n.init(this)
        RemotePrefs.locksJson = Locks.json(this)
        try {
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(service: XposedService) {
                    RemotePrefs.service = service
                    RemotePrefs.connected.value = true
                    val ok = RemotePrefs.publishFromLocal(this@App)
                    Log.i("DeviceSpoof", "XposedService bound, publish cached config=$ok")
                }

                override fun onServiceDied(service: XposedService) {
                    if (RemotePrefs.service === service) {
                        RemotePrefs.service = null
                        RemotePrefs.connected.value = false
                    }
                    Log.i("DeviceSpoof", "XposedService died")
                }
            })
        } catch (t: Throwable) {
            Log.w("DeviceSpoof", "register XposedService listener failed", t)
        }
    }
}