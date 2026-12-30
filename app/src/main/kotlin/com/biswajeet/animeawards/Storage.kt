package com.biswajeet.animeawards

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// One award category. If genre is set, it fills itself from that AniList genre.
// If genre is null, you nominate by hand.
data class Category(val name: String, val genre: String? = null)

data class BackupSummary(
    val animeCount: Int,
    val yearCount: Int,
    val winnerCount: Int
)

data class ParsedBackup(
    val summary: BackupSummary,
    val anime: List<Anime>,
    val releaseYears: Map<Int, Int>,
    val nomineesByYear: Map<Int, Map<String, List<Int>>>,
    val winnersByYear: Map<Int, Map<String, Int>>,
    val awardNotesByYear: Map<Int, Map<String, Map<Int, String>>> = emptyMap(),
    val categories: List<Category>? = null
)

object Storage {

    val DEFAULT_CATEGORIES = listOf(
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

    val AVAILABLE_GENRES = listOf(
        "Action",
        "Adventure",
        "Comedy",
        "Drama",
        "Fantasy",
        "Horror",
        "Mecha",
        "Music",
        "Mystery",
        "Psychological",
        "Romance",
        "Sci-Fi",
        "Slice of Life",
        "Sports",
        "Supernatural",
        "Thriller"
    )

    // Kept for compatibility with any static references.
    val ALL_CATEGORIES: List<Category> = DEFAULT_CATEGORIES
    val CATEGORIES: List<String> = DEFAULT_CATEGORIES.map { it.name }
    val GENRE_CATEGORIES: Map<String, String> =
        DEFAULT_CATEGORIES.mapNotNull { c -> c.genre?.let { c.name to it } }.toMap()

    // Picks you made before years existed are treated as this year's.
    private const val LEGACY_YEAR = 2026
    private const val KEY_CUSTOM_CATEGORIES = "custom_categories_v1"

    // In-memory caches so UI screens never re-parse JSON repeatedly on the main thread.
    @Volatile private var cachedAnime: List<Anime>? = null
    @Volatile private var cachedYears: Map<Int, Int>? = null
    @Volatile private var cachedCategories: List<Category>? = null
    private val cachedAnimeByYear = mutableMapOf<Int, List<Anime>>()
    private val cachedYearIds = mutableMapOf<Int, Set<Int>>()
    private val cachedNominees = mutableMapOf<String, List<Int>>()
    private val cachedWinners = mutableMapOf<String, Int>()
    private val cachedAwardNotes = mutableMapOf<String, Map<Int, String>>()

    fun currentYear(): Int = Calendar.getInstance().get(Calendar.YEAR)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("anime_prefs", Context.MODE_PRIVATE)

    @Synchronized
    private fun invalidateDerivedCaches() {
        cachedAnimeByYear.clear()
        cachedYearIds.clear()
        cachedNominees.clear()
        cachedWinners.clear()
        cachedAwardNotes.clear()
    }

    // ---------- Custom award categories ----------

    @Synchronized
    fun getCategories(context: Context): List<Category> {
        cachedCategories?.let { return it }
        val json = prefs(context).getString(KEY_CUSTOM_CATEGORIES, null)
            ?: return DEFAULT_CATEGORIES.also { cachedCategories = it }
        return try {
            val arr = JSONArray(json)
            val list = ArrayList<Category>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                val genre = if (obj.has("genre") && !obj.isNull("genre")) {
                    obj.optString("genre", "").trim().ifBlank { null }
                } else {
                    null
                }
                list.add(Category(name, genre))
            }
            val result = if (list.isEmpty()) DEFAULT_CATEGORIES else list
            cachedCategories = result
            result
        } catch (_: Exception) {
            DEFAULT_CATEGORIES.also { cachedCategories = it }
        }
    }

    @Synchronized
    fun saveCategories(context: Context, list: List<Category>) {
        val copy = list.toList()
        cachedCategories = copy
        val arr = JSONArray()
        copy.forEach { c ->
            val obj = JSONObject().put("name", c.name)
            if (!c.genre.isNullOrBlank()) obj.put("genre", c.genre)
            arr.put(obj)
        }
        prefs(context).edit().putString(KEY_CUSTOM_CATEGORIES, arr.toString()).apply()
    }

