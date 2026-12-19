package com.cloudmint.musicnow.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.cloudmint.musicnow.data.DownloadFormat
import com.cloudmint.musicnow.data.DownloadManager
import com.cloudmint.musicnow.data.LocalStore
import com.cloudmint.musicnow.model.Track
import com.cloudmint.musicnow.theme.LocalYtmTheme

val DownloadFormat.displayName: String
    get() = when (this) {
        DownloadFormat.AUDIO_ONLY -> "Audio only"
        DownloadFormat.VIDEO_WITH_AUDIO -> "Video with audio"
    }

data class DownloadBatch(val trackIds: Set<String>, val format: DownloadFormat)

object DownloadBatchUiState {
    var latest by mutableStateOf<DownloadBatch?>(null)
        private set

    fun record(trackIds: Set<String>, format: DownloadFormat) {
        latest = DownloadBatch(trackIds, format)
    }
}

class DownloadChooserState internal constructor(private val context: Context) {
    var pendingTracks by mutableStateOf<List<Track>?>(null)
        private set

    fun request(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        if (LocalStore.appPrefs.value.askDownloadFormat) pendingTracks = tracks
        else dispatch(tracks, LocalStore.appPrefs.value.defaultDownloadFormat)
    }

    fun dismiss() { pendingTracks = null }

    fun choose(format: DownloadFormat) {
        val tracks = pendingTracks ?: return
        pendingTracks = null
        dispatch(tracks, format)
    }

    private fun dispatch(tracks: List<Track>, format: DownloadFormat) {
        val pendingIds = tracks.map { it.id }.toSet() - DownloadManager.downloadStates.value.keys
        val candidates = pendingIds.filterNot { DownloadManager.isDownloaded(it, format) }.toSet()
        val accepted = if (tracks.size == 1) {
            if (DownloadManager.downloadTrack(tracks.first(), format)) 1 else 0
        } else DownloadManager.downloadTracks(tracks, format)
        if (accepted > 0) {
            if (tracks.size > 1) DownloadBatchUiState.record(candidates, format)
            val summary = if (tracks.size == 1) "${format.displayName} queued" else "$accepted ${format.displayName.lowercase()} downloads queued"
            Toast.makeText(context, "$summary. MusicNow > Library > Downloads (private app storage)", Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
fun rememberDownloadChooserState(): DownloadChooserState {
    val context = LocalContext.current
    return remember(context) { DownloadChooserState(context.applicationContext) }
}

@Composable
fun DownloadChoiceDialog(state: DownloadChooserState) {
    val tracks = state.pendingTracks ?: return
    val ytm = LocalYtmTheme.current
    AlertDialog(
        onDismissRequest = state::dismiss,
        containerColor = ytm.menuFill,
        titleContentColor = ytm.text,
        textContentColor = ytm.textDim,
        title = { Text("Download ${if (tracks.size == 1) "song" else "${tracks.size} songs"}") },
        text = {
            Column {
                Text("Choose a format for ${if (tracks.size == 1) "this song" else "this batch"}. Offline copies are stored in private app storage.")
                TextButton(onClick = state::dismiss) { Text("Cancel", color = ytm.textDim) }
            }
        },
        confirmButton = {
            TextButton(onClick = { state.choose(DownloadFormat.AUDIO_ONLY) }) {
                Text("Audio only", color = ytm.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = { state.choose(DownloadFormat.VIDEO_WITH_AUDIO) }) {
                Text("Video with audio", color = ytm.accent)
            }
        }
    )
}
