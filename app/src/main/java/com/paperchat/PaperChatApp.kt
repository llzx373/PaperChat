package com.paperchat

import android.app.Application
import com.amap.api.maps.MapsInitializer

class PaperChatApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        // 3dmap 要求在任何 MapView 创建前完成隐私合规初始化。
        MapsInitializer.updatePrivacyShow(this, true, true)
        MapsInitializer.updatePrivacyAgree(this, true)
    }
}