    @Synchronized
    fun addCategory(context: Context, name: String, genre: String?): Boolean {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return false
        val current = getCategories(context).toMutableList()
        if (current.any { it.name.equals(cleanName, ignoreCase = true) }) return false
        current.add(Category(cleanName, genre?.trim()?.ifBlank { null }))
        saveCategories(context, current)
        return true
    }

    @Synchronized
    fun removeCategory(context: Context, name: String) {
        val current = getCategories(context).filterNot { it.name == name }
        if (current.isEmpty()) return
        saveCategories(context, current)
    }

    @Synchronized
    fun resetDefaultCategories(context: Context) {
        cachedCategories = DEFAULT_CATEGORIES
        prefs(context).edit().remove(KEY_CUSTOM_CATEGORIES).apply()
    }

    @Synchronized
    fun getGenreForCategory(context: Context, categoryName: String): String? {
        return getCategories(context).firstOrNull { it.name == categoryName }?.genre
    }

    private fun encodeAnime(anime: Anime): JSONObject {
        val obj = JSONObject()
        obj.put("id", anime.id)
        obj.put("title", anime.title)
        obj.put("genres", JSONArray(anime.genres))
        obj.put("cover", anime.coverUrl)
        anime.score?.let { s ->
            val clamped = (s * 10.0).roundToInt().coerceIn(0, 100) / 10.0
            obj.put("score", clamped)
        }
        anime.note?.trim()?.takeIf { it.isNotEmpty() }?.let { n ->
            obj.put("note", n)
        }
        return obj
    }

    private fun decodeAnime(obj: JSONObject): Anime {
        val genresArray = obj.optJSONArray("genres") ?: JSONArray()
        val genres = ArrayList<String>(genresArray.length())
        for (g in 0 until genresArray.length()) {
            genres.add(genresArray.getString(g))
        }
        val score = if (obj.has("score") && !obj.isNull("score")) {
            (obj.getDouble("score") * 10.0).roundToInt().coerceIn(0, 100) / 10.0
        } else {
            null
        }
        val note = if (obj.has("note") && !obj.isNull("note")) {
            obj.optString("note", "").trim().ifBlank { null }
        } else {
            null
        }
        return Anime(
            id = obj.getInt("id"),
            title = obj.getString("title"),
            genres = genres,
            coverUrl = obj.optString("cover", ""),
            score = score,
            note = note
        )
    }

    // ---------- Anime list ----------

