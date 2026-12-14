package com.kaz229.fittrack.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kaz229.fittrack.data.Exercise
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Photos d'exercices lues dans les assets. Une liste qui défile en redemande
 * sans cesse : un petit cache évite de décoder deux fois la même image.
 */
private object PhotoCache {
    // ~25 Ko par vignette décodée en 360 px : 8 Mo couvrent largement un écran et son retour
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    suspend fun load(context: Context, path: String): ImageBitmap? {
        cache.get(path)?.let { return it.asImageBitmap() }
        return withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open(path).use(BitmapFactory::decodeStream)
            }.getOrNull()?.also { cache.put(path, it) }?.asImageBitmap()
        }
    }
}

@Composable
private fun rememberAssetBitmap(path: String?): ImageBitmap? {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, path) {
        value = path?.let { PhotoCache.load(context, it) }
    }
    return bitmap
}

/** Vignette carrée de la liste ; sans photo, un pictogramme garde l'alignement. */
@Composable
fun ExerciseThumbnail(exercise: Exercise, size: Dp = 56.dp) {
    val bitmap = rememberAssetBitmap(exercise.photoPaths.firstOrNull())
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Filled.FitnessCenter,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size / 2.4f),
            )
        }
    }
}

/**
 * Les deux photos de l'exercice en alternance, départ puis arrivée : assez pour lire
 * le mouvement sans vidéo. Rien n'est affiché quand l'exercice n'a pas de photo.
 */
@Composable
fun ExercisePhotos(exercise: Exercise, modifier: Modifier = Modifier) {
    val paths = exercise.photoPaths
    if (paths.isEmpty()) return
    val start = rememberAssetBitmap(paths[0])
    val end = rememberAssetBitmap(paths.getOrNull(1))
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(exercise.id, end) {
        if (end == null) return@LaunchedEffect
        while (true) {
            delay(1_400)
            frame = 1 - frame
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(3f / 2f)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Crossfade(
            targetState = if (frame == 1 && end != null) end else start,
            animationSpec = tween(350),
            label = "photo",
        ) { bitmap ->
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = "Photo de l'exercice ${exercise.name}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
