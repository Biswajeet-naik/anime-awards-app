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
    val audioUrl: String? = null,
    val qualityTag: String = "720P"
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

                // Prefer smooth 720p (H.264/MP4 first for fast hardware decode), fallback up to 1080p
                val validVideos = streamInfo.videoOnlyStreams.filter { it.content.isNotBlank() }
                val bestVideoOnly = validVideos
                    .filter { it.height in 480..720 }
                    .sortedWith(
                        compareByDescending<org.schabi.newpipe.extractor.stream.VideoStream> {
                            it.format?.suffix.equals("mp4", ignoreCase = true)
                        }.thenByDescending { it.height }
                    )
                    .firstOrNull()
                    ?: validVideos
                        .filter { it.height in 360..1080 }
                        .sortedByDescending { it.height }
                        .firstOrNull()

                // Prefer ~128kbps audio so mobile bandwidth stays smooth
                val validAudio = streamInfo.audioStreams.filter { it.content.isNotBlank() }
                val bestAudio = validAudio
                    .filter { it.averageBitrate in 64..160 }
                    .maxByOrNull { it.averageBitrate }
                    ?: validAudio.minByOrNull { it.averageBitrate }

                val muxed = streamInfo.videoStreams
                    .filter { it.content.isNotBlank() && it.height <= 720 }
                    .maxByOrNull { it.height }
                    ?: streamInfo.videoStreams.firstOrNull { it.content.isNotBlank() }

                val result = when {
                    bestVideoOnly != null && bestAudio != null -> {
                        val fmt = bestVideoOnly.format?.suffix?.uppercase() ?: "H.264"
                        ExtractedStream(
                            title = streamInfo.name.ifBlank { anime.title },
                            videoUrl = bestVideoOnly.content,
                            audioUrl = bestAudio.content,
                            qualityTag = "${bestVideoOnly.height}P • $fmt"
                        )
                    }
                    muxed != null -> {
                        val fmt = muxed.format?.suffix?.uppercase() ?: "MP4"
                        ExtractedStream(
                            title = streamInfo.name.ifBlank { anime.title },
                            videoUrl = muxed.content,
                            audioUrl = null,
                            qualityTag = "${muxed.height}P • $fmt"
                        )
                    }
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