    @Synchronized
    fun getAnime(context: Context): List<Anime> {
        cachedAnime?.let { return it }
        val json = prefs(context).getString("anime_v2", null) ?: return emptyList<Anime>().also { cachedAnime = it }
        val array = JSONArray(json)
        val list = ArrayList<Anime>(array.length())
        for (i in 0 until array.length()) {
            list.add(decodeAnime(array.getJSONObject(i)))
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
        copy.forEach { array.put(encodeAnime(it)) }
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

    @Synchronized
    fun updateAnimeReview(context: Context, animeId: Int, score: Double?, note: String?) {
        val cleanScore = score?.let { (it * 10.0).roundToInt().coerceIn(0, 100) / 10.0 }
        val cleanNote = note?.trim()?.ifBlank { null }
        val updated = getAnime(context).map { a ->
            if (a.id == animeId) a.copy(score = cleanScore, note = cleanNote) else a
        }
        saveAnime(context, updated)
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

    // ---------- Nominees, winners, and category notes (saved per year) ----------

    private fun nomineesKey(category: String, year: Int) =
        if (year == LEGACY_YEAR) "nominees2_$category" else "nominees3_${year}_$category"

    private fun winnerKey(category: String, year: Int) =
        if (year == LEGACY_YEAR) "winner2_$category" else "winner3_${year}_$category"

    private fun awardNotesKey(category: String, year: Int) =
        "award_notes_${year}_$category"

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

    @Synchronized
    fun getAwardNotes(context: Context, category: String, year: Int = currentYear()): Map<Int, String> {
        val key = awardNotesKey(category, year)
        cachedAwardNotes[key]?.let { return it }
        val raw = prefs(context).getString(key, null)
            ?: return emptyMap<Int, String>().also { cachedAwardNotes[key] = it }
        val parsed = parseNoteMap(raw)
        cachedAwardNotes[key] = parsed
        return parsed
    }

    @Synchronized
    fun getAwardNote(context: Context, category: String, animeId: Int, year: Int = currentYear()): String? {
        return getAwardNotes(context, category, year)[animeId]
    }

    @Synchronized
    fun setAwardNote(context: Context, category: String, animeId: Int, note: String?, year: Int = currentYear()) {
        val key = awardNotesKey(category, year)
        val current = getAwardNotes(context, category, year).toMutableMap()
        val clean = note?.trim()?.ifBlank { null }
        if (clean == null) {
            current.remove(animeId)
        } else {
            current[animeId] = clean
        }
        cachedAwardNotes[key] = current.toMap()
        val editor = prefs(context).edit()
        if (current.isEmpty()) {
            editor.remove(key)
        } else {
            val obj = JSONObject()
            current.forEach { (id, text) -> obj.put(id.toString(), text) }
            editor.putString(key, obj.toString())
        }
        editor.apply()
    }

    // ---------- Portable Local JSON Vault (Backup & Restore) ----------

    @Synchronized
    fun exportBackupJson(context: Context): Pair<String, BackupSummary> {
        val animeList = getAnime(context)
        val yearsMap = getYears(context)
        val activeCategories = getCategories(context)
        val allPrefs = prefs(context).all

        val nomineesByYear = linkedMapOf<Int, MutableMap<String, List<Int>>>()
        val winnersByYear = linkedMapOf<Int, MutableMap<String, Int>>()
        val awardNotesByYear = linkedMapOf<Int, MutableMap<String, Map<Int, String>>>()

        for ((key, value) in allPrefs) {
            when {
                key.startsWith("nominees2_") && value is String -> {
                    val cat = key.removePrefix("nominees2_")
                    val ids = parseIntArray(value)
                    if (ids.isNotEmpty()) {
                        nomineesByYear.getOrPut(LEGACY_YEAR) { linkedMapOf() }[cat] = ids
                    }
                }
                key.startsWith("nominees3_") && value is String -> {
                    val rest = key.removePrefix("nominees3_")
                    val sep = rest.indexOf('_')
                    if (sep > 0) {
                        val year = rest.substring(0, sep).toIntOrNull()
                        val cat = rest.substring(sep + 1)
                        val ids = parseIntArray(value)
                        if (year != null && ids.isNotEmpty()) {
                            nomineesByYear.getOrPut(year) { linkedMapOf() }[cat] = ids
                        }
                    }
                }
                key.startsWith("winner2_") && value is Int && value != -1 -> {
                    val cat = key.removePrefix("winner2_")
                    winnersByYear.getOrPut(LEGACY_YEAR) { linkedMapOf() }[cat] = value
                }
                key.startsWith("winner3_") && value is Int && value != -1 -> {
                    val rest = key.removePrefix("winner3_")
                    val sep = rest.indexOf('_')
                    if (sep > 0) {
                        val year = rest.substring(0, sep).toIntOrNull()
                        val cat = rest.substring(sep + 1)
                        if (year != null) {
                            winnersByYear.getOrPut(year) { linkedMapOf() }[cat] = value
                        }
                    }
                }
                key.startsWith("award_notes_") && value is String -> {
                    val rest = key.removePrefix("award_notes_")
                    val sep = rest.indexOf('_')
                    if (sep > 0) {
                        val year = rest.substring(0, sep).toIntOrNull()
                        val cat = rest.substring(sep + 1)
                        val noteMap = parseNoteMap(value)
                        if (year != null && noteMap.isNotEmpty()) {
                            awardNotesByYear.getOrPut(year) { linkedMapOf() }[cat] = noteMap
                        }
                    }
                }
            }
        }

        val root = JSONObject()
        root.put("app", "SLATE")
        root.put("schemaVersion", 4)
        root.put(
            "exportedAt",
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date())
        )

        val animeArr = JSONArray()
        animeList.forEach { animeArr.put(encodeAnime(it)) }
        root.put("anime", animeArr)

        val yearsObj = JSONObject()
        yearsMap.forEach { (id, yr) -> yearsObj.put(id.toString(), yr) }
        root.put("releaseYears", yearsObj)

        val catArr = JSONArray()
        activeCategories.forEach { c ->
            val obj = JSONObject().put("name", c.name)
            if (!c.genre.isNullOrBlank()) obj.put("genre", c.genre)
            catArr.put(obj)
        }
        root.put("categories", catArr)

        val nomObj = JSONObject()
        nomineesByYear.forEach { (year, cats) ->
            val catObj = JSONObject()
            cats.forEach { (cat, ids) ->
                val arr = JSONArray()
                ids.forEach { arr.put(it) }
                catObj.put(cat, arr)
            }
            nomObj.put(year.toString(), catObj)
        }
        root.put("nominees", nomObj)

        val winObj = JSONObject()
        var winnerCount = 0
        winnersByYear.forEach { (year, cats) ->
            val catObj = JSONObject()
            cats.forEach { (cat, id) ->
                catObj.put(cat, id)
                winnerCount++
            }
            winObj.put(year.toString(), catObj)
        }
        root.put("winners", winObj)

        val notesObj = JSONObject()
        awardNotesByYear.forEach { (year, cats) ->
            val catObj = JSONObject()
            cats.forEach { (cat, noteMap) ->
                val animeNotesObj = JSONObject()
                noteMap.forEach { (id, text) -> animeNotesObj.put(id.toString(), text) }
                catObj.put(cat, animeNotesObj)
            }
            notesObj.put(year.toString(), catObj)
        }
        root.put("awardNotes", notesObj)

        val distinctYears = buildSet {
            yearsMap.values.filter { it > 0 }.forEach { add(it) }
            addAll(nomineesByYear.keys)
            addAll(winnersByYear.keys)
            addAll(awardNotesByYear.keys)
        }

        val summary = BackupSummary(
            animeCount = animeList.size,
            yearCount = distinctYears.size,
            winnerCount = winnerCount
        )
        return root.toString(2) to summary
    }

    fun parseBackup(rawJson: String): ParsedBackup {
        val root = JSONObject(rawJson)
        if (!root.has("anime")) {
            throw IllegalArgumentException("Missing anime list")
        }

        val animeArr = root.getJSONArray("anime")
        val animeList = ArrayList<Anime>(animeArr.length())
        for (i in 0 until animeArr.length()) {
            animeList.add(decodeAnime(animeArr.getJSONObject(i)))
        }

        val yearsMap = HashMap<Int, Int>()
        root.optJSONObject("releaseYears")?.let { yObj ->
            yObj.keys().forEach { k ->
                val id = k.toIntOrNull()
                if (id != null) yearsMap[id] = yObj.getInt(k)
            }
        }

        val parsedCategories: List<Category>? = root.optJSONArray("categories")?.let { arr ->
            val list = ArrayList<Category>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) continue
                val genre = if (obj.has("genre") && !obj.isNull("genre")) {
                    obj.optString("genre", "").trim().ifBlank { null }
                } else {
                    null
                }
                list.add(Category(name, genre))
            }
            list.ifEmpty { null }
        }

        val nomineesByYear = linkedMapOf<Int, Map<String, List<Int>>>()
        root.optJSONObject("nominees")?.let { nObj ->
            nObj.keys().forEach { yKey ->
                val year = yKey.toIntOrNull() ?: return@forEach
                val catsObj = nObj.optJSONObject(yKey) ?: return@forEach
                val catMap = linkedMapOf<String, List<Int>>()
                catsObj.keys().forEach { cat ->
                    val arr = catsObj.optJSONArray(cat) ?: return@forEach
                    val ids = ArrayList<Int>(arr.length())
                    for (i in 0 until arr.length()) ids.add(arr.getInt(i))
                    if (ids.isNotEmpty()) catMap[cat] = ids
                }
                if (catMap.isNotEmpty()) nomineesByYear[year] = catMap
            }
        }

        val winnersByYear = linkedMapOf<Int, Map<String, Int>>()
        var winnerCount = 0
        root.optJSONObject("winners")?.let { wObj ->
            wObj.keys().forEach { yKey ->
                val year = yKey.toIntOrNull() ?: return@forEach
                val catsObj = wObj.optJSONObject(yKey) ?: return@forEach
                val catMap = linkedMapOf<String, Int>()
                catsObj.keys().forEach { cat ->
                    val id = catsObj.getInt(cat)
                    if (id != -1) {
                        catMap[cat] = id
                        winnerCount++
                    }
                }
                if (catMap.isNotEmpty()) winnersByYear[year] = catMap
            }
        }

        val awardNotesByYear = linkedMapOf<Int, Map<String, Map<Int, String>>>()
        root.optJSONObject("awardNotes")?.let { anObj ->
            anObj.keys().forEach { yKey ->
                val year = yKey.toIntOrNull() ?: return@forEach
                val catsObj = anObj.optJSONObject(yKey) ?: return@forEach
                val catMap = linkedMapOf<String, Map<Int, String>>()
                catsObj.keys().forEach { cat ->
                    val animeNotesObj = catsObj.optJSONObject(cat) ?: return@forEach
                    val map = linkedMapOf<Int, String>()
                    animeNotesObj.keys().forEach { idKey ->
                        val id = idKey.toIntOrNull() ?: return@forEach
                        val text = animeNotesObj.optString(idKey, "").trim()
                        if (text.isNotEmpty()) map[id] = text
                    }
                    if (map.isNotEmpty()) catMap[cat] = map
                }
                if (catMap.isNotEmpty()) awardNotesByYear[year] = catMap
            }
        }

        val distinctYears = buildSet {
            yearsMap.values.filter { it > 0 }.forEach { add(it) }
            addAll(nomineesByYear.keys)
            addAll(winnersByYear.keys)
            addAll(awardNotesByYear.keys)
        }

        return ParsedBackup(
            summary = BackupSummary(
                animeCount = animeList.size,
                yearCount = distinctYears.size,
                winnerCount = winnerCount
            ),
            anime = animeList,
            releaseYears = yearsMap,
            nomineesByYear = nomineesByYear,
            winnersByYear = winnersByYear,
            awardNotesByYear = awardNotesByYear,
            categories = parsedCategories
        )
    }

