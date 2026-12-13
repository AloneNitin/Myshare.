package com.myshare.premium.ui

import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.myshare.premium.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL

private data class YouTubeVideo(val id: String, val title: String, val channel: String)
private data class YouTubeSearchState(
    val videos: List<YouTubeVideo> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
)

private suspend fun searchYouTube(query: String): YouTubeSearchState = withContext(Dispatchers.IO) {
    val key = BuildConfig.YOUTUBE_API_KEY
    if (key.isBlank()) return@withContext YouTubeSearchState(error = "YouTube API key missing. Check the YOUTUBE_API_KEY GitHub Secret.")
    var connection: HttpURLConnection? = null
    try {
        val endpoint = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=10&q=" +
            URLEncoder.encode(query, "UTF-8") + "&key=" + URLEncoder.encode(key, "UTF-8")
        connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 15000
        }
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        val body = stream.bufferedReader().use { it.readText() }
        if (code !in 200..299) {
            val message = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull().orEmpty()
            return@withContext YouTubeSearchState(error = message.ifBlank { "YouTube search failed (HTTP $code)." })
        }
        val items = JSONObject(body).optJSONArray("items")
        val videos = buildList {
            if (items != null) for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val id = item.optJSONObject("id")?.optString("videoId").orEmpty()
                val snippet = item.optJSONObject("snippet") ?: continue
                if (id.isNotBlank()) add(YouTubeVideo(id, snippet.optString("title", "YouTube video"), snippet.optString("channelTitle", "YouTube")))
            }
        }
        YouTubeSearchState(videos, error = if (videos.isEmpty()) "No videos found. Try another search." else null)
    } catch (e: Exception) {
        YouTubeSearchState(error = e.message ?: "Could not connect to YouTube.")
    } finally {
        connection?.disconnect()
    }
}

@Composable
fun YouTubeVideosSection(query: String) {
    var state by remember { mutableStateOf(YouTubeSearchState(loading = true)) }
    var selectedVideo by remember { mutableStateOf<YouTubeVideo?>(null) }

    LaunchedEffect(query) {
        state = YouTubeSearchState(loading = true)
        selectedVideo = null
        delay(500)
        state = searchYouTube(query)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        selectedVideo?.let { video ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(video.title, style = MaterialTheme.typography.titleSmall)
                    AndroidView(
                        modifier = Modifier.fillMaxWidth().height(220.dp),
                        factory = { context ->
                            WebView(context).apply {
                                webChromeClient = WebChromeClient()
                                webViewClient = WebViewClient()
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.mediaPlaybackRequiresUserGesture = true
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                settings.javaScriptCanOpenWindowsAutomatically = true
                                settings.setSupportMultipleWindows(false)
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                val html = """
                                    <!doctype html>
                                    <html>
                                    <head>
                                      <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
                                      <style>
                                        html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}
                                        iframe{position:absolute;inset:0;width:100%;height:100%;border:0}
                                      </style>
                                    </head>
                                    <body>
                                      <iframe
                                        src="https://www.youtube.com/embed/${video.id}?playsinline=1&rel=0&origin=https%3A%2F%2Fwww.youtube.com"
                                        title="YouTube video player"
                                        allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
                                        referrerpolicy="strict-origin-when-cross-origin"
                                        allowfullscreen>
                                      </iframe>
                                    </body>
                                    </html>
                                """.trimIndent()
                                loadDataWithBaseURL("https://www.youtube.com/", html, "text/html", "UTF-8", null)
                            }
                        }
                    )
                    TextButton(onClick = { selectedVideo = null }) { Text("Close player") }
                }
            }
        }

        when {
            state.loading -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator()
                Text("Searching YouTube…")
            }
            state.error != null && state.videos.isEmpty() -> Text(state.error!!)
            else -> LazyColumn(
                modifier = Modifier.fillMaxWidth().height(360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.videos, key = { it.id }) { video ->
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(video.title, style = MaterialTheme.typography.bodyMedium)
                                Text(video.channel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(onClick = { selectedVideo = video }) { Text("Play") }
                        }
                    }
                }
            }
        }
        state.error?.takeIf { state.videos.isNotEmpty() }?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
