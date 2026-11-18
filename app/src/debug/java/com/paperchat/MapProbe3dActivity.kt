package com.paperchat

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.MapsInitializer
import com.amap.api.maps.TextureMapView
import com.amap.api.maps.model.CameraPosition
import com.amap.api.maps.model.LatLng
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.PolylineOptions
import com.paperchat.ui.theme.PaperChatTheme

class MapProbe3dActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapsInitializer.updatePrivacyShow(this, true, true)
        MapsInitializer.updatePrivacyAgree(this, true)
        Log.i(TAG, "sdk version ${MapsInitializer.getVersion()}")
        setContent {
            PaperChatTheme {
                ProbeMap(modifier = Modifier.fillMaxSize())
            }
        }
    }

    private companion object {
        const val TAG = "MapProbe3d"
    }
}

@Composable
private fun ProbeMap(modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            val view = TextureMapView(context)
            view.onCreate(null)
            view.map.apply {
                setOnMapLoadedListener { Log.i(TAG, "map loaded") }
                addMarker(MarkerOptions().position(HANGZHOU).title("杭州"))
                addMarker(MarkerOptions().position(NEARBY).title("附近"))
                addPolyline(PolylineOptions().add(HANGZHOU, NEARBY).width(8f))
                moveCamera(CameraUpdateFactory.newLatLngZoom(HANGZHOU, 12f))
                setOnMapClickListener { latLng ->
                    Log.i(TAG, "click ${latLng.latitude},${latLng.longitude}")
                }
                setOnCameraChangeListener(object : com.amap.api.maps.AMap.OnCameraChangeListener {
                    override fun onCameraChange(position: CameraPosition?) = Unit

                    override fun onCameraChangeFinish(position: CameraPosition?) {
                        Log.i(TAG, "camera zoom ${position?.zoom}")
                    }
                })
            }
            view
        },
        onRelease = { view -> view.onDestroy() },
    )
    DisposableEffect(Unit) {
        onDispose { Log.i(TAG, "probe disposed") }
    }
}

private const val TAG = "MapProbe3d"
private val HANGZHOU = LatLng(30.274085, 120.15507)
private val NEARBY = LatLng(30.280000, 120.165000)
