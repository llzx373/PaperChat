package com.paperchat.network.map

import android.content.Context
import com.amap.api.maps.MapsInitializer

/**
 * 高德地图 SDK 的隐私合规初始化。
 *
 * 必须创建任何 `TextureMapView` 之前调用；只有用户明确同意后才把 agree 置为 true。
 * 未同意时也调用一次（agree=false），让 SDK 知道政策尚未展示/同意，而不是由应用替用户同意。
 */
object MapPrivacy {
    fun prepare(context: Context, agreed: Boolean) {
        MapsInitializer.updatePrivacyShow(context, true, agreed)
        MapsInitializer.updatePrivacyAgree(context, agreed)
    }
}
