package com.njvpro.smart.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.njvpro.smart.data.MediaItem

enum class AppRoute {
    HOME,
    LIVE_TV,
    MOVIES,
    SERIES,
    EPG_GUIDE,
    CATCHUP,
    SETTINGS
}

enum class SortOrder(val label: String) {
    DEFAULT("Ordre source"),
    AZ("A → Z"),
    ZA("Z → A")
}

data class PlayerSettings(
    val userAgent: String = "NJVPRO-SMART/1.0 (Android)",
    val bufferMs: Int = 15000,
    val showFavoritesOnlyByDefault: Boolean = false,
    val autoPlayNext: Boolean = true
)

@Composable
fun CatalogToolScreen(
    title: String,
    items: List<MediaItem>,
    favoriteIds: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onSelectItem: (MediaItem) -> Unit,
    onBack: () -> Unit,
    isEpgGridMode: Boolean = false
) {
    var query by remember { mutableStateOf("") }
    var sortOrder by remember { mutableStateOf(SortOrder.DEFAULT) }
    var onlyFavorites by remember { mutableStateOf(false) }

    val groups = remember(items) {
        listOf("Tout") + items.mapNotNull { it.group.takeIf { g -> g.isNotBlank() } }.distinct()
    }
    var selectedGroup by remember { mutableStateOf("Tout") }

    val filteredItems = remember(items, query, sortOrder, onlyFavorites, selectedGroup) {
        val base = items.filter { item ->
            val matchGroup = selectedGroup == "Tout" || item.group == selectedGroup
            val matchQuery = query.isBlank() ||
                item.name.contains(query, ignoreCase = true) ||
                item.group.contains(query, ignoreCase = true)
            val matchFav = !onlyFavorites || favoriteIds.contains(item.streamUrl)
            matchGroup && matchQuery && matchFav
        }
        when (sortOrder) {
            SortOrder.DEFAULT -> base
            SortOrder.AZ -> base.sortedBy { it.name.lowercase() }
            SortOrder.ZA -> base.sortedByDescending { it.name.lowercase() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D1C))
            .padding(12.dp)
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
                Text(
                    text = "$title (${filteredItems.size})",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = onlyFavorites,
                    onClick = { onlyFavorites = !onlyFavorites },
                    label = { Text("Favoris") }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color.White) },
                placeholder = { Text("Rechercher...", color = Color(0xFF94A3B8)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFF38BDF8),
                    unfocusedBorderColor = Color(0xFF334155)
                )
            )

            var expandedSort by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { expandedSort = true }) {
                    Text(sortOrder.label, color = Color.White)
                }
                DropdownMenu(expanded = expandedSort, onDismissRequest = { expandedSort = false }) {
                    SortOrder.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                sortOrder = option
                                expandedSort = false
                            }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LazyColumn(
                modifier = Modifier
                    .width(170.dp)
                    .fillMaxHeight()
                    .background(Color(0xFF11162A), RoundedCornerShape(10.dp))
                    .padding(6.dp)
            ) {
                items(groups) { groupName ->
                    val active = groupName == selectedGroup
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (active) Color(0xFF2563EB) else Color.Transparent,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { selectedGroup = groupName }
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = groupName,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredItems, key = { it.streamUrl + it.name }) { item ->
                    val isFav = favoriteIds.contains(item.streamUrl)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectItem(item) },
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF14182D))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp
                                )
                                Text(
                                    text = if (isEpgGridMode) {
                                        "${item.group} • Grille en direct active"
                                    } else {
                                        item.group
                                    },
                                    color = Color(0xFF94A3B8),
                                    fontSize = 12.sp
                                )
                            }
                            IconButton(onClick = { onToggleFavorite(item.streamUrl) }) {
                                Icon(
                                    imageVector = if (isFav) Icons.Default.Star else Icons.Default.StarBorder,
                                    contentDescription = "Favori",
                                    tint = if (isFav) Color(0xFFFACC15) else Color.White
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
fun GeneralSettingsScreen(
    currentSettings: PlayerSettings,
    onSaveSettings: (PlayerSettings) -> Unit,
    onBack: () -> Unit
) {
    var userAgent by remember(currentSettings) { mutableStateOf(currentSettings.userAgent) }
    var bufferSeconds by remember(currentSettings) {
        mutableStateOf((currentSettings.bufferMs / 1000).toString())
    }
    var autoPlayNext by remember(currentSettings) { mutableStateOf(currentSettings.autoPlayNext) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0D1C))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Retour", tint = Color.White)
            }
            Text(
                "PARAMÈTRES GÉNÉRAUX — NJVPRO SMART",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }

        OutlinedTextField(
            value = userAgent,
            onValueChange = { userAgent = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("User-Agent du lecteur") },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            )
        )

        OutlinedTextField(
            value = bufferSeconds,
            onValueChange = { bufferSeconds = it.filter { ch -> ch.isDigit() } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Tampon minimum (secondes)") },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Lecture automatique suivante", color = Color.White)
            Switch(checked = autoPlayNext, onCheckedChange = { autoPlayNext = it })
        }

        Button(
            onClick = {
                val secs = bufferSeconds.toIntOrNull()?.coerceIn(3, 60) ?: 15
                onSaveSettings(
                    PlayerSettings(
                        userAgent = userAgent.ifBlank { "NJVPRO-SMART/1.0 (Android)" },
                        bufferMs = secs * 1000,
                        autoPlayNext = autoPlayNext
                    )
                )
                onBack()
            }
        ) {
            Text("Enregistrer les paramètres")
        }
    }
}
