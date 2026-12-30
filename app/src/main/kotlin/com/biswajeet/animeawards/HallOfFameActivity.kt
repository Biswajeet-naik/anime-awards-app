package com.biswajeet.animeawards

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bumptech.glide.Glide
import java.util.Locale

class HallOfFameActivity : AppCompatActivity() {

    private data class SweepEntry(
        val anime: Anime,
        val wonCategories: List<String>,
        val nominations: Int
    )

    private lateinit var yearText: TextView
    private lateinit var prevButton: Button
    private lateinit var nextButton: Button
    private lateinit var statCrowned: TextView
    private lateinit var statUnique: TextView
    private lateinit var statTopSweep: TextView
    private lateinit var sweepHeading: TextView
    private lateinit var sweepCount: TextView
    private lateinit var sweepContainer: LinearLayout
    private lateinit var sweepEmpty: TextView
    private lateinit var aotyCount: TextView
    private lateinit var aotyContainer: LinearLayout

    private var year = Storage.currentYear()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val charcoal = ContextCompat.getColor(this, R.color.ed_charcoal)
        window.setBackgroundDrawable(ColorDrawable(charcoal))
        window.statusBarColor = charcoal
        window.navigationBarColor = charcoal

        setContentView(R.layout.activity_hall_of_fame)

        year = intent.getIntExtra("year", Storage.currentYear())

        val root: View = findViewById(R.id.hofRoot)
        val scroll: View = findViewById(R.id.hofScroll)
        val bottomDock: View = findViewById(R.id.bottomDock)

        yearText = findViewById(R.id.hofYearText)
        prevButton = findViewById(R.id.hofPrevYear)
        nextButton = findViewById(R.id.hofNextYear)
        statCrowned = findViewById(R.id.hofStatCrowned)
        statUnique = findViewById(R.id.hofStatUnique)
        statTopSweep = findViewById(R.id.hofStatTopSweep)
        sweepHeading = findViewById(R.id.hofSweepHeading)
        sweepCount = findViewById(R.id.hofSweepCount)
        sweepContainer = findViewById(R.id.hofSweepContainer)
        sweepEmpty = findViewById(R.id.hofSweepEmpty)
        aotyCount = findViewById(R.id.hofAotyCount)
        aotyContainer = findViewById(R.id.hofAotyContainer)

