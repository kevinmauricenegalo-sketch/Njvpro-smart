package com.njvpro.smart

import android.app.ActivityManager
import android.content.Context
import android.net.TrafficStats
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.njvpro.smart.data.*
import com.njvpro.smart.ui.AppRoute
import com.njvpro.smart.ui.CatalogToolScreen
import com.njvpro.smart.ui.FullScreenVideoPlayer
import com.njvpro.smart.ui.GeneralSettingsScreen
import com.njvpro.smart.ui.MultiScreenGrid
import com.njvpro.smart.ui.PlayerSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NjvproSmartApp()
        }
    }
}

@Composable
fun NjvproSmartApp() {
    val context = LocalContext.current
    val repo = remember { IptvRepository(context) }
    val scope = rememberCoroutineScope()

    var sources by remember { mutableStateOf(repo.getSources()) }
    var catalog by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var favorites by remember { mutableStateOf(repo.getFavorites()) }
    var settings by remember { mutableStateOf(repo.getSettings()) }
    var lastPlayed by remember { mutableStateOf(repo.getLastPlayed()) }

    var activeScreen by remember { mutableStateOf("DASHBOARD") }
    var currentRoute by remember { mutableStateOf(AppRoute.HOME) }
    var playerSettings by remember { mutableStateOf(PlayerSettings(userAgent = settings.userAgent)) }
    var browserType by remember { mutableStateOf<StreamType?>(null) }
    var browserTitle by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var activeItem by remember { mutableStateOf<MediaItem?>(null) }

    var multiSlots by remember { mutableStateOf<List<MediaItem?>>(listOf(null, null, null, null)) }
    var activeAudioSlot by remember { mutableIntStateOf(0) }
    var pendingSlotIndex by remember { mutableIntStateOf(-1) }

    var showAddSourceDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showSeriesDialogFor by remember { mutableStateOf<MediaItem?>(null) }
    var seriesEpisodes by remember { mutableStateOf<List<EpisodeItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        catalog = repo.loadCatalog()
    }

    var timeString by remember { mutableStateOf("") }
    var dateString by remember { mutableStateOf("") }
    var ramPercent by remember { mutableIntStateOf(0) }
    var ramUsedGb by remember { mutableStateOf("0.0GB") }
    var diskPercent by remember { mutableIntStateOf(0) }
    var diskFreeGb by remember { mutableStateOf("0GB") }
    var downSpeed by remember { mutableStateOf("0.0 Mbps") }
    var upSpeed by remember { mutableStateOf("0.0 Mbps") }
    val ramHistory = remember { mutableStateListOf(45f, 48f, 46f, 50f, 49f, 52f, 49f, 51f) }

    LaunchedEffect(Unit) {
        var prevRx = TrafficStats.getTotalRxBytes()
        var prevTx = TrafficStats.getTotalTxBytes()
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.US)
        val dateFmt = SimpleDateFormat("MMM. d, yyyy", Locale.FRENCH)

        while (true) {
            val now = Date()
            timeString = timeFmt.format(now)
            dateString = dateFmt.format(now).lowercase()

            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val used = mi.totalMem - mi.availMem
            val pct = ((used.toDouble() / mi.totalMem.toDouble()) * 100).toInt().coerceIn(1, 99)
            ramPercent = pct
            ramUsedGb = String.format(Locale.US, "%.1fGB", used / (1024.0 * 1024.0 * 1024.0))
            if (ramHistory.size > 16) ramHistory.removeAt(0)
            ramHistory.add(pct.toFloat())

            val stat = StatFs(Environment.getDataDirectory().path)
            val totalDisk = stat.blockCountLong * stat.blockSizeLong
            val freeDisk = stat.availableBlocksLong * stat.blockSizeLong
            diskPercent = (((totalDisk - freeDisk).toDouble() / totalDisk.toDouble()) * 100).toInt().coerceIn(0, 100)
            diskFreeGb = "${freeDisk / (1024L * 1024L * 1024L)}GB"

            val curRx = TrafficStats.getTotalRxBytes()
            val curTx = TrafficStats.getTotalTxBytes()
            if (curRx >= 0 && prevRx >= 0) {
                val rxMbps = ((curRx - prevRx) * 8.0) / 1_000_000.0
                val txMbps = ((curTx - prevTx) * 8.0) / 1_000_000.0
                downSpeed = String.format(Locale.US, "%.1f Mbps", rxMbps.coerceAtLeast(0.0))
                upSpeed = String.format(Locale.US, "%.1f Mbps", txMbps.coerceAtLeast(0.0))
            }
            prevRx = curRx
            prevTx = curTx

            delay(1000L)
        }
    }

    fun openMediaItem(item: MediaItem) {
        if (pendingSlotIndex in 0..3) {
            val updated = multiSlots.toMutableList()
            updated[pendingSlotIndex] = item
            multiSlots = updated
            pendingSlotIndex = -1
            activeScreen = "MULTISCREEN"
            currentRoute = AppRoute.HOME
            return
        }

        if (item.type == StreamType.SERIES && item.streamUrl.isEmpty()) {
            val src = sources.find { it.id == item.sourceId } ?: return
            isLoading = true
            scope.launch {
                runCatching {
                    seriesEpisodes = repo.fetchSeriesEpisodes(src, item.seriesId)
                    showSeriesDialogFor = item
                }.onFailure {
                    Toast.makeText(context, "Erreur épisodes: ${it.message}", Toast.LENGTH_LONG).show()
                }
                isLoading = false
            }
        } else {
            activeItem = item
            lastPlayed = item
            repo.saveLastPlayed(item)
            activeScreen = "PLAYER"
            currentRoute = AppRoute.HOME
        }
    }
    val favoriteIds = remember(favorites) {
    val favoriteItems = catalog.filter { it.id in favorites }
    (favoriteItems.map { it.streamUrl }.filter { it.isNotEmpty() } + favorites).toSet()
}

