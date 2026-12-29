package com.biswajeet.animeawards

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

// One award category. If genre is set, it fills itself from that AniList genre.
// If genre is null, you nominate by hand.
data class Category(val name: String, val genre: String? = null)

object Storage {

    // To add a category, add one line here. To remove one, delete its line.
    val ALL_CATEGORIES = listOf(
        Category("Best Opening"),
        Category("Best Ending"),
        Category("Best Character"),
        Category("Best Soundtrack"),
        Category("Best Animation"),
        Category("Best Romance", "Romance"),
        Category("Best Action", "Action"),
        Category("Best Fantasy", "Fantasy"),
        Category("Best Comedy", "Comedy"),
        Category("Best Drama", "Drama"),
        Category("Best Sci-Fi", "Sci-Fi"),
        Category("Best Slice of Life", "Slice of Life"),
        Category("Most Underrated"),
        Category("Biggest Disappointment"),
        Category("Anime of the Year")
    )

    val CATEGORIES: List<String> = ALL_CATEGORIES.map { it.name }

    // Categories that fill themselves from the anime's genres.
    val GENRE_CATEGORIES: Map<String, String> =
        ALL_CATEGORIES.mapNotNull { c -> c.genre?.let { c.name to it } }.toMap()

    // Picks you made before years existed are treated as this year's.
    private const val LEGACY_YEAR = 2026

    // In-memory caches so UI screens never re-parse JSON repeatedly on the main thread.
    @Volatile private var cachedAnime: List<Anime>? = null
    @Volatile private var cachedYears: Map<Int, Int>? = null
    private val cachedAnimeByYear = mutableMapOf<Int, List<Anime>>()
    private val cachedYearIds = mutableMapOf<Int, Set<Int>>()
    private val cachedNominees = mutableMapOf<String, List<Int>>()
    private val cachedWinners = mutableMapOf<String, Int>()

    fun currentYear(): Int = Calendar.getInstance().get(Calendar.YEAR)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("anime_prefs", Context.MODE_PRIVATE)

    @Synchronized
    private fun invalidateDerivedCaches() {
        cachedAnimeByYear.clear()
        cachedYearIds.clear()
        cachedNominees.clear()
        cachedWinners.clear()
    }

    // ---------- Anime list ----------

