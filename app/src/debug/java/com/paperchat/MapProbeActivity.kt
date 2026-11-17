package com.paperchat

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import com.amap.api.maps2d.CameraUpdateFactory
import com.amap.api.maps2d.MapView
import com.amap.api.maps2d.model.LatLng
import com.amap.api.maps2d.model.MarkerOptions

class MapProbeActivity : ComponentActivity() {
    private lateinit var mapView: MapView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mapView = MapView(this)
        setContentView(mapView)
        mapView.onCreate(savedInstanceState)
        mapView.map.apply {
            setOnMapLoadedListener { Log.i(TAG, "map loaded") }
            addMarker(MarkerOptions().position(HANGZHOU).title("杭州"))
            moveCamera(CameraUpdateFactory.newLatLngZoom(HANGZHOU, 12f))
        }
    }

    override fun onResume() {
        super.onResume()
        mapView.onResume()
    }

    override fun onPause() {
        mapView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        mapView.onDestroy()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView.onSaveInstanceState(outState)
    }

    private companion object {
        const val TAG = "MapProbe"
        val HANGZHOU = LatLng(30.274085, 120.15507)
    }
}