val toggleFavoriteByUrl: (String) -> Unit = { url ->
    val matched = catalog.find { it.streamUrl == url }
    if (matched != null) {
        repo.toggleFavorite(matched.id)
        favorites = repo.getFavorites()
    } else if (url.isNotEmpty()) {
        repo.toggleFavorite(url)
        favorites = repo.getFavorites()
    }
}


    when {
        activeScreen == "PLAYER" -> {
            val current = activeItem
            if (current != null) {
                val sameList = remember(current, catalog) {
                    catalog.filter { it.type == current.type && it.streamUrl.isNotEmpty() }
                }
                FullScreenVideoPlayer(
                    item = current,
                    okHttpClient = repo.client,
                    userAgent = playerSettings.userAgent.ifBlank { settings.userAgent },
                    isFavorite = favorites.contains(current.id),
                    onToggleFavorite = { favorites = repo.toggleFavorite(current.id) },
                    onNext = {
                        val idx = sameList.indexOfFirst { it.id == current.id }
                        if (idx != -1 && idx + 1 < sameList.size) openMediaItem(sameList[idx + 1])
                    },
                    onPrev = {
                        val idx = sameList.indexOfFirst { it.id == current.id }
                        if (idx > 0) openMediaItem(sameList[idx - 1])
                    },
                    onBack = { activeScreen = "DASHBOARD" }
                )
            }
        }

        activeScreen == "MULTISCREEN" -> {
            MultiScreenGrid(
                slots = multiSlots,
                activeAudioSlot = activeAudioSlot,
                okHttpClient = repo.client,
                userAgent = playerSettings.userAgent.ifBlank { settings.userAgent },
                onSelectSlotForChannel = { idx ->
                    pendingSlotIndex = idx
                    browserType = StreamType.LIVE
                    browserTitle = "Choisir une chaîne pour l'écran ${idx + 1}"
                    favoritesOnly = false
                    activeScreen = "BROWSER"
                },
                onSelectAudioSlot = { activeAudioSlot = it },
                onBack = { activeScreen = "DASHBOARD" }
            )
        }

        currentRoute == AppRoute.LIVE_TV -> {
            CatalogToolScreen(
                title = "Télévision en direct",
                items = catalog.filter { it.type == StreamType.LIVE },
                favoriteIds = favoriteIds,
                onToggleFavorite = toggleFavoriteByUrl,
                onSelectItem = { openMediaItem(it) },
                onBack = { currentRoute = AppRoute.HOME }
            )
        }

        currentRoute == AppRoute.MOVIES -> {
            CatalogToolScreen(
                title = "Films (VOD)",
                items = catalog.filter { it.type == StreamType.VOD },
                favoriteIds = favoriteIds,
                onToggleFavorite = toggleFavoriteByUrl,
                onSelectItem = { openMediaItem(it) },
                onBack = { currentRoute = AppRoute.HOME }
            )
        }

        currentRoute == AppRoute.SERIES -> {
            CatalogToolScreen(
                title = "Séries",
                items = catalog.filter { it.type == StreamType.SERIES },
                favoriteIds = favoriteIds,
                onToggleFavorite = toggleFavoriteByUrl,
                onSelectItem = { openMediaItem(it) },
                onBack = { currentRoute = AppRoute.HOME }
            )
        }

        currentRoute == AppRoute.EPG_GUIDE -> {
            CatalogToolScreen(
                title = "Guide des chaînes (EPG)",
                items = catalog.filter { it.type == StreamType.LIVE },
                favoriteIds = favoriteIds,
                onToggleFavorite = toggleFavoriteByUrl,
                onSelectItem = { openMediaItem(it) },
                onBack = { currentRoute = AppRoute.HOME },
                isEpgGridMode = true
            )
        }

        currentRoute == AppRoute.CATCHUP -> {
            CatalogToolScreen(
                title = "Revoir (Catch-up)",
                items = catalog.filter { it.type == StreamType.LIVE },
                favoriteIds = favoriteIds,
                onToggleFavorite = toggleFavoriteByUrl,
                onSelectItem = { openMediaItem(it) },
                onBack = { currentRoute = AppRoute.HOME }
            )
        }

        currentRoute == AppRoute.SETTINGS -> {
            GeneralSettingsScreen(
                currentSettings = playerSettings,
                onSaveSettings = { updated ->
                    playerSettings = updated
                    val nextAppSettings = settings.copy(userAgent = updated.userAgent)
                    settings = nextAppSettings
                    repo.saveSettings(nextAppSettings)
                    Toast.makeText(context, "Paramètres généraux enregistrés", Toast.LENGTH_SHORT).show()
                },
                onBack = { currentRoute = AppRoute.HOME }
            )
        }

        activeScreen == "BROWSER" -> {
            CatalogBrowserScreen(
                title = browserTitle,
                items = catalog,
                filterType = browserType,
                favoritesOnly = favoritesOnly,
                favorites = favorites,
                onToggleFavorite = { favorites = repo.toggleFavorite(it) },
                onSelectItem = { openMediaItem(it) },
                onOpenAddSource = { showAddSourceDialog = true },
                onBack = {
                    pendingSlotIndex = -1
                    activeScreen = "DASHBOARD"
                }
            )
        }

        else -> {
            val liveCount = catalog.count { it.type == StreamType.LIVE }
            val vodCount = catalog.count { it.type == StreamType.VOD }
            val seriesCount = catalog.count { it.type == StreamType.SERIES }
            val totalCount = catalog.size
            val expDate = sources.firstOrNull()?.expirationDate ?: "Aucune source"
            val connStatus = if (sources.isNotEmpty()) "ok" else "hors ligne"

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF141830), Color(0xFF0A0D1C))
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF00C6FF), Color(0xFF0072FF))
                                        ),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .border(1.dp, Color(0x77FD3FC), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "NJVPRO",
                                        color = Color.White,
                                        fontWeight = FontWeight.Black,
                                        fontSize = 15.sp,
                                        letterSpacing = 1.sp
                                    )
                                    Text(
                                        text = "SMART",
                                        color = Color(0xFF38BDF8),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp,
                                        letterSpacing = 2.sp
                                    )
                                }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(timeString, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(dateString, color = Color(0xFF94A3B8), fontSize = 12.sp)
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TopCircleIcon(Icons.Default.Diamond, Color(0xFFFFAC15), highlight = true) {
                                showAddSourceDialog = true
                            }
                            TopCircleIcon(Icons.Default.AutoAwesome, Color(0xFFFF84FC)) {
                                browserType = null; browserTitle = "Recherche globale"; favoritesOnly = false
                                currentRoute = AppRoute.LIVE_TV
                            }
                            TopCircleIcon(Icons.Default.Search, Color(0xFFFB923C)) {
                                browserType = null; browserTitle = "Rechercher un flux"; favoritesOnly = false
                                activeScreen = "BROWSER"
                            }
                            TopCircleIcon(Icons.Default.PersonAdd, Color(0xFF38BDF8)) {
                                showAddSourceDialog = true
                            }
                            TopCircleIcon(Icons.Default.VideoLibrary, Color(0xFF47B2B6)) {
                                browserType = StreamType.LIVE; browserTitle = "Télévision en direct"; favoritesOnly = false
                                currentRoute = AppRoute.LIVE_TV
                            }
                            TopCircleIcon(Icons.Default.Download, Color(0xFF60A5FA)) {
                                showAddSourceDialog = true
                            }
                            TopCircleIcon(Icons.Default.GridView, Color(0xFF9333EA)) {
                                activeScreen = "MULTISCREEN"
                            }
                            TopCircleIcon(Icons.Default.Refresh, Color(0xFF38BDF8)) {
                                scope.launch {
                                    isLoading = true
                                    catalog = repo.loadCatalog()
                                    isLoading = false
                                    Toast.makeText(context, "Actualisation des sources...", Toast.LENGTH_SHORT).show()
                                }
                            }
                            TopCircleIcon(Icons.Default.Settings, Color(0xFF94A3B8)) {
                                currentRoute = AppRoute.SETTINGS
                            }
                            TopCircleIcon(Icons.Default.Info, Color(0xFF38BDF8)) {
                                Toast.makeText(context, "NJVPRO SMART v1.0 • Lecteur Natif Media3", Toast.LENGTH_LONG).show()
                            }
                            TopCircleIcon(Icons.Default.Star, Color(0xFFFFAC15)) {
                                browserType = null; browserTitle = "Mes Favoris"; favoritesOnly = true
                                activeScreen = "BROWSER"
                            }
                            TopCircleIcon(Icons.Default.ExitToApp, Color(0xFFFF4DE0)) {
                                if (lastPlayed != null) openMediaItem(lastPlayed!!)
                            }
                            TopCircleIcon(Icons.Default.CheckBoxOutlineBlank, Color(0xFF94A3B8)) {
                                showAddSourceDialog = true
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(2.15f),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                DashboardTile(
                                    modifier = Modifier.weight(1f),
                                    title = "TÉLÉVISION EN DIRECT",
                                    icon = Icons.Default.LiveTv,
                                    colors = listOf(Color(0xFF0A42E8), Color(0xFF06299E))
                                ) {
                                    browserType = StreamType.LIVE
                                    browserTitle = "Télévision en direct"
                                    favoritesOnly = false
                                    currentRoute = AppRoute.LIVE_TV
                                }
                                DashboardTile(
                                    modifier = Modifier.weight(1f),
                                    title = "FILMS",
                                    icon = Icons.Default.PlayCircleFilled,
                                    colors = listOf(Color(0xFFE11D2E), Color(0xFF9E0B18))
                                ) {
                                    browserType = StreamType.VOD
                                    browserTitle = "Films (VOD)"
                                    favoritesOnly = false
                                    currentRoute = AppRoute.MOVIES
                                }
                                DashboardTile(
                                    modifier = Modifier.weight(1f),
                                    title = "SÉRIES",
                                    icon = Icons.Default.Movie,
                                    colors = listOf(Color(0xFF15A332), Color(0xFF0C6B1E))
                                ) {
                                    browserType = StreamType.SERIES
                                    browserTitle = "Séries TV"
                                    favoritesOnly = false
                                    currentRoute = AppRoute.SERIES
                                }
                            }

                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                DashboardTile(
                                    modifier = Modifier.weight(1f),
                                    title = "MULTI-ÉCRAN",
                                    icon = Icons.Default.Dashboard,
                                    colors = listOf(Color(0xFF7214EB), Color(0xFF4B09A6))
                                ) {
                                    activeScreen = "MULTISCREEN"
                                }
                                DashboardTile(
                                    modifier = Modifier.weight(1f),
                                    title = "GUIDE DES CHAÎNES",
                                    icon = Icons.Default.ViewList,
                                    colors = listOf(Color(0xFF1B8EF2), Color(0xFF0F5FB3))
                                ) {
                                    browserType = StreamType.LIVE
                                    browserTitle = "Guide des chaînes (EPG)"
                                    favoritesOnly = false
                                    currentRoute = AppRoute.EPG_GUIDE
                                }
                                DashboardTile(
                                    modifier = Modifier.weight(1f),
                                    title = "REVOIR",
                                    icon = Icons.Default.History,
                                    colors = listOf(Color(0xFFFF5820), Color(0xFFC25E04))
                                ) {
                                    browserType = StreamType.LIVE
                                    browserTitle = "Revoir (Catch-up)"
                                    favoritesOnly = false
                                    currentRoute = AppRoute.CATCHUP
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(Color(0xCC111528), RoundedCornerShape(18.dp))
                                .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(18.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                TelemetryProgressRow("CPU: 4%", 0.04f, Color(0xFFEF4444))
                                TelemetryProgressRow("RAM: $ramPercent% ($ramUsedGb)", ramPercent / 100f, Color(0xFF22C55E))
                                TelemetryProgressRow("GPU: N/A", 0f, Color(0xFF38BDF8))
                                TelemetryProgressRow("Storage: $diskPercent% ($diskFreeGb free)", diskPercent / 100f, Color(0xFFF59E0B))
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MiniTelemetryCard("CPU", "4%", Color(0xFFEF4444), listOf(3f, 5f, 4f, 6f, 4f), Modifier.weight(1f))
                                    MiniTelemetryCard("RAM", "$ramPercent%", Color(0xFF22C55E), ramHistory.toList(), Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MiniTelemetryCard("GPU", "N/A", Color(0xFF38BDF8), emptyList(), Modifier.weight(1f))
                                    MiniTelemetryCard("DISK", "$diskPercent%", Color(0xFFF59E0B), listOf(diskPercent.toFloat(), diskPercent.toFloat()), Modifier.weight(1f))
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF171C34), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("↓ Down: $downSpeed", color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    Text("↑ Up: $upSpeed", color = Color(0xFF60A5FA), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Spacer(Modifier.height(2.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("ENGINE: MEDIA3", color = Color(0xFF94A3B8), fontSize = 10.sp)
                                    Text("MEM: OK • LPM: OFF", color = Color(0xFF94A3B8), fontSize = 10.sp)
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color(0xFF38BDF6), Color(0xFF7C3AED))
                                        )
                                    )
                                    .clickable {
                                        if (lastPlayed != null) {
                                            openMediaItem(lastPlayed!!)
                                        } else if (catalog.isNotEmpty()) {
                                            openMediaItem(catalog.first())
                                        } else {
                                            showAddSourceDialog = true
                                        }
                                    }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = lastPlayed?.name ?: "Continuer",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color.White)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        BottomStatusPill("Date d'expiration", expDate, Color(0xFF22C55E), Modifier.weight(1f))
                        BottomStatusPill("TÉLÉVISION EN DIRECT", "$liveCount", Color(0xFF38BDF6), Modifier.weight(1f))
                        BottomStatusPill("FILMS", "$vodCount", Color(0xFFEF4444), Modifier.weight(1f))
                        BottomStatusPill("SÉRIES", "$seriesCount", Color(0xFF22C55E), Modifier.weight(1f))
                        BottomStatusPill("TOTAL", "$totalCount", Color(0xFFF59E0B), Modifier.weight(1f))
                        BottomStatusPill(
                            "Connecté",
                            connStatus,
                            if (sources.isNotEmpty()) Color(0xFF38BDF8) else Color(0xFF64748B),
                            Modifier.weight(1f)
                        )
                    }
                }

                if (isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xAA000000)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = Color(0xFF38BDF8))
                            Spacer(Modifier.height(10.dp))
                            Text("Chargement des flux en cours...", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    if (showAddSourceDialog) {
        AddSourceDialog(
            sources = sources,
            onDismiss = { showAddSourceDialog = false },
            onAddXtream = { name, server, user, pass ->
                showAddSourceDialog = false
                isLoading = true
                scope.launch {
                    runCatching {
                        val (src, items) = repo.importXtreamSource(name, server, user, pass)
                        val updatedSources = sources + src
                        val updatedCatalog = catalog + items
                        sources = updatedSources
                        catalog = updatedCatalog
                        repo.saveSources(updatedSources)
                        repo.saveCatalog(updatedCatalog)
                        Toast.makeText(context, "${items.size} flux importés !", Toast.LENGTH_LONG).show()
                    }.onFailure {
                        Toast.makeText(context, "Erreur Xtream: ${it.message}", Toast.LENGTH_LONG).show()
                    }
                    isLoading = false
                }
            },
            onAddM3uUrl = { name, url ->
                showAddSourceDialog = false
                isLoading = true
                scope.launch {
                    runCatching {
                        val (src, items) = repo.importM3uFromUrl(name, url)
                        val updatedSources = sources + src
                        val updatedCatalog = catalog + items
                        sources = updatedSources
                        catalog = updatedCatalog
                        repo.saveSources(updatedSources)
                        repo.saveCatalog(updatedCatalog)
                        Toast.makeText(context, "${items.size} flux M3U importés !", Toast.LENGTH_LONG).show()
                    }.onFailure {
                        Toast.makeText(context, "Erreur M3U: ${it.message}", Toast.LENGTH_LONG).show()
                    }
                    isLoading = false
                }
            },
            onImportLocalM3u = { name, rawText ->
                showAddSourceDialog = false
                val srcId = UUID.randomUUID().toString()
                val items = repo.parseM3uText(rawText, srcId)
                val src = PlaylistSource(id = srcId, name = name.ifBlank { "Fichier M3U" }, type = "M3U")
                val updatedSources = sources + src
                val updatedCatalog = catalog + items
                sources = updatedSources
                catalog = updatedCatalog
                scope.launch {
                    repo.saveSources(updatedSources)
                    repo.saveCatalog(updatedCatalog)
                }
                Toast.makeText(context, "${items.size} flux chargés depuis le fichier !", Toast.LENGTH_LONG).show()
            },
            onPlayDirectUrl = { title, url ->
                showAddSourceDialog = false
                openMediaItem(
                    MediaItem(
                        id = "direct_${System.currentTimeMillis()}",
                        name = title.ifBlank { "Flux Direct" },
                        group = "Lecture Directe",
                        streamUrl = url.trim(),
                        type = StreamType.LIVE,
                        sourceId = "direct"
                    )
                )
            },
            onDeleteSource = { srcId ->
                val updatedSources = sources.filterNot { it.id == srcId }
                val updatedCatalog = catalog.filterNot { it.sourceId == srcId }
                sources = updatedSources
                catalog = updatedCatalog
                scope.launch {
                    repo.saveSources(updatedSources)
                    repo.saveCatalog(updatedCatalog)
                }
            }
        )
    }

    if (showSettingsDialog) {
        SettingsDialog(
            settings = settings,
            onSave = {
                settings = it
                playerSettings = playerSettings.copy(userAgent = it.userAgent)
                repo.saveSettings(it)
                showSettingsDialog = false
                Toast.makeText(context, "Paramètres enregistrés", Toast.LENGTH_SHORT).show()
            },
            onResetAll = {
                scope.launch {
                    repo.clearAllData()
                    sources = emptyList()
                    catalog = emptyList()
                    favorites = emptySet()
                    lastPlayed = null
                    showSettingsDialog = false
                    Toast.makeText(context, "Toutes les données ont été effacées", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showSettingsDialog = false }
        )
    }

    showSeriesDialogFor?.let { series ->
        AlertDialog(
            onDismissRequest = { showSeriesDialogFor = null },
            containerColor = Color(0xFF141830),
            title = { Text(series.name, color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                    items(seriesEpisodes) { ep ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showSeriesDialogFor = null
                                    openMediaItem(
                                        MediaItem(
                                            id = "ep_${ep.id}",
                                            name = "${series.name} - S${ep.season}E${ep.episodeNum} ${ep.title}",
                                            group = series.group,
                                            logo = series.logo,
                                            streamUrl = ep.streamUrl,
                                            type = StreamType.SERIES,
                                            sourceId = series.sourceId
                                        )
                                    )
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.PlayCircleOutline, contentDescription = null, tint = Color(0xFF22C55E))
                            Spacer(Modifier.width(10.dp))
                            Text("S${ep.season} • E${ep.episodeNum} ${ep.title}", color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSeriesDialogFor = null }) {
                    Text("Fermer", color = Color(0xFF38BDF8))
                }
            }
        )
    }
}

@Composable
fun TopCircleIcon(icon: ImageVector, tint: Color, highlight: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color(0xFF1E233D))
            .border(
                width = if (highlight) 1.5.dp else 1.dp,
                color = if (highlight) Color(0xFFFFAC15) else Color(0x33FFFFFF),
                shape = CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
    }
}

@Composable
fun DashboardTile(
    modifier: Modifier = Modifier,
    title: String,
    icon: ImageVector,
    colors: List<Color>,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(colors))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(Color(0x26FFFFFF)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = title,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp,
                letterSpacing = 0.6.sp
            )
        }
    }
}