        val scrollBasePadding = scroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            root.setPadding(0, bars.top, 0, 0)
            bottomDock.setPadding(0, 0, 0, bars.bottom)
            scroll.setPadding(
                scroll.paddingLeft,
                scroll.paddingTop,
                scroll.paddingRight,
                scrollBasePadding + bars.bottom
            )
            insets
        }

        prevButton.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            moveYear(-1)
        }
        nextButton.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            moveYear(1)
        }

        val backBtn = findViewById<View>(R.id.backButton)
        Motion.bindPress(backBtn, 0.985f)
        backBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh(animate = false)
    }

    private fun moveYear(step: Int) {
        val years = Storage.yearsAvailable(this)
        val index = years.indexOf(year)
        val newIndex = (index + step).coerceIn(0, years.size - 1)
        if (years[newIndex] == year) return
        year = years[newIndex]
        refresh(animate = true, yearFlipDir = step)
    }

    private fun refresh(animate: Boolean = false, yearFlipDir: Int = 0) {
        val years = Storage.yearsAvailable(this)
        if (year !in years) year = Storage.currentYear()

        val index = years.indexOf(year)
        prevButton.isEnabled = index > 0
        nextButton.isEnabled = index < years.size - 1
        prevButton.alpha = if (prevButton.isEnabled) 1f else 0.3f
        nextButton.alpha = if (nextButton.isEnabled) 1f else 0.3f

        Motion.flipText(yearText, year.toString(), yearFlipDir)
        sweepHeading.text = "$year SWEEP LEDGER"

        val categories = Storage.getCategories(this)
        val winsByAnime = linkedMapOf<Int, MutableList<String>>()
        val animeById = hashMapOf<Int, Anime>()
        val nomsByAnime = hashMapOf<Int, Int>()
        var totalCrowned = 0

        categories.forEach { cat ->
            val nomIds = Storage.getNominees(this, cat.name, year)
            nomIds.forEach { id -> nomsByAnime[id] = (nomsByAnime[id] ?: 0) + 1 }

            val winner = Storage.getWinner(this, cat.name, year)
            if (winner != null) {
                totalCrowned++
                animeById[winner.id] = winner
                winsByAnime.getOrPut(winner.id) { mutableListOf() }.add(cat.name)
            }
        }

        val sweepList = winsByAnime.mapNotNull { (id, wonCats) ->
            val anime = animeById[id] ?: return@mapNotNull null
            val noms = maxOf(nomsByAnime[id] ?: 0, wonCats.size)
            SweepEntry(anime, wonCats, noms)
        }.sortedWith(
            compareByDescending<SweepEntry> { it.wonCategories.size }
                .thenByDescending { it.nominations }
                .thenByDescending { it.anime.score ?: -1.0 }
                .thenBy { it.anime.title }
        )

        val topSweep = sweepList.firstOrNull()?.wonCategories?.size ?: 0
        Motion.rollInt(statCrowned, totalCrowned, animate) { String.format("%02d", it) }
        Motion.rollInt(statUnique, sweepList.size, animate) { String.format("%02d", it) }
        Motion.rollInt(statTopSweep, topSweep, animate) { String.format("%02d", it) }

        sweepCount.text = String.format("%02d SHOWS", sweepList.size)
        renderSweepRows(sweepList, animate)
        renderAotyArchive(years, categories)
    }

    private fun renderSweepRows(entries: List<SweepEntry>, animate: Boolean) {
        sweepContainer.removeAllViews()
        if (entries.isEmpty()) {
            sweepEmpty.visibility = View.VISIBLE
            return
        }
        sweepEmpty.visibility = View.GONE

        val inflater = LayoutInflater.from(this)
        val orange = ContextCompat.getColor(this, R.color.te_orange)
        val dim = ContextCompat.getColor(this, R.color.ed_dim)
        val density = resources.displayMetrics.density

        entries.forEachIndexed { idx, entry ->
            val row = inflater.inflate(R.layout.item_sweep_row, sweepContainer, false)
            val rankView = row.findViewById<TextView>(R.id.sweepRank)
            val titleView = row.findViewById<TextView>(R.id.sweepTitle)
            val statsView = row.findViewById<TextView>(R.id.sweepStats)
            val catsView = row.findViewById<TextView>(R.id.sweepCategories)
            val posterView = row.findViewById<ImageView>(R.id.sweepPoster)

            rankView.text = String.format("%02d", idx + 1)
            rankView.setTextColor(if (idx == 0) orange else dim)
            titleView.text = entry.anime.title

            val wins = entry.wonCategories.size
            val winWord = if (wins == 1) "WIN" else "WINS"
            val nomWord = if (entry.nominations == 1) "NOM" else "NOMS"
            val scorePart = entry.anime.score?.let {
                "  •  " + String.format(Locale.US, "%.1f", it)
            } ?: ""
            statsView.text = String.format("%02d %s  •  %02d %s%s", wins, winWord, entry.nominations, nomWord, scorePart)
            catsView.text = entry.wonCategories.joinToString(" • ")

            Glide.with(posterView).load(entry.anime.coverUrl).into(posterView)
            sweepContainer.addView(row)

            if (animate) {
                row.alpha = 0f
                row.translationY = 16f * density
                row.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(idx.coerceAtMost(8) * 30L)
                    .setDuration(220L)
                    .setInterpolator(DecelerateInterpolator(1.6f))
                    .start()
            }
        }
    }

    private fun renderAotyArchive(years: List<Int>, categories: List<Category>) {
        aotyContainer.removeAllViews()
        val aotyName = categories.firstOrNull {
            it.name.equals("Anime of the Year", ignoreCase = true)
        }?.name ?: "Anime of the Year"
        val aotyNumber = categories.indexOfFirst { it.name == aotyName } + 1

        aotyCount.text = String.format("%02d YEARS", years.size)

        val inflater = LayoutInflater.from(this)
        val orange = ContextCompat.getColor(this, R.color.te_orange)
        val ivory = ContextCompat.getColor(this, R.color.ed_ivory)
        val dim = ContextCompat.getColor(this, R.color.ed_dim)
        val muted = ContextCompat.getColor(this, R.color.ed_muted)
        val slotColor = ContextCompat.getColor(this, R.color.ed_slot)

        years.forEach { yr ->
            val row = inflater.inflate(R.layout.item_aoty_row, aotyContainer, false)
            val yrView = row.findViewById<TextView>(R.id.aotyYear)
            val titleView = row.findViewById<TextView>(R.id.aotyTitle)
            val metaView = row.findViewById<TextView>(R.id.aotyMeta)
            val noteView = row.findViewById<TextView>(R.id.aotyNote)
            val posterView = row.findViewById<ImageView>(R.id.aotyPoster)

            val winner = Storage.getWinner(this, aotyName, yr)
            yrView.text = yr.toString()

            if (winner != null) {
                yrView.setTextColor(orange)
                titleView.text = winner.title
                titleView.setTextColor(ivory)

                val totalWinsInYear = categories.count { cat ->
                    Storage.getWinner(this, cat.name, yr)?.id == winner.id
                }
                val winLabel = if (totalWinsInYear == 1) "01 WIN" else String.format("%02d WINS", totalWinsInYear)
                val scoreLabel = winner.score?.let {
                    "  •  " + String.format(Locale.US, "%.1f / 10", it)
                } ?: ""
                metaView.text = "$winLabel IN $yr$scoreLabel"
                metaView.setTextColor(muted)

                val note = Storage.getAwardNote(this, aotyName, winner.id, yr) ?: winner.note
                if (!note.isNullOrBlank()) {
                    noteView.text = "— $note"
                    noteView.visibility = View.VISIBLE
                } else {
                    noteView.visibility = View.GONE
                }

                posterView.setBackgroundColor(slotColor)
                Glide.with(posterView).load(winner.coverUrl).into(posterView)
            } else {
                yrView.setTextColor(dim)
                titleView.text = "NO WINNER YET"
                titleView.setTextColor(dim)
                metaView.text = "TAP TO CROWN $yr AOTY"
                metaView.setTextColor(muted)
                noteView.visibility = View.GONE
                Glide.with(posterView).clear(posterView)
                posterView.setImageDrawable(null)
                posterView.setBackgroundResource(R.drawable.bg_ed_slot)
            }

            Motion.bindPress(row)
            row.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                val intent = Intent(this, CategoryDetailActivity::class.java)
                intent.putExtra("category", aotyName)
                intent.putExtra("year", yr)
                intent.putExtra("number", if (aotyNumber > 0) aotyNumber else -1)
                startActivity(intent)
            }

            aotyContainer.addView(row)
        }
    }
}
