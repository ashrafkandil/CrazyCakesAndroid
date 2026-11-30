package com.marwacrazycakes.app.ui.components

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.marwacrazycakes.app.data.ContentRepository
import com.marwacrazycakes.app.ui.theme.Muted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Session cache so each video's first frame is fetched at most once. */
private object ThumbnailCache {
    private val hits = ConcurrentHashMap<String, ImageBitmap?>()

    fun getOrFetch(url: String): ImageBitmap? {
        hits[url]?.let { return it }
        val bitmap = fetchFirstFrame(url)
        hits[url] = bitmap
        return bitmap
    }

    private fun fetchFirstFrame(url: String): ImageBitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(url)
            // 250ms in to dodge black first frames that some encoders produce.
            retriever.getFrameAtTime(250_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.asImageBitmap()
        } catch (error: Exception) {
            Log.w("VideoThumbnail", "First frame unavailable for $url", error)
            null
        } finally {
            retriever.release()
        }
    }
}

/**
 * Shows the video's own first frame as a tile preview. The tile's muted
 * background stays visible while the frame loads; if the URL cannot be
 * resolved or no frame can be extracted, the placeholder remains.
 */
@Composable
fun VideoThumbnail(
    src: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val remote = remember(src) { ContentRepository.contentMediaUrl(src) }
    if (remote == null) {
        Box(modifier = modifier.background(Muted))
        return
    }
    var frame by remember(remote) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(remote) {
        if (frame == null) {
            frame = withContext(Dispatchers.IO) { ThumbnailCache.getOrFetch(remote) }
        }
    }
    frame?.let {
        Image(
            bitmap = it,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale,
        )
    }
}
