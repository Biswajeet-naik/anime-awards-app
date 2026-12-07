package com.biswajeet.animeawards

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

object AnimeThemesApi {

    fun fetchVideoUrl(anime: Anime, type: String, callback: (String?, String?) -> Unit) {
        thread {
            try {
                // PHASE 1: Try strict AniList ID mapping
                var urlStr = "https://api.animethemes.moe/anime?include=animethemes.animethemeentries.videos&filter[has]=resources&filter[site]=AniList&filter[external_id]=${anime.id}"
                var result = attemptFetch(urlStr, type)
                
                // PHASE 2: If ID fails (and we aren't IP blocked), fallback to a fuzzy title search
                if (result.first == null && result.second != "403") {
                    val shortTitle = anime.title.split(Regex("\\s|:")).take(2).joinToString(" ").replace(Regex("[^a-zA-Z0-9 ]"), "").trim()
                    val encoded = URLEncoder.encode(shortTitle, "UTF-8")
                    urlStr = "https://api.animethemes.moe/anime?q=$encoded&include=animethemes.animethemeentries.videos"
                    result = attemptFetch(urlStr, type)
                }

                Handler(Looper.getMainLooper()).post {
                    if (result.first != null) {
                        callback(result.first, null)
                    } else {
                        val err = if (result.second == "403") "ERR: CLOUDFLARE BLOCKED (403)" else "ERR: NO ARCHIVE ENTRY"
                        callback(null, err)
                    }
                }
            } catch (e: Exception) {
                Handler(Looper.getMainLooper()).post { callback(null, "ERR: NETWORK TIMEOUT") }
            }
        }
    }

    private fun attemptFetch(urlStr: String, type: String): Pair<String?, String> {
        try {
            val url = URL(urlStr)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "application/json")
            // SPOOF BROWSER TO BYPASS CLOUDFLARE 403 FORBIDDEN
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
            conn.connectTimeout = 8000
            conn.readTimeout = 8000

            val code = conn.responseCode
            if (code == 403) return Pair(null, "403")
            if (code != 200) return Pair(null, code.toString())

            val response = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(response)
            val animeArray = json.optJSONArray("anime")

            if (animeArray != null && animeArray.length() > 0) {
                for (a in 0 until animeArray.length()) {
                    val animeObj = animeArray.getJSONObject(a)
                    val themes = animeObj.optJSONArray("animethemes")
                    if (themes != null) {
                        for (i in 0 until themes.length()) {
                            val theme = themes.getJSONObject(i)
                            if (theme.optString("type").startsWith(type)) {
                                val entries = theme.optJSONArray("animethemeentries")
                                if (entries != null && entries.length() > 0) {
                                    val videos = entries.getJSONObject(0).optJSONArray("videos")
                                    if (videos != null && videos.length() > 0) {
                                        val vid = videos.getJSONObject(0)
                                        var link = vid.optString("link", "")
                                        // If API omits direct link, manually construct the v.animethemes CDN route
                                        if (link.isEmpty() || link == "null") {
                                            val basename = vid.optString("basename", "")
                                            if (basename.isNotEmpty()) {
                                                link = "https://v.animethemes.moe/$basename"
                                            }
                                        }
                                        if (link.isNotEmpty()) return Pair(link, "200")
                                    }
                                }
                            }
                        }
                    }
                }
            }
            return Pair(null, "NO_DATA")
        } catch (e: Exception) {
            return Pair(null, "EXCEPTION")
        }
    }
}
