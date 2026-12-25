package com.andytransport.tuxing

import android.app.Application

/// 应用入口：只做最少的事——安装崩溃捕获并在启动前收集上次崩溃日志。
class TuxingApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
        CrashGuard.collectAtStartup(this)
    }
}
