package com.biswajeet.animeawards

import android.os.Handler
import android.os.Looper
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import kotlin.concurrent.thread

data class ExtractedStream(
    val title: String,
    val videoUrl: String,
    val audioUrl: String? = null
)

object YouTubeStreamApi {

    @Volatile
    private var initialized = false

    @Synchronized
    private fun ensureInit() {
        if (!initialized) {
            NewPipe.init(OkHttpDownloader.instance, Localization.DEFAULT)
            initialized = true
        }
    }

    fun fetchThemeStream(anime: Anime, type: String, callback: (ExtractedStream?, String?) -> Unit) {
        thread {
            try {
                ensureInit()
                val yt = ServiceList.YouTube
                val suffix = if (type.equals("ED", ignoreCase = true)) "ending" else "opening"
                val query = "${anime.title} anime $suffix creditless"

                val searchHandler = yt.searchQHFactory.fromQuery(query, listOf("videos"), "")
                val searchInfo = SearchInfo.getInfo(yt, searchHandler)

                val videos = searchInfo.relatedItems.filterIsInstance<StreamInfoItem>()
                val pick = videos.firstOrNull { it.duration in 45..360 } ?: videos.firstOrNull()

                if (pick == null) {
                    postMain { callback(null, "NO YOUTUBE MATCH FOR: $query") }
                    return@thread
                }

                val streamInfo = StreamInfo.getInfo(yt, pick.url)

                val bestVideoOnly = streamInfo.videoOnlyStreams
                    .filter { it.content.isNotBlank() && it.height in 480..1080 }
                    .sortedByDescending { it.height }
                    .firstOrNull()

                val bestAudio = streamInfo.audioStreams
                    .filter { it.content.isNotBlank() }
                    .maxByOrNull { it.averageBitrate }

                val muxed = streamInfo.videoStreams
                    .filter { it.content.isNotBlank() }
                    .maxByOrNull { it.height }

                val result = when {
                    bestVideoOnly != null && bestAudio != null -> ExtractedStream(
                        title = streamInfo.name.ifBlank { anime.title },
                        videoUrl = bestVideoOnly.content,
                        audioUrl = bestAudio.content
                    )
                    muxed != null -> ExtractedStream(
                        title = streamInfo.name.ifBlank { anime.title },
                        videoUrl = muxed.content,
                        audioUrl = null
                    )
                    else -> null
                }

                if (result != null) {
                    postMain { callback(result, null) }
                } else {
                    postMain { callback(null, "NO PLAYABLE STREAM FOUND FOR THIS VIDEO") }
                }
            } catch (e: Exception) {
                postMain { callback(null, "EXTRACTOR ERR: ${e.javaClass.simpleName} - ${e.message?.take(140)}") }
            }
        }
    }

    private fun postMain(block: () -> Unit) {
        Handler(Looper.getMainLooper()).post(block)
    }
}