@Composable
fun TelemetryProgressRow(label: String, progress: Float, barColor: Color) {
    Column {
        Text(label, color = Color(0xFFCBD5E1), fontSize = 10.sp)
        Spacer(Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF1E2440))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(barColor)
            )
        }
    }
}

@Composable
fun MiniTelemetryCard(
    title: String,
    value: String,
    accent: Color,
    points: List<Float>,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(62.dp)
            .background(Color(0xFF171C34), RoundedCornerShape(10.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("• $title", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(value, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        if (points.size >= 2) {
            Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
                val path = Path()
                val stepX = size.width / (points.size - 1)
                points.forEachIndexed { idx, v ->
                    val x = idx * stepX
                    val y = size.height - ((v.coerceIn(0f, 100f) / 100f) * size.height)
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = accent, style = Stroke(width = 2.dp.toPx()))
            }
        }
    }
}

@Composable
fun BottomStatusPill(label: String, value: String, dotColor: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .background(Color(0xCC13172B), RoundedCornerShape(14.dp))
            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, color = Color(0xFF94A3B8), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun CatalogBrowserScreen(
    title: String,
    items: List<MediaItem>,
    filterType: StreamType?,
    favoritesOnly: Boolean,
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onSelectItem: (MediaItem) -> Unit,
    onOpenAddSource: () -> Unit,
    onBack: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedGroup by remember { mutableStateOf("Tout") }

    val baseFiltered = remember(items, filterType, favoritesOnly, favorites) {
        items.filter { item ->
            val matchType = filterType == null || item.type == filterType
            val matchFav = !favoritesOnly || favorites.contains(item.id)
            matchType && matchFav
        }
    }

    val groups = remember(baseFiltered) {
        listOf("Tout") + baseFiltered.map { it.group }.distinct().sorted()
    }

    val displayed = remember(baseFiltered, selectedGroup, searchQuery) {
        baseFiltered.filter { item ->
            val matchGroup = selectedGroup == "Tout" || item.group == selectedGroup
            val matchSearch = searchQuery.isBlank() || item.name.contains(searchQuery, ignoreCase = true)
            matchGroup && matchSearch
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D1C))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Retour", tint = Color.White)
                }
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Spacer(Modifier.width(10.dp))
                Text("(${displayed.size})", color = Color(0xFF38BDF8), fontSize = 14.sp)
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Rechercher...", color = Color(0xFF64748B)) },
                singleLine = true,
                modifier = Modifier.width(280.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF38BDF8),
                    unfocusedBorderColor = Color(0xFF334155)
                )
            )
        }

        Spacer(Modifier.height(12.dp))

        if (baseFiltered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Aucune playlist configurée dans NJVPRO SMART", color = Color(0xFF94A3B8), fontSize = 16.sp)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onOpenAddSource,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Ajouter un lien Xtream ou M3U")
                    }
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LazyColumn(
                    modifier = Modifier
                        .width(210.dp)
                        .fillMaxHeight()
                        .background(Color(0xFF12162B), RoundedCornerShape(14.dp))
                        .padding(8.dp)
                ) {
                    items(groups) { grp ->
                        val isSel = grp == selectedGroup
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) Color(0xFF2563EB) else Color.Transparent)
                                .clickable { selectedGroup = grp }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = grp,
                                color = if (isSel) Color.White else Color(0xFFCBD5E1),
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(Color(0xFF12162B), RoundedCornerShape(14.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(displayed, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF191F3A))
                                .clickable { onSelectItem(item) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                val icon = when (item.type) {
                                    StreamType.LIVE -> Icons.Default.LiveTv
                                    StreamType.VOD -> Icons.Default.Movie
                                    StreamType.SERIES -> Icons.Default.VideoLibrary
                                }
                                Icon(icon, contentDescription = null, tint = Color(0xFF38BDF8))
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(item.name, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.group, color = Color(0xFF94A3B8), fontSize = 12.sp)
                                }
                            }
                            IconButton(onClick = { onToggleFavorite(item.id) }) {
                                Icon(
                                    imageVector = if (favorites.contains(item.id)) Icons.Default.Star else Icons.Default.StarBorder,
                                    contentDescription = "Favori",
                                    tint = if (favorites.contains(item.id)) Color(0xFFFFAC15) else Color(0xFF64748B)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddSourceDialog(
    sources: List<PlaylistSource>,
    onDismiss: () -> Unit,
    onAddXtream: (String, String, String, String) -> Unit,
    onAddM3uUrl: (String, String) -> Unit,
    onImportLocalM3u: (String, String) -> Unit,
    onPlayDirectUrl: (String, String) -> Unit,
    onDeleteSource: (String) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var m3uUrl by remember { mutableStateOf("") }
    var directUrl by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: ""
            onImportLocalM3u(name, content)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141830),
        title = { Text("NJVPRO SMART — Gestionnaire de sources", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                ScrollableTabRow(selectedTabIndex = selectedTab, containerColor = Color(0xFF0E1224)) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Xtream API", color = Color.White) })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Lien M3U", color = Color.White) })
                    Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Flux Direct", color = Color.White) })
                    Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Mes Listes (${sources.size})", color = Color.White) })
                }

                Spacer(Modifier.height(12.dp))

                when (selectedTab) {
                    0 -> {
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nom du profil") }, modifier = Modifier.fillMaxWidth(), colors = dialogFieldColors())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = serverUrl, onValueChange = { serverUrl = it }, label = { Text("URL Serveur (ex: http://domaine.com:8080)") }, modifier = Modifier.fillMaxWidth(), colors = dialogFieldColors())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Nom d'utilisateur") }, modifier = Modifier.fillMaxWidth(), colors = dialogFieldColors())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Mot de passe") }, modifier = Modifier.fillMaxWidth(), colors = dialogFieldColors())
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { onAddXtream(name, serverUrl, username, password) },
                            enabled = serverUrl.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Connecter Xtream Codes")
                        }
                    }

                    1 -> {
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nom de la liste") }, modifier = Modifier.fillMaxWidth(), colors = dialogFieldColors())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = m3uUrl, onValueChange = { m3uUrl = it }, label = { Text("Lien M3U / M3U8") }, modifier = Modifier.fillMaxWidth(), colors = dialogFieldColors())
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onAddM3uUrl(name, m3uUrl) },
                                enabled = m3uUrl.isNotBlank(),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Charger URL M3U")
                            }
                            OutlinedButton(
                                onClick = { filePicker.launch("*/*") },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Fichier .m3u local", color = Color.White)
                            }
                        }
                    }

                    2 -> {
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Titre du flux") }, modifier = Modifier.fillMaxWidth(), colors = dialogFieldColors())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(value = directUrl, onValueChange = { directUrl = it }, label = { Text("URL directe (.m3u8, .ts, .mp4)") }, modifier = Modifier.fillMaxWidth(), colors = dialogFieldColors())
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { onPlayDirectUrl(name, directUrl) },
                            enabled = directUrl.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Lancer la lecture immédiate")
                        }
                    }

                    3 -> {
                        if (sources.isEmpty()) {
                            Text("Aucune source enregistrée.", color = Color(0xFF94A3B8))
                        } else {
                            LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                                items(sources) { src ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(src.name, color = Color.White, fontWeight = FontWeight.Bold)
                                            Text("${src.type} • Exp: ${src.expirationDate}", color = Color(0xFF94A3B8), fontSize = 12.sp)
                                        }
                                        IconButton(onClick = { onDeleteSource(src.id) }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Supprimer", tint = Color(0xFFEF4444))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Fermer", color = Color(0xFF38BDF8)) }
        }
    )
}

