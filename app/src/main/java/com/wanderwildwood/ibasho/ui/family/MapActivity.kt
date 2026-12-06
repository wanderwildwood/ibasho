package com.wanderwildwood.ibasho.ui.family

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.mudita.mmd.components.text.TextMMD
import com.mudita.mmd.components.top_app_bar.TopAppBarMMD
import com.wanderwildwood.ibasho.R
import com.wanderwildwood.ibasho.family.FamilyLogic
import com.wanderwildwood.ibasho.family.FamilyRepository
import com.wanderwildwood.ibasho.ui.FmdActivity
import com.wanderwildwood.ibasho.ui.theme.AppTheme
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

/**
 * Map screen: pins for every person this phone shares with.
 * Tiles come from OpenStreetMap; the map caches for offline use.
 */
@OptIn(ExperimentalMaterial3Api::class)
class MapActivity : FmdActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().load(this, getSharedPreferences("osmdroid", MODE_PRIVATE))
        setContent {
            AppTheme {
                Scaffold(topBar = {
                    TopAppBarMMD(
                        title = { TextMMD(stringResource(R.string.family_map)) },
                        navigationIcon = {
                            IconButton(onClick = { finish() }) {
                                Icon(
                                    painterResource(R.drawable.ic_arrow_back),
                                    contentDescription = stringResource(R.string.back)
                                )
                            }
                        },
                    )
                }) { pad ->
                    Box(modifier = Modifier.padding(pad)) { MapScreen() }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MapScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val repo = remember { FamilyRepository.getInstance(context) }
    var rows by remember { mutableStateOf<List<FamilyRepository.Row>>(emptyList()) }
    var sharing by remember { mutableStateOf(repo.isSharing) }

    fun reload() {
        lifecycleOwner.lifecycleScope.launch {
            try {
                if (repo.isAvailable()) {
                    val look = repo.look()
                    rows = look.rows.filter { it.chosen }
                    sharing = repo.isSharing
                }
            } catch (_: Exception) {
                rows = emptyList()
            }
        }
    }

    DisposableEffect(Unit) {
        reload()
        onDispose {}
    }

    AndroidView(
        factory = { ctx ->
            MapView(ctx).apply {
                setTileSource(TileSourceFactory.MAPNIK)
                controller.setZoom(12.0)
                setOnTouchListener { v, event ->
                    v.performClick()
                    false
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
        update = { mapView ->
            val markers = mutableListOf<Marker>()
            if (sharing && rows.isNotEmpty()) {
                val points = rows.mapNotNull { row ->
                    (row.seen as? FamilyLogic.Seen.Place)?.let { place ->
                        row.shown to place
                    }
                }
                if (points.isNotEmpty()) {
                    val icon = ContextCompat.getDrawable(mapView.context, android.R.drawable.presence_online)
                        ?: android.graphics.drawable.BitmapDrawable()
                    points.forEach { (name, place) ->
                        val marker = Marker(mapView).apply {
                            position = GeoPoint(place.lat, place.lon)
                            title = name
                            setIcon(icon)
                            setOnMarkerClickListener { m, v ->
                                m.showInfoWindow()
                                true
                            }
                        }
                        markers.add(marker)
                    }
                    val bbox = BoundingBox.fromGeoPoints(points.map { GeoPoint(it.second.lat, it.second.lon) })
                    mapView.controller.setCenter(bbox.center)
                    mapView.controller.setZoom(13.0)
                }
            }
            mapView.overlays.clear()
            mapView.overlays.addAll(markers)
            mapView.invalidate()
        },
    )
}
