package at.nichtzuspaet.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.nichtzuspaet.app.model.DesignTheme
import at.nichtzuspaet.app.model.Place
import at.nichtzuspaet.app.ui.components.CardTone
import at.nichtzuspaet.app.ui.components.GlassCard
import at.nichtzuspaet.app.ui.components.PrimaryPillButton
import at.nichtzuspaet.app.ui.components.SecondaryPillButton
import at.nichtzuspaet.app.ui.components.ThemeTogglePill
import at.nichtzuspaet.app.ui.theme.LocalViennaPalette
import at.nichtzuspaet.app.ui.theme.ManropeFontFamily
import java.util.UUID

@Composable
fun PlacesScreen(
    places: List<Place>,
    designTheme: DesignTheme,
    onToggleTheme: () -> Unit,
    onSavePlace: (Place) -> Unit,
    onDeletePlace: (String) -> Unit,
    onSearchPlaces: suspend (String) -> List<Place>,
) {
    val palette = LocalViennaPalette.current
    val homePlace = places.firstOrNull { it.isHome }
    val otherPlaces = places.filter { !it.isHome }

    var editingPlace by remember { mutableStateOf<Place?>(null) }
    var searchingForNewPlace by remember { mutableStateOf(false) }
    var pickedNewPlace by remember { mutableStateOf<Place?>(null) }
    var newPlaceLabel by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Deine Orte",
                    color = palette.text,
                    fontFamily = ManropeFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 28.sp,
                )
                ThemeTogglePill(currentTheme = designTheme, onToggle = onToggleTheme)
            }
        }

        if (homePlace != null) {
            item {
                GlassCard(
                    tone = CardTone.HERO,
                    onClick = { editingPlace = homePlace },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Home,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Standard-Startpunkt",
                            color = palette.muted,
                            fontFamily = ManropeFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                    Text(
                        text = homePlace.label,
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                    )
                    Text(
                        text = homePlace.name,
                        color = palette.text,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                    Text(
                        text = "Tippen zum Ändern",
                        color = palette.muted,
                        fontFamily = ManropeFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        item {
            Text(
                text = "Lieblingsziele",
                color = palette.muted,
                fontFamily = ManropeFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp),
            )
        }

        items(otherPlaces, key = { it.id }) { place ->
            GlassCard(onClick = { editingPlace = place }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Place,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(22.dp),
                        )
                        Column {
                            Text(
                                text = place.label,
                                color = palette.text,
                                fontFamily = ManropeFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                            )
                            Text(
                                text = place.name,
                                color = palette.muted,
                                fontFamily = ManropeFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SecondaryPillButton(
                            text = "Start",
                            onClick = { onSavePlace(place.copy(isHome = true)) },
                            minHeight = 36.dp,
                        )
                        IconButton(onClick = { onDeletePlace(place.id) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Ort löschen",
                                tint = palette.muted,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(4.dp))
            PrimaryPillButton(
                text = "+ Neuer Ort",
                onClick = {
                    pickedNewPlace = null
                    newPlaceLabel = ""
                    searchingForNewPlace = true
                },
            )
        }
    }

    val editTarget = editingPlace
    if (editTarget != null) {
        PlaceSearchDialog(
            title = "Adresse für „${editTarget.label}“ suchen",
            allowGps = false,
            savedPlaces = places,
            onSearch = onSearchPlaces,
            onSelectGps = {},
            onSelectPlace = { picked ->
                onSavePlace(
                    editTarget.copy(
                        name = picked.name,
                        lat = picked.lat,
                        lon = picked.lon,
                    )
                )
                editingPlace = null
            },
            onDismiss = { editingPlace = null },
        )
    }

    // Step 1: Search the actual address or transit stop FIRST (no confusion!)
    if (searchingForNewPlace) {
        PlaceSearchDialog(
            title = "1. Adresse oder Haltestelle suchen",
            allowGps = false,
            savedPlaces = emptyList(),
            onSearch = onSearchPlaces,
            onSelectGps = {},
            onSelectPlace = { picked ->
                searchingForNewPlace = false
                pickedNewPlace = picked
                newPlaceLabel = picked.label
            },
            onDismiss = { searchingForNewPlace = false },
        )
    }

    // Step 2: Optional short label (already pre-filled with the picked address/stop + quick chips!)
    val picked = pickedNewPlace
    if (picked != null) {
        AlertDialog(
            onDismissRequest = { pickedNewPlace = null },
            title = { Text("2. Kurzname für diesen Ort", fontFamily = ManropeFontFamily, fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = picked.name,
                        fontFamily = ManropeFontFamily,
                        fontSize = 12.sp,
                    )
                    OutlinedTextField(
                        value = newPlaceLabel,
                        onValueChange = { newPlaceLabel = it },
                        label = { Text("Name (z. B. Schule, Arbeit, Gym)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("Schule", "Uni", "Arbeit", "Gym").forEach { quick ->
                            SecondaryPillButton(
                                text = quick,
                                onClick = { newPlaceLabel = quick },
                                minHeight = 32.dp,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newPlaceLabel.trim().isNotEmpty(),
                    onClick = {
                        onSavePlace(
                            Place(
                                id = UUID.randomUUID().toString(),
                                label = newPlaceLabel.trim(),
                                name = picked.name,
                                lat = picked.lat,
                                lon = picked.lon,
                                isHome = false,
                            )
                        )
                        pickedNewPlace = null
                    },
                ) { Text("Speichern") }
            },
            dismissButton = {
                TextButton(onClick = { pickedNewPlace = null }) { Text("Abbrechen") }
            },
        )
    }
}
