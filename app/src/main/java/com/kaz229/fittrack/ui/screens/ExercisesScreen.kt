package com.kaz229.fittrack.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kaz229.fittrack.data.CatalogLayout
import com.kaz229.fittrack.data.Exercise
import com.kaz229.fittrack.data.Labels
import com.kaz229.fittrack.ui.CatalogState

/**
 * Le catalogue : barre de recherche, parties du corps illustrées, matériel, puis les
 * exercices en grille ou en liste. Les plus pratiqués et ceux qui ont une photo
 * viennent en tête. Réutilisé tel quel dans la feuille de sélection d'une séance.
 */
@Composable
fun ExercisesScreen(
    state: CatalogState,
    onQueryChange: (String) -> Unit,
    onBodyPartFilter: (String?) -> Unit,
    onEquipmentFilter: (String?) -> Unit,
    onSelect: (Exercise) -> Unit,
    modifier: Modifier = Modifier,
    onLayoutChange: (CatalogLayout) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(bottom = 16.dp),
    showHeader: Boolean = false,
) {
    // L'en-tête (recherche, filtres) défile avec les exercices : à l'écran, la place
    // revient aux cartes dès qu'on descend.
    val header: @Composable () -> Unit = {
        CatalogHeader(state, onQueryChange, onBodyPartFilter, onEquipmentFilter, onLayoutChange, showHeader)
    }
    if (state.loading) {
        Column(modifier = modifier.fillMaxSize()) {
            header()
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        return
    }
    when (state.layout) {
        CatalogLayout.GRID -> LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 10.dp,
                end = 10.dp,
                bottom = contentPadding.calculateBottomPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "entete", span = { GridItemSpan(maxLineSpan) }) {
                // L'en-tête déborde de la marge de la grille : il garde ses propres marges,
                // alignées sur celles des autres écrans
                Box(
                    modifier = Modifier.layout { measurable, constraints ->
                        val extra = 20.dp.roundToPx()
                        val width = constraints.maxWidth + extra
                        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                        layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
                    },
                ) { header() }
            }
            items(state.exercises, key = { it.id }) { exercise ->
                ExerciseCard(
                    exercise = exercise,
                    sessions = state.usage[exercise.id] ?: 0,
                    onClick = { onSelect(exercise) },
                    // La grille n'a pas de marge propre : l'en-tête va d'un bord à l'autre
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
        }
        CatalogLayout.LIST -> LazyColumn(modifier = modifier.fillMaxSize(), contentPadding = contentPadding) {
            item(key = "entete") { header() }
            items(state.exercises, key = { it.id }) { exercise ->
                ExerciseRow(
                    exercise = exercise,
                    sessions = state.usage[exercise.id] ?: 0,
                    onClick = { onSelect(exercise) },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun CatalogHeader(
    state: CatalogState,
    onQueryChange: (String) -> Unit,
    onBodyPartFilter: (String?) -> Unit,
    onEquipmentFilter: (String?) -> Unit,
    onLayoutChange: (CatalogLayout) -> Unit,
    showHeader: Boolean,
) {
    Column {
        // Le titre n'apparaît que sur l'onglet : la feuille de sélection d'une séance
        // réutilise cet écran et porte déjà son propre titre.
        if (showHeader) {
            Column(modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp)) {
                Text(
                    text = "Catalogue",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(text = "Exercices", style = MaterialTheme.typography.headlineMedium)
            }
        }
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            label = { Text("Rechercher un exercice") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
        BodyPartRow(
            values = state.bodyParts,
            selected = state.bodyPart,
            onSelect = onBodyPartFilter,
        )
        FilterRow(
            values = state.equipments,
            selected = state.equipment,
            labelOf = Labels::equipment,
            onSelect = onEquipmentFilter,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = when {
                    state.loading -> "Chargement du catalogue…"
                    else -> "${state.exercises.size} exercice(s)"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            LayoutToggle(
                icon = { Icon(Icons.Filled.GridView, contentDescription = "Afficher en grille") },
                selected = state.layout == CatalogLayout.GRID,
                onClick = { onLayoutChange(CatalogLayout.GRID) },
            )
            LayoutToggle(
                icon = { Icon(Icons.AutoMirrored.Filled.ViewList, contentDescription = "Afficher en liste") },
                selected = state.layout == CatalogLayout.LIST,
                onClick = { onLayoutChange(CatalogLayout.LIST) },
            )
        }
    }
}

@Composable
private fun LayoutToggle(icon: @Composable () -> Unit, selected: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
            contentColor = if (selected) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        ),
        modifier = Modifier.semantics { this.selected = selected },
    ) { icon() }
}

/**
 * Les parties du corps en vignettes illustrées : on repère « jambes » ou « dos » à la
 * silhouette avant même de lire le mot.
 */
@Composable
private fun BodyPartRow(values: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        values.forEach { value ->
            val isSelected = value == selected
            val shape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .width(80.dp)
                    .clip(shape)
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                    )
                    .border(
                        width = 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = shape,
                    )
                    .clickable(role = Role.Tab) { onSelect(if (isSelected) null else value) }
                    .semantics { this.selected = isSelected }
                    .padding(top = 10.dp, bottom = 8.dp, start = 4.dp, end = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BodyPartIllustration(
                    bodyPart = value,
                    modifier = Modifier.size(width = 44.dp, height = 66.dp),
                )
                Text(
                    // « Abdos / gainage » ne tient pas sous une vignette : le premier mot suffit
                    text = Labels.bodyPart(value).substringBefore(" /"),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun FilterRow(
    values: List<String>,
    selected: String?,
    labelOf: (String) -> String,
    onSelect: (String?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        values.forEach { value ->
            val isSelected = value == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(if (isSelected) null else value) },
                label = { Text(labelOf(value)) },
            )
        }
    }
}

/** Carte de la grille : la photo en grand, ou la silhouette quand il n'y en a pas. */
@Composable
private fun ExerciseCard(
    exercise: Exercise,
    sessions: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = rememberAssetBitmap(exercise.photoPaths.firstOrNull())
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (exercise.photo == null) {
                BodyPartIllustration(
                    bodyPart = exercise.bodyPart,
                    modifier = Modifier.fillMaxSize().padding(22.dp),
                )
            }
            if (sessions > 0) {
                UsageBadge(
                    sessions = sessions,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                )
            }
        }
        Column(
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                // Deux lignes réservées : les cartes d'une même rangée restent alignées
                minLines = 2,
            )
            Text(
                text = "${exercise.bodyPartLabel} · ${exercise.equipmentLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** « 12× » : combien de séances ont vu passer l'exercice. */
@Composable
private fun UsageBadge(sessions: Int, modifier: Modifier = Modifier) {
    Text(
        text = "$sessions×",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier
            .clip(RoundedCornerShape(99.dp))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .semantics { contentDescription = "Fait en $sessions séance(s)" },
    )
}

@Composable
private fun ExerciseRow(exercise: Exercise, sessions: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExerciseThumbnail(exercise)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = exercise.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${exercise.bodyPartLabel} · ${exercise.targetLabel} · ${exercise.equipmentLabel}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (sessions > 0) UsageBadge(sessions)
    }
}

