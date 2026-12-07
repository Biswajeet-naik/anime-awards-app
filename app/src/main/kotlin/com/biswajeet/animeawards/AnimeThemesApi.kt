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
                // PHASE 1: Try strict database ID mapping
                var urlStr = "https://api.animethemes.moe/anime?include=animethemes.animethemeentries.videos&filter[has]=resources&filter[site]=AniList&filter[external_id]=${anime.id}"
                var result = attemptFetch(urlStr, type)
                
                // PHASE 2: If ID fails (length 0), fallback to fuzzy string search
                if (result.first == null && result.second.contains("Length: 0")) {
                    val shortTitle = anime.title.split(Regex("\\s|:")).take(2).joinToString(" ").replace(Regex("[^a-zA-Z0-9 ]"), "").trim()
                    val encoded = URLEncoder.encode(shortTitle, "UTF-8")
                    urlStr = "https://api.animethemes.moe/anime?q=$encoded&include=animethemes.animethemeentries.videos"
                    
                    val fallbackResult = attemptFetch(urlStr, type)
                    if (fallbackResult.first != null) {
                        result = fallbackResult
                    } else {
                        result = Pair(null, "ID Search: " + result.second + "\nTitle Search: " + fallbackResult.second)
                    }
                }

                Handler(Looper.getMainLooper()).post {
                    callback(result.first, result.second)
                }
            } catch (e: Exception) {
                Handler(Looper.getMainLooper()).post { callback(null, "CRITICAL EXC: ${e.message}") }
            }
        }
    }

    private fun attemptFetch(urlStr: String, type: String): Pair<String?, String> {
        try {
            val url = URL(urlStr)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("User-Agent", "AnimeAwardsApp/1.0")
            conn.connectTimeout = 8000
            conn.readTimeout = 8000

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() } ?: ""

            if (code != 200) {
                return Pair(null, "HTTP $code: ${response.take(50)}")
            }

            val json = JSONObject(response)
            val animeArray = json.optJSONArray("anime") ?: json.optJSONArray("data")
            
            if (animeArray == null) {
                val keys = mutableListOf<String>()
                json.keys().forEach { keys.add(it) }
                return Pair(null, "NO ARRAY FOUND. Root keys: ${keys.joinToString()}")
            }

            if (animeArray.length() > 0) {
                for (a in 0 until animeArray.length()) {
                    val animeObj = animeArray.getJSONObject(a)
                    val themes = animeObj.optJSONArray("animethemes") ?: animeObj.optJSONArray("anime_themes")
                    
                    if (themes != null) {
                        for (i in 0 until themes.length()) {
                            val theme = themes.getJSONObject(i)
                            val slug = theme.optString("slug", "").uppercase()
                            val themeType = theme.optString("type", "").uppercase()
                            
                            if (slug.startsWith(type) || themeType.startsWith(type)) {
                                val entries = theme.optJSONArray("animethemeentries") ?: theme.optJSONArray("anime_theme_entries")
                                if (entries != null && entries.length() > 0) {
                                    val videos = entries.getJSONObject(0).optJSONArray("videos")
                                    if (videos != null && videos.length() > 0) {
                                        val vid = videos.getJSONObject(0)
                                        var link = vid.optString("link", "")
                                        if (link.isEmpty() || link == "null") {
                                            val basename = vid.optString("basename", "")
                                            if (basename.isNotEmpty()) {
                                                link = "https://v.animethemes.moe/$basename"
                                            }
                                        }
                                        if (link.isNotEmpty()) return Pair(link, "200 OK")
                                    }
                                }
                            }
                        }
                    }
                }
                return Pair(null, "FOUND ANIME, BUT NO '$type' VIDEO DATA ATTACHED")
            }
            return Pair(null, "NO ANIME MATCHED (Length: 0)")
        } catch (e: Exception) {
            return Pair(null, "JSON/NET EXC: ${e.message?.take(40)}")
        }
    }
}