@Composable
fun SettingsDialog(
    settings: AppSettings,
    onSave: (AppSettings) -> Unit,
    onResetAll: () -> Unit,
    onDismiss: () -> Unit
) {
    var userAgent by remember { mutableStateOf(settings.userAgent) }
    var liveFormat by remember { mutableStateOf(settings.liveFormat) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141830),
        title = { Text("Paramètres du lecteur NJVPRO SMART", color = Color.White, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = userAgent,
                    onValueChange = { userAgent = it },
                    label = { Text("User-Agent HTTP") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = dialogFieldColors()
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Format flux Live :", color = Color.White, fontWeight = FontWeight.Bold)
                    FilterChip(
                        selected = liveFormat == "ts",
                        onClick = { liveFormat = "ts" },
                        label = { Text("MPEG-TS (.ts)") }
                    )
                    FilterChip(
                        selected = liveFormat == "m3u8",
                        onClick = { liveFormat = "m3u8" },
                        label = { Text("HLS (.m3u8)") }
                    )
                }
                OutlinedButton(
                    onClick = onResetAll,
                    border = BorderStroke(1.dp, Color(0xFFEF4444))
                ) {
                    Text("Vider toutes les playlists et caches", color = Color(0xFFEF4444))
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(settings.copy(userAgent = userAgent, liveFormat = liveFormat)) }) {
                Text("Enregistrer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler", color = Color(0xFF94A3B8)) }
        }
    )
}

@Composable
private fun dialogFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedBorderColor = Color(0xFF38BDF8),
    unfocusedLabelColor = Color(0xFF94A3B8),
    focusedLabelColor = Color(0xFF38BDF8),
    unfocusedBorderColor = Color(0xFF334155)
)
