package com.biswajeet.animeawards

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

object AnimeThemesApi {

    fun fetchVideoUrl(title: String, type: String, callback: (String?) -> Unit) {
        thread {
            try {
                // Strip special characters that might confuse the search, but keep spaces
                val cleanTitle = title.replace(Regex("[^a-zA-Z0-9 ]"), "")
                val encodedTitle = URLEncoder.encode(cleanTitle, "UTF-8")
                
                // Use the flexible search query instead of the strict ID filter
                val urlStr = "https://api.animethemes.moe/anime" +
                        "?q=$encodedTitle" +
                        "&include=animethemes.animethemeentries.videos"
                
                val url = URL(urlStr)
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.setRequestProperty("Accept", "application/json")
                conn.connectTimeout = 5000
                conn.readTimeout = 5000

                if (conn.responseCode == 200) {
                    val response = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(response)
                    val animeArray = json.optJSONArray("anime")

                    var webmUrl: String? = null

                    // Loop through results to find the first one with the requested theme
                    if (animeArray != null && animeArray.length() > 0) {
                        for (a in 0 until animeArray.length()) {
                            val animeObj = animeArray.getJSONObject(a)
                            val themes = animeObj.optJSONArray("animethemes")

                            if (themes != null) {
                                for (i in 0 until themes.length()) {
                                    val theme = themes.getJSONObject(i)
                                    val themeType = theme.optString("type")

                                    if (themeType.startsWith(type)) {
                                        val entries = theme.optJSONArray("animethemeentries")
                                        if (entries != null && entries.length() > 0) {
                                            val videos = entries.getJSONObject(0).optJSONArray("videos")
                                            if (videos != null && videos.length() > 0) {
                                                webmUrl = videos.getJSONObject(0).optString("link")
                                                break
                                            }
                                        }
                                    }
                                }
                            }
                            if (webmUrl != null) break
                        }
                    }
                    Handler(Looper.getMainLooper()).post { callback(webmUrl) }
                } else {
                    Handler(Looper.getMainLooper()).post { callback(null) }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Handler(Looper.getMainLooper()).post { callback(null) }
            }
        }
    }
}