    @Synchronized
    fun restoreBackup(context: Context, backup: ParsedBackup) {
        val editor = prefs(context).edit().clear()

        val animeArr = JSONArray()
        backup.anime.forEach { animeArr.put(encodeAnime(it)) }
        editor.putString("anime_v2", animeArr.toString())

        val yearsObj = JSONObject()
        backup.releaseYears.forEach { (id, yr) -> yearsObj.put(id.toString(), yr) }
        editor.putString("release_years", yearsObj.toString())

        backup.categories?.let { cats ->
            val catArr = JSONArray()
            cats.forEach { c ->
                val obj = JSONObject().put("name", c.name)
                if (!c.genre.isNullOrBlank()) obj.put("genre", c.genre)
                catArr.put(obj)
            }
            editor.putString(KEY_CUSTOM_CATEGORIES, catArr.toString())
        }

        backup.nomineesByYear.forEach { (year, cats) ->
            cats.forEach { (cat, ids) ->
                val arr = JSONArray()
                ids.forEach { arr.put(it) }
                editor.putString(nomineesKey(cat, year), arr.toString())
            }
        }

        backup.winnersByYear.forEach { (year, cats) ->
            cats.forEach { (cat, id) ->
                editor.putInt(winnerKey(cat, year), id)
            }
        }

        backup.awardNotesByYear.forEach { (year, cats) ->
            cats.forEach { (cat, noteMap) ->
                val obj = JSONObject()
                noteMap.forEach { (id, text) -> obj.put(id.toString(), text) }
                editor.putString(awardNotesKey(cat, year), obj.toString())
            }
        }

        editor.commit()

        cachedAnime = null
        cachedYears = null
        cachedCategories = null
        invalidateDerivedCaches()
        getAnime(context)
        getYears(context)
        getCategories(context)
    }

    private fun parseIntArray(json: String): List<Int> {
        return try {
            val arr = JSONArray(json)
            List(arr.length()) { arr.getInt(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseNoteMap(json: String): Map<Int, String> {
        return try {
            val obj = JSONObject(json)
            val map = linkedMapOf<Int, String>()
            obj.keys().forEach { k ->
                val id = k.toIntOrNull() ?: return@forEach
                val text = obj.optString(k, "").trim()
                if (text.isNotEmpty()) map[id] = text
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
