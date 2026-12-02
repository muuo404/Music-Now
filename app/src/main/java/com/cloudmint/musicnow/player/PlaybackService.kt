package com.cloudmint.musicnow.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.cloudmint.musicnow.MainActivity

class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val rawPlayer = PlayerManager.getOrCreatePlayer(applicationContext)

        // Wrap ExoPlayer because PlayerManager loads one MediaItem at a time while holding the full
        // queue. Advertising next/previous commands ensures notification, lock-screen, and Bluetooth
        // controls work reliably in the background.
        val sessionPlayer = object : ForwardingPlayer(rawPlayer) {
            private val skipCommands = intArrayOf(
                COMMAND_SEEK_TO_NEXT,
                COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                COMMAND_SEEK_TO_PREVIOUS,
                COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
            )

            override fun getAvailableCommands(): Player.Commands {
                val base = super.getAvailableCommands()
                if (PlayerManager.queue.value.isEmpty()) return base
                val builder = base.buildUpon()
                skipCommands.forEach { builder.add(it) }
                return builder.build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                if (command in skipCommands && PlayerManager.queue.value.isNotEmpty()) {
                    return true
                }
                return super.isCommandAvailable(command)
            }

            override fun hasNextMediaItem(): Boolean {
                return PlayerManager.queue.value.isNotEmpty() || super.hasNextMediaItem()
            }

            override fun hasPreviousMediaItem(): Boolean {
                return PlayerManager.queue.value.isNotEmpty() || super.hasPreviousMediaItem()
            }

            override fun seekToNext() {
                if (PlayerManager.queue.value.isNotEmpty()) {
                    PlayerManager.skipNext()
                } else {
                    super.seekToNext()
                }
            }

            override fun seekToNextMediaItem() {
                if (PlayerManager.queue.value.isNotEmpty()) {
                    PlayerManager.skipNext()
                } else {
                    super.seekToNextMediaItem()
                }
            }

            override fun seekToPrevious() {
                if (PlayerManager.queue.value.isNotEmpty()) {
                    PlayerManager.skipPrevious()
                } else {
                    super.seekToPrevious()
                }
            }

            override fun seekToPreviousMediaItem() {
                if (PlayerManager.queue.value.isNotEmpty()) {
                    PlayerManager.skipPrevious()
                } else {
                    super.seekToPreviousMediaItem()
                }
            }
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(pendingIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}