    @Synchronized
    fun getAnime(context: Context): List<Anime> {
        cachedAnime?.let { return it }
        val json = prefs(context).getString("anime_v2", null) ?: return emptyList<Anime>().also { cachedAnime = it }
        val array = JSONArray(json)
        val list = ArrayList<Anime>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val genresArray = obj.getJSONArray("genres")
            val genres = ArrayList<String>(genresArray.length())
            for (g in 0 until genresArray.length()) {
                genres.add(genresArray.getString(g))
            }
            list.add(
                Anime(
                    obj.getInt("id"),
                    obj.getString("title"),
                    genres,
                    obj.getString("cover")
                )
            )
        }
        cachedAnime = list
        return list
    }

    @Synchronized
    fun saveAnime(context: Context, list: List<Anime>) {
        val copy = list.toList()
        cachedAnime = copy
        invalidateDerivedCaches()
        val array = JSONArray()
        copy.forEach { anime ->
            val obj = JSONObject()
            obj.put("id", anime.id)
            obj.put("title", anime.title)
            obj.put("genres", JSONArray(anime.genres))
            obj.put("cover", anime.coverUrl)
            array.put(obj)
        }
        prefs(context).edit().putString("anime_v2", array.toString()).apply()
    }

    // Returns false if this anime is already in the list.
    @Synchronized
    fun addAnime(context: Context, anime: Anime): Boolean {
        val list = getAnime(context).toMutableList()
        if (list.any { it.id == anime.id }) return false
        list.add(anime)
        saveAnime(context, list)
        return true
    }

    // ---------- Release years (AniList id -> year the anime came out) ----------

    @Synchronized
    fun getYears(context: Context): Map<Int, Int> {
        cachedYears?.let { return it }
        val json = prefs(context).getString("release_years", null) ?: return emptyMap<Int, Int>().also { cachedYears = it }
        val obj = JSONObject(json)
        val map = HashMap<Int, Int>(obj.length())
        obj.keys().forEach { key -> map[key.toInt()] = obj.getInt(key) }
        cachedYears = map
        return map
    }

    @Synchronized
    fun saveYears(context: Context, map: Map<Int, Int>) {
        val copy = HashMap(map)
        cachedYears = copy
        invalidateDerivedCaches()
        val obj = JSONObject()
        copy.forEach { (id, year) -> obj.put(id.toString(), year) }
        prefs(context).edit().putString("release_years", obj.toString()).apply()
    }

    // Only the anime that came out in the given year.
    @Synchronized
    fun getAnimeForYear(context: Context, year: Int): List<Anime> {
        cachedAnimeByYear[year]?.let { return it }
        val years = getYears(context)
        val filtered = getAnime(context).filter { years[it.id] == year }
        cachedAnimeByYear[year] = filtered
        cachedYearIds[year] = filtered.mapTo(HashSet(filtered.size)) { it.id }
        return filtered
    }

    @Synchronized
    private fun getAnimeIdsForYear(context: Context, year: Int): Set<Int> {
        cachedYearIds[year]?.let { return it }
        getAnimeForYear(context, year)
        return cachedYearIds[year] ?: emptySet()
    }

    // Years shown in the switcher (newest first). Always includes this year.
    @Synchronized
    fun yearsAvailable(context: Context): List<Int> {
        val inList = getAnime(context).mapTo(HashSet()) { it.id }
        val years = getYears(context).filterKeys { it in inList }.values.filter { it > 0 }
        return (years + currentYear()).distinct().sortedDescending()
    }

    // ---------- Nominees and winners (saved per year) ----------

    private fun nomineesKey(category: String, year: Int) =
        if (year == LEGACY_YEAR) "nominees2_$category" else "nominees3_${year}_$category"

    private fun winnerKey(category: String, year: Int) =
        if (year == LEGACY_YEAR) "winner2_$category" else "winner3_${year}_$category"

    @Synchronized
    fun getNominees(context: Context, category: String, year: Int = currentYear()): List<Int> {
        val key = nomineesKey(category, year)
        cachedNominees[key]?.let { return it }
        val validIds = getAnimeIdsForYear(context, year)
        val json = prefs(context).getString(key, null) ?: return emptyList<Int>().also { cachedNominees[key] = it }
        val array = JSONArray(json)
        val ids = ArrayList<Int>(array.length())
        for (i in 0 until array.length()) {
            val id = array.getInt(i)
            if (id in validIds) ids.add(id)
        }
        cachedNominees[key] = ids
        return ids
    }

    @Synchronized
    fun saveNominees(context: Context, category: String, ids: List<Int>, year: Int = currentYear()) {
        val key = nomineesKey(category, year)
        val copy = ids.toList()
        cachedNominees[key] = copy
        val array = JSONArray()
        copy.forEach { array.put(it) }
        prefs(context).edit().putString(key, array.toString()).apply()
    }

    @Synchronized
    fun getWinner(context: Context, category: String, year: Int = currentYear()): Anime? {
        val key = winnerKey(category, year)
        val id = cachedWinners[key] ?: prefs(context).getInt(key, -1).also { cachedWinners[key] = it }
        if (id == -1) return null
        return getAnimeForYear(context, year).firstOrNull { it.id == id }
    }

    @Synchronized
    fun setWinner(context: Context, category: String, id: Int?, year: Int = currentYear()) {
        val key = winnerKey(category, year)
        val editor = prefs(context).edit()
        if (id == null) {
            cachedWinners[key] = -1
            editor.remove(key)
        } else {
            cachedWinners[key] = id
            editor.putInt(key, id)
        }
        editor.apply()
    }
}
