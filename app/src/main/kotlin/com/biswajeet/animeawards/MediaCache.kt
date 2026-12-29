package com.biswajeet.animeawards

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

@OptIn(UnstableApi::class)
object MediaCache {
    private const val MAX_CACHE_BYTES = 150L * 1024L * 1024L // 150 MB LRU disk cache

    @Volatile
    private var cache: SimpleCache? = null

    fun get(context: Context): SimpleCache {
        return cache ?: synchronized(this) {
            cache ?: SimpleCache(
                File(context.applicationContext.cacheDir, "op_ed_cache"),
                LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES),
                StandaloneDatabaseProvider(context.applicationContext)
            ).also { cache = it }
        }
    }

    fun buildDataSourceFactory(context: Context): DataSource.Factory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

        val chunkedFactory = DataSource.Factory { ChunkedYouTubeDataSource(httpFactory.createDataSource()) }

        return CacheDataSource.Factory()
            .setCache(get(context))
            .setUpstreamDataSourceFactory(chunkedFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}

/**
 * Splits YouTube progressive/adaptive requests into 2 MB byte-range chunks
 * to defeat YouTube's single-connection ~90 KB/s server throttling.
 */
@OptIn(UnstableApi::class)
class ChunkedYouTubeDataSource(
    private val upstream: DataSource,
    private val chunkSize: Long = 2L * 1024L * 1024L
) : DataSource {

    private var baseSpec: DataSpec? = null
    private var currentPos: Long = 0L
    private var totalRemaining: Long = C.LENGTH_UNSET.toLong()
    private var chunkRemaining: Long = 0L

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        baseSpec = dataSpec
        currentPos = dataSpec.position
        val reqLen = dataSpec.length
        val firstLen = if (reqLen != C.LENGTH_UNSET.toLong()) minOf(reqLen, chunkSize) else chunkSize

        val firstSpec = dataSpec.buildUpon()
            .setPosition(currentPos)
            .setLength(firstLen)
            .build()

        val opened = upstream.open(firstSpec)
        val totalFileSize = parseTotalLength(upstream.responseHeaders)

        if (totalFileSize != null) {
            val avail = (totalFileSize - currentPos).coerceAtLeast(0L)
            totalRemaining = if (reqLen != C.LENGTH_UNSET.toLong()) minOf(reqLen, avail) else avail
            chunkRemaining = if (opened != C.LENGTH_UNSET.toLong()) opened else minOf(firstLen, totalRemaining)
            return totalRemaining
        }

        totalRemaining = opened
        chunkRemaining = opened
        return opened
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (totalRemaining == 0L) return C.RESULT_END_OF_INPUT

        if (chunkRemaining == 0L) {
            if (!openNextChunk()) return C.RESULT_END_OF_INPUT
        }

        var read = upstream.read(buffer, offset, length)
        if (read == C.RESULT_END_OF_INPUT) {
            if (totalRemaining != C.LENGTH_UNSET.toLong() && totalRemaining > 0L && openNextChunk()) {
                read = upstream.read(buffer, offset, length)
            }
            if (read == C.RESULT_END_OF_INPUT) return C.RESULT_END_OF_INPUT
        }

        currentPos += read
        if (totalRemaining != C.LENGTH_UNSET.toLong()) {
            totalRemaining = (totalRemaining - read).coerceAtLeast(0L)
        }
        if (chunkRemaining != C.LENGTH_UNSET.toLong()) {
            chunkRemaining = (chunkRemaining - read).coerceAtLeast(0L)
        }
        return read
    }

    private fun openNextChunk(): Boolean {
        val spec = baseSpec ?: return false
        upstream.close()
        val nextLen = if (totalRemaining != C.LENGTH_UNSET.toLong()) {
            minOf(totalRemaining, chunkSize)
        } else {
            chunkSize
        }
        if (nextLen <= 0L) return false

        val nextSpec = spec.buildUpon()
            .setPosition(currentPos)
            .setLength(nextLen)
            .build()

        val opened = upstream.open(nextSpec)
        chunkRemaining = if (opened != C.LENGTH_UNSET.toLong()) opened else nextLen
        return chunkRemaining > 0L || chunkRemaining == C.LENGTH_UNSET.toLong()
    }

    private fun parseTotalLength(headers: Map<String, List<String>>): Long? {
        val rangeHeader = headers.entries
            .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
            ?.value?.firstOrNull() ?: return null
        val slash = rangeHeader.indexOf('/')
        if (slash < 0 || slash + 1 >= rangeHeader.length) return null
        return rangeHeader.substring(slash + 1).trim().toLongOrNull()
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        baseSpec = null
        upstream.close()
    }
}
