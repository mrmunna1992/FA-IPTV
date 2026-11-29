
package com.fa.iptv

import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL
import java.net.HttpURLConnection

data class Channel(
    val name: String,
    val url: String,
    val logo: String = "",
    val group: String = "Other"
)

class MainActivity : ComponentActivity() {

    private val playlistUrl =
        "https://raw.githubusercontent.com/mrmunna1992/iptv/refs/heads/main/Playlist.m3u"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val player = ExoPlayer.Builder(this).build()

        setContent {
            FAPlayer(
                player = player,
                playlistUrl = playlistUrl
            )
        }
    }

    override fun onDestroy() {
        super.onDestroy()
    }
}

suspend fun loadPlaylist(url: String): List<Channel> =
    withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection()
                as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 20000

        try {
            val result = mutableListOf<Channel>()
            var name = ""
            var logo = ""
            var group = "Other"

            connection.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    when {
                        line.startsWith("#EXTINF:") -> {
                            val attrs = Regex("""([\w-]+)="([^"]*)"""")
                                .findAll(line)
                                .associate {
                                    it.groupValues[1] to it.groupValues[2]
                                }

                            name = line.substringAfterLast(",")
                                .trim().ifEmpty { "Unknown Channel" }
                            logo = attrs["tvg-logo"] ?: ""
                            group = attrs["group-title"] ?: "Other"
                        }

                        line.startsWith("http://") ||
                        line.startsWith("https://") -> {
                            if (name.isNotEmpty()) {
                                result.add(
                                    Channel(name, line.trim(), logo, group)
                                )
                                name = ""
                                logo = ""
                                group = "Other"
                            }
                        }
                    }
                }
            }
            result
        } finally {
            connection.disconnect()
        }
    }

@Composable
fun FAPlayer(
    player: ExoPlayer,
    playlistUrl: String
) {
    val context = LocalContext.current

    var channels by remember { mutableStateOf(emptyList<Channel>()) }
    var selected by remember { mutableIntStateOf(-1) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("All") }

    val categories = remember(channels) {
        listOf("All") + channels.map { it.group }.distinct()
    }

    val visibleChannels = remember(channels, category) {
        if (category == "All") channels
        else channels.filter { it.group == category }
    }

    fun play(index: Int) {
        if (index !in channels.indices) return
        selected = index
        player.setMediaItem(MediaItem.fromUri(channels[index].url))
        player.prepare()
        player.play()
    }

    fun refresh() {
        loading = true
        error = ""
        (context as? ComponentActivity)?.lifecycleScope?.launch {
            try {
                val newChannels = loadPlaylist(playlistUrl)
                channels = newChannels
                if (selected >= newChannels.size) selected = -1
                loading = false
            } catch (e: Exception) {
                error = "Playlist load failed: ${e.message}"
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        refresh()
    }

    DisposableEffect(player) {
        onDispose {
            player.release()
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Color(0xFF080D17),
            surface = Color(0xFF111B2B),
            primary = Color(0xFF13B9D5)
        )
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF080D17))
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_DOWN,
                            KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                                if (channels.isNotEmpty()) {
                                    play((selected + 1).coerceIn(0, channels.lastIndex))
                                }
                                true
                            }

                            KeyEvent.KEYCODE_DPAD_UP,
                            KeyEvent.KEYCODE_CHANNEL_UP -> {
                                if (channels.isNotEmpty()) {
                                    play(if (selected <= 0) 0 else selected - 1)
                                }
                                true
                            }

                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                                if (player.isPlaying) player.pause()
                                else player.play()
                                true
                            }

                            else -> false
                        }
                    } else false
                }
                .focusable()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF101D30))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "FA IPTV",
                    color = Color(0xFF19C7E5),
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { refresh() }) {
                    Text("↻ Refresh", color = Color.White)
                }
            }

            Row(Modifier.weight(1f).fillMaxWidth()) {

                Column(
                    Modifier
                        .weight(0.38f)
                        .fillMaxHeight()
                        .padding(8.dp)
                ) {
                    Text(
                        "LIVE CHANNELS",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(8.dp)
                    )

                    if (loading) {
                        CircularProgressIndicator()
                    } else if (error.isNotEmpty()) {
                        Text(error, color = Color.Red)
                    } else {
                        LazyColumn {
                            itemsIndexed(visibleChannels) { _, channel ->
                                val actualIndex = channels.indexOf(channel)
                                val active = actualIndex == selected

                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp)
                                        .background(
                                            if (active) Color(0xFF07536B)
                                            else Color(0xFF142237),
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable { play(actualIndex) }
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        channel.name,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = if (active)
                                            FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    Modifier
                        .weight(0.62f)
                        .fillMaxHeight()
                        .padding(8.dp)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(Color.Black, RoundedCornerShape(10.dp))
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    this.player = player
                                    useController = true
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxSize()
                        )

                        if (selected < 0) {
                            Text(
                                "FA IPTV\nSelect a channel",
                                color = Color.White,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                    }

                    Text(
                        if (selected in channels.indices)
                            channels[selected].name else "No channel selected",
                        color = Color.White,
                        fontSize = 18.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}
