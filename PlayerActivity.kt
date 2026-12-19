package com.example.iptvapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.example.iptvapp.data.IptvDatabase
import com.example.iptvapp.data.PlaybackProgressEntity
import kotlinx.coroutines.launch

class PlayerActivity : ComponentActivity() {

    private var exoPlayer: ExoPlayer? = null
    private lateinit var mediaType: String
    private lateinit var mediaId: String
    private lateinit var mediaTitle: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val primaryUrl = intent.getStringExtra("URL") ?: return finish()
        val fallbackUrl = intent.getStringExtra("FALLBACK_URL")
        mediaType = intent.getStringExtra("MEDIA_TYPE") ?: "LIVE"
        mediaId = intent.getStringExtra("MEDIA_ID") ?: ""
        mediaTitle = intent.getStringExtra("TITLE") ?: ""

        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("IPTVSmartersPro")
            .setAllowCrossProtocolRedirects(true)

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
        exoPlayer = player

        var triedFallback = false
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (!triedFallback && fallbackUrl != null) {
                    triedFallback = true
                    player.setMediaItem(MediaItem.fromUri(fallbackUrl))
                    player.prepare()
                    player.playWhenReady = true
                }
            }
        })

        lifecycleScope.launch {
            player.setMediaItem(MediaItem.fromUri(primaryUrl))
            if (mediaType != "LIVE" && mediaId.isNotEmpty()) {
                val saved = IptvDatabase.get(this@PlayerActivity).dao().getProgress(mediaType, mediaId)
                if (saved != null && saved.positionMs > 5_000L) {
                    player.seekTo(saved.positionMs)
                }
            }
            player.prepare()
            player.playWhenReady = true
        }

        setContent {
            AndroidView(
                modifier = Modifier.fillMaxSize().background(Color.Black),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        keepScreenOn = true
                    }
                }
            )
        }
    }

    override fun onPause() {
        super.onPause()
        val player = exoPlayer ?: return
        if (mediaType != "LIVE" && mediaId.isNotEmpty() && player.duration > 0L) {
            val pos = player.currentPosition
            val dur = player.duration
            if (pos.toFloat() / dur.toFloat() < 0.98f) {
                lifecycleScope.launch {
                    IptvDatabase.get(this@PlayerActivity).dao().upsertProgress(
                        PlaybackProgressEntity(mediaType, mediaId, mediaTitle, pos, dur)
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        exoPlayer?.release()
        exoPlayer = null
    }
}
