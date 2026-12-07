package com.biswajeet.animeawards

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object AnimeThemesApi {

    /**
     * @param aniListId The exact AniList ID from your database.
     * @param type "OP" for Best Opening, "ED" for Best Ending.
     */
    fun fetchVideoUrl(aniListId: Int, type: String, callback: (String?) -> Unit) {
        thread {
            try {
                // Filter the AnimeThemes REST API directly by your AniList ID
                val urlStr = "https://api.animethemes.moe/anime" +
                        "?include=animethemes.animethemeentries.videos" +
                        "&filter[has]=resources" +
                        "&filter[site]=AniList" +
                        "&filter[external_id]=$aniListId"
                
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

                    if (animeArray != null && animeArray.length() > 0) {
                        val animeObj = animeArray.getJSONObject(0)
                        val themes = animeObj.optJSONArray("animethemes")

                        if (themes != null) {
                            for (i in 0 until themes.length()) {
                                val theme = themes.getJSONObject(i)
                                val themeType = theme.optString("type")

                                // Match OP (Opening) or ED (Ending)
                                if (themeType.startsWith(type)) {
                                    val entries = theme.optJSONArray("animethemeentries")
                                    if (entries != null && entries.length() > 0) {
                                        val videos = entries.getJSONObject(0).optJSONArray("videos")
                                        if (videos != null && videos.length() > 0) {
                                            // Grab the direct streaming link
                                            webmUrl = videos.getJSONObject(0).optString("link")
                                            break
                                        }
                                    }
                                }
                            }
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
