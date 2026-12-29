package com.biswajeet.animeawards

import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ImportResult(
    val anime: List<Anime>,
    val notes: List<String>
)

object AniListImport {

    private const val API_URL = "https://graphql.anilist.co"

    private const val QUERY =
        "query (\$userName: String) { " +
            "MediaListCollection(userName: \$userName, type: ANIME, status: COMPLETED) { " +
                "lists { " +
                    "entries { " +
                        "completedAt { year } " +
                        "media { id title { romaji english } genres coverImage { large } } " +
                    "} " +
                "} " +
            "} " +
        "}"

    fun importUser(
        username: String,
        year: Int?,
        onProgress: (String) -> Unit,
        onDone: (ImportResult?, String?) -> Unit
    ) {
        val main = Handler(Looper.getMainLooper())
        Thread {
            var result: ImportResult? = null
            var error: String? = null
            try {
                main.post { onProgress("Fetching $username from AniList...") }

                val body = JSONObject()
                    .put("query", QUERY)
                    .put("variables", JSONObject().put("userName", username))
                    .toString()

                val connection = URL(API_URL).openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                connection.setRequestProperty("Content-Type", "application/json")
                connection.setRequestProperty("Accept", "application/json")
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toByteArray()) }

                val code = connection.responseCode
                if (code != 200) {
                    connection.disconnect()
                    error = when (code) {
                        404 -> "AniList user \"$username\" wasn't found (or profile is private)."
                        429 -> "AniList rate limit hit. Wait a minute and try again."
                        else -> "AniList returned error $code. Try again in a moment."
                    }
                } else {
                    val response = connection.inputStream.bufferedReader().use { it.readText() }
                    connection.disconnect()
                    result = parseResponse(response, year)
                }
            } catch (e: Exception) {
                error = "Import failed: ${e.message ?: e.javaClass.simpleName}"
            }

            main.post { onDone(result, error) }
        }.start()
    }

    private fun readString(obj: JSONObject, key: String): String {
        return if (obj.isNull(key)) "" else obj.getString(key)
    }

    private fun parseResponse(json: String, targetYear: Int?): ImportResult {
        val root = JSONObject(json)
        val collection = root
            .getJSONObject("data")
            .optJSONObject("MediaListCollection")
            ?: throw IllegalStateException("No completed list returned for that user.")

        val lists = collection.optJSONArray("lists")
        val seenIds = LinkedHashMap<Int, Anime>()
        var totalCompleted = 0
        var missingDateCount = 0

        if (lists != null) {
            for (l in 0 until lists.length()) {
                val entries = lists.getJSONObject(l).optJSONArray("entries") ?: continue
                for (i in 0 until entries.length()) {
                    val entry = entries.getJSONObject(i)
                    val media = entry.optJSONObject("media") ?: continue
                    val id = media.getInt("id")
                    if (seenIds.containsKey(id)) continue

                    totalCompleted++

                    if (targetYear != null) {
                        val completedAt = entry.optJSONObject("completedAt")
                        val finishedYear = if (completedAt != null && !completedAt.isNull("year")) {
                            completedAt.getInt("year")
                        } else {
                            null
                        }
                        if (finishedYear == null) {
                            missingDateCount++
                            continue
                        }
                        if (finishedYear != targetYear) continue
                    }

                    val titleObj = media.getJSONObject("title")
                    val english = readString(titleObj, "english")
                    val romaji = readString(titleObj, "romaji")
                    val title = if (english.isNotBlank()) english else romaji

                    val genresArray = media.optJSONArray("genres")
                    val genres = mutableListOf<String>()
                    if (genresArray != null) {
                        for (g in 0 until genresArray.length()) {
                            genres.add(genresArray.getString(g))
                        }
                    }

                    val cover = if (media.isNull("coverImage")) {
                        ""
                    } else {
                        readString(media.getJSONObject("coverImage"), "large")
                    }

                    seenIds[id] = Anime(id, title, genres, cover)
                }
            }
        }

        val notes = mutableListOf<String>()
        if (totalCompleted == 0) {
            throw IllegalStateException("No Completed anime found on that AniList profile.")
        }
        if (targetYear != null && seenIds.isEmpty()) {
            val extra = if (missingDateCount > 0) {
                " ($missingDateCount completed entries have no finish date set on AniList.)"
            } else ""
            throw IllegalStateException("No anime finished in $targetYear found.$extra")
        }
        if (targetYear != null && missingDateCount > 0) {
            notes.add("$missingDateCount completed anime had no finish date on AniList (skipped).")
        }

        return ImportResult(seenIds.values.toList(), notes)
    }
}
