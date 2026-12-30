package com.biswajeet.animeawards

import android.os.Handler
import android.os.Looper
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

data class ExtractedStream(
    val title: String,
    val videoUrl: String,
    val audioUrl: String? = null,
    val qualityTag: String = "720P"
)

object YouTubeStreamApi {

    private const val CACHE_TTL_MS = 25 * 60 * 1000L

    private data class CachedEntry(val timestamp: Long, val stream: ExtractedStream)

    private val streamCache = ConcurrentHashMap<String, CachedEntry>()
    private val inFlightPrefetch = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    @Volatile
    private var initialized = false

    @Synchronized
    private fun ensureInit() {
        if (!initialized) {
            NewPipe.init(OkHttpDownloader.instance, Localization.DEFAULT)
            initialized = true
        }
    }

    private fun cacheKey(anime: Anime, type: String): String =
        "${anime.id}_${type.uppercase()}"

    private fun getCached(key: String): ExtractedStream? {
        val entry = streamCache[key] ?: return null
        if (System.currentTimeMillis() - entry.timestamp > CACHE_TTL_MS) {
            streamCache.remove(key)
            return null
        }
        return entry.stream
    }

    fun prefetchThemeStream(anime: Anime, type: String) {
        val key = cacheKey(anime, type)
        if (getCached(key) != null) return
        if (!inFlightPrefetch.add(key)) return

        thread {
            try {
                val (stream, _) = extractBlocking(anime, type)
                if (stream != null) {
                    streamCache[key] = CachedEntry(System.currentTimeMillis(), stream)
                }
            } finally {
                inFlightPrefetch.remove(key)
            }
        }
    }

    fun fetchThemeStream(anime: Anime, type: String, callback: (ExtractedStream?, String?) -> Unit) {
        val key = cacheKey(anime, type)
        getCached(key)?.let { cached ->
            postMain { callback(cached, null) }
            return
        }

        thread {
            val (stream, err) = extractBlocking(anime, type)
            if (stream != null) {
                streamCache[key] = CachedEntry(System.currentTimeMillis(), stream)
            }
            postMain { callback(stream, err) }
        }
    }

    private fun extractBlocking(anime: Anime, type: String): Pair<ExtractedStream?, String?> {
        return try {
            ensureInit()
            val yt = ServiceList.YouTube
            val suffix = if (type.equals("ED", ignoreCase = true)) "ending" else "opening"
            val query = "${anime.title} anime $suffix creditless"

            val searchHandler = yt.searchQHFactory.fromQuery(query, listOf("videos"), "")
            val searchInfo = SearchInfo.getInfo(yt, searchHandler)

            val videos = searchInfo.relatedItems.filterIsInstance<StreamInfoItem>()
            val pick = videos.firstOrNull { it.duration in 45..360 } ?: videos.firstOrNull()
                ?: return null to "NO YOUTUBE MATCH FOR: $query"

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

            if (result != null) result to null
            else null to "NO PLAYABLE STREAM FOUND FOR THIS VIDEO"
        } catch (e: Exception) {
            null to "EXTRACTOR ERR: ${e.javaClass.simpleName} - ${e.message?.take(140)}"
        }
    }

    private fun postMain(block: () -> Unit) {
        Handler(Looper.getMainLooper()).post(block)
    }
}
