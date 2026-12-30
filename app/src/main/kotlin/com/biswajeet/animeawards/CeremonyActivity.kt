package com.biswajeet.animeawards

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bumptech.glide.Glide
import java.util.Locale

class CeremonyActivity : AppCompatActivity() {

    private enum class Phase { NOMINEES, WINNER, OUTRO }

    private data class Slide(
        val category: Category,
        val isFinale: Boolean,
        val winner: Anime,
        val nominees: List<Anime>,
        val note: String?,
        val winsInYear: Int
    )

    private lateinit var kickerText: TextView
    private lateinit var progressText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var emptyState: View
    private lateinit var emptyYear: TextView
    private lateinit var scrollView: ScrollView
    private lateinit var nomineeStage: LinearLayout
    private lateinit var nomStageLabel: TextView
    private lateinit var nomStageCategory: TextView
    private lateinit var nomStageCount: TextView
    private lateinit var nomineesContainer: LinearLayout

    private lateinit var winnerStage: LinearLayout
    private lateinit var winStageBadge: TextView
    private lateinit var winStageCategory: TextView
    private lateinit var winStagePoster: ImageView
    private lateinit var winStageTitle: TextView
    private lateinit var winStageMeta: TextView
    private lateinit var winStageNote: TextView

    private lateinit var outroStage: LinearLayout
    private lateinit var outroYear: TextView
    private lateinit var outroStats: TextView
    private lateinit var outroSweepCard: View
    private lateinit var outroSweepPoster: ImageView
    private lateinit var outroSweepTitle: TextView
    private lateinit var outroSweepMeta: TextView

    private lateinit var prevBtn: TextView
    private lateinit var primaryBtn: TextView

    private val snapOut = DecelerateInterpolator(1.8f)
    private var year = Storage.currentYear()
    private var slides: List<Slide> = emptyList()
    private var slideIndex = 0
    private var phase = Phase.NOMINEES

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val charcoal = ContextCompat.getColor(this, R.color.ed_charcoal)
        window.setBackgroundDrawable(ColorDrawable(charcoal))
        window.statusBarColor = charcoal
        window.navigationBarColor = charcoal

        setContentView(R.layout.activity_ceremony)

        year = intent.getIntExtra("year", Storage.currentYear())

        val root: View = findViewById(R.id.ceremonyRoot)
        val dock: View = findViewById(R.id.ceremonyDock)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            root.setPadding(0, bars.top, 0, 0)
            dock.setPadding(0, 0, 0, bars.bottom)
            insets
        }

        kickerText = findViewById(R.id.ceremonyKicker)
        progressText = findViewById(R.id.ceremonyProgressText)
        progressBar = findViewById(R.id.ceremonyProgressBar)
        emptyState = findViewById(R.id.ceremonyEmptyState)
        emptyYear = findViewById(R.id.ceremonyEmptyYear)
        scrollView = findViewById(R.id.ceremonyScroll)
        nomineeStage = findViewById(R.id.ceremonyNomineeStage)
        nomStageLabel = findViewById(R.id.nomStageLabel)
        nomStageCategory = findViewById(R.id.nomStageCategory)
        nomStageCount = findViewById(R.id.nomStageCount)
        nomineesContainer = findViewById(R.id.ceremonyNomineesContainer)

        winnerStage = findViewById(R.id.ceremonyWinnerStage)
        winStageBadge = findViewById(R.id.winStageBadge)
        winStageCategory = findViewById(R.id.winStageCategory)
        winStagePoster = findViewById(R.id.winStagePoster)
        winStageTitle = findViewById(R.id.winStageTitle)
        winStageMeta = findViewById(R.id.winStageMeta)
        winStageNote = findViewById(R.id.winStageNote)

        outroStage = findViewById(R.id.ceremonyOutroStage)
        outroYear = findViewById(R.id.outroYear)
        outroStats = findViewById(R.id.outroStats)
        outroSweepCard = findViewById(R.id.outroSweepCard)
        outroSweepPoster = findViewById(R.id.outroSweepPoster)
        outroSweepTitle = findViewById(R.id.outroSweepTitle)
        outroSweepMeta = findViewById(R.id.outroSweepMeta)

        prevBtn = findViewById(R.id.ceremonyPrevBtn)
        primaryBtn = findViewById(R.id.ceremonyPrimaryBtn)

        val exitBtn: View = findViewById(R.id.ceremonyExitBtn)
        val outroLedgerBtn: View = findViewById(R.id.outroLedgerBtn)
        val outroReplayBtn: View = findViewById(R.id.outroReplayBtn)

        Motion.bindPress(exitBtn, 0.96f)
        Motion.bindPress(prevBtn, 0.97f)
        Motion.bindPress(primaryBtn, 0.98f)
        Motion.bindPress(outroLedgerBtn, 0.97f)
        Motion.bindPress(outroReplayBtn, 0.97f)

        exitBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            finish()
        }

        prevBtn.setOnClickListener { goPrev(it) }
        primaryBtn.setOnClickListener { goNext(it) }

        outroLedgerBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            val intent = Intent(this, HallOfFameActivity::class.java)
            intent.putExtra("year", year)
            startActivity(intent)
            finish()
        }

        outroReplayBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            slideIndex = 0
            phase = Phase.NOMINEES
            render(flipDir = -1, animateStage = true)
        }

        kickerText.text = "CEREMONY / $year"
        slides = buildSlides()

        if (slides.isEmpty()) {
            showEmptyState()
        } else {
            emptyState.visibility = View.GONE
            scrollView.visibility = View.VISIBLE
            progressBar.max = slides.size
            render(flipDir = 0, animateStage = true)
        }
    }

    private fun buildSlides(): List<Slide> {
        val categories = Storage.getCategories(this)
        val yearAnime = Storage.getAnimeForYear(this, year)
        val animeById = yearAnime.associateBy { it.id }

        val winnersByCat = categories.mapNotNull { cat ->
            val winner = Storage.getWinner(this, cat.name, year) ?: return@mapNotNull null
            cat to winner
        }

        val winCounts = hashMapOf<Int, Int>()
        winnersByCat.forEach { (_, winner) ->
            winCounts[winner.id] = (winCounts[winner.id] ?: 0) + 1
        }

        val regular = winnersByCat.filterNot { (cat, _) ->
            cat.name.equals("Anime of the Year", ignoreCase = true)
        }
        val finale = winnersByCat.filter { (cat, _) ->
            cat.name.equals("Anime of the Year", ignoreCase = true)
        }

        val ordered = regular + finale
        return ordered.map { (cat, winner) ->
            val nomIds = Storage.getNominees(this, cat.name, year)
            val nomMap = linkedMapOf<Int, Anime>()
            nomIds.forEach { id -> animeById[id]?.let { nomMap[id] = it } }
            nomMap[winner.id] = winner

            // Sort alphabetically so the winner's position never spoils the reveal.
            val sortedNoms = nomMap.values.sortedBy { it.title.lowercase(Locale.US) }
            val note = Storage.getAwardNote(this, cat.name, winner.id, year) ?: winner.note
            val isFinale = cat.name.equals("Anime of the Year", ignoreCase = true)

            Slide(
                category = cat,
                isFinale = isFinale,
                winner = winner,
                nominees = sortedNoms,
                note = note,
                winsInYear = winCounts[winner.id] ?: 1
            )
        }
    }

    private fun showEmptyState() {
        emptyState.visibility = View.VISIBLE
        scrollView.visibility = View.GONE
        emptyYear.text = year.toString()
        progressText.text = "00 / 00"
        progressBar.max = 1
        progressBar.progress = 0
        prevBtn.isEnabled = false
        prevBtn.alpha = 0.3f
        primaryBtn.text = "← AWARDS"
        primaryBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            finish()
        }
    }

    private fun goPrev(anchor: View) {
        if (slides.isEmpty()) return
        anchor.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        when (phase) {
            Phase.OUTRO -> {
                slideIndex = slides.lastIndex
                phase = Phase.WINNER
            }
            Phase.WINNER -> {
                phase = Phase.NOMINEES
            }
            Phase.NOMINEES -> {
                if (slideIndex == 0) return
                slideIndex--
                phase = Phase.WINNER
            }
        }
        render(flipDir = -1, animateStage = true)
    }

    private fun goNext(anchor: View) {
        if (slides.isEmpty()) return
        when (phase) {
            Phase.NOMINEES -> {
                anchor.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                phase = Phase.WINNER
                render(flipDir = 0, animateStage = true)
            }
            Phase.WINNER -> {
                anchor.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                if (slideIndex < slides.lastIndex) {
                    slideIndex++
                    phase = Phase.NOMINEES
                } else {
                    phase = Phase.OUTRO
                }
                render(flipDir = 1, animateStage = true)
            }
            Phase.OUTRO -> {
                anchor.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                finish()
            }
        }
    }

    private fun render(flipDir: Int, animateStage: Boolean) {
        scrollView.scrollTo(0, 0)

        when (phase) {
            Phase.NOMINEES -> {
                val slide = slides[slideIndex]
                Motion.flipText(
                    progressText,
                    String.format("%02d / %02d", slideIndex + 1, slides.size),
                    flipDir
                )
                progressBar.setProgress(slideIndex, true)

                nomineeStage.visibility = View.VISIBLE
                winnerStage.visibility = View.GONE
                outroStage.visibility = View.GONE

                nomStageLabel.text = if (slide.isFinale) "GRAND FINALE" else String.format("CATEGORY %02d", slideIndex + 1)
                nomStageLabel.setTextColor(
                    ContextCompat.getColor(this, if (slide.isFinale) R.color.te_orange else R.color.ed_muted)
                )
                nomStageCategory.text = slide.category.name
                nomStageCount.text = if (slide.nominees.size == 1) "01 PICK" else String.format("%02d NOMS", slide.nominees.size)

                renderNomineeGrid(slide.nominees)

                prevBtn.isEnabled = slideIndex > 0
                prevBtn.alpha = if (prevBtn.isEnabled) 1f else 0.3f
                primaryBtn.text = if (slide.isFinale) "REVEAL AOTY" else "REVEAL WINNER"

                if (animateStage) animateSlideIn(nomineeStage, flipDir)
            }

            Phase.WINNER -> {
                val slide = slides[slideIndex]
                Motion.flipText(
                    progressText,
                    String.format("%02d / %02d", slideIndex + 1, slides.size),
                    0
                )
                progressBar.setProgress(slideIndex + 1, true)

                nomineeStage.visibility = View.GONE
                winnerStage.visibility = View.VISIBLE
                outroStage.visibility = View.GONE

                winStageBadge.text = if (slide.isFinale) "★ GRAND FINALE WINNER" else "WINNER"
                winStageCategory.text = slide.category.name
                winStageTitle.text = slide.winner.title

                Glide.with(winStagePoster).clear(winStagePoster)
                Glide.with(winStagePoster).load(slide.winner.coverUrl).into(winStagePoster)

                val metaParts = mutableListOf<String>()
                slide.winner.score?.let {
                    metaParts.add(String.format(Locale.US, "%.1f / 10.0", it))
                }
                if (slide.winsInYear > 1 || slide.isFinale) {
                    val word = if (slide.winsInYear == 1) "WIN" else "WINS"
                    metaParts.add(String.format("%02d %s IN %d", slide.winsInYear, word, year))
                }
                if (metaParts.isNotEmpty()) {
                    winStageMeta.text = metaParts.joinToString("  •  ")
                    winStageMeta.visibility = View.VISIBLE
                } else {
                    winStageMeta.visibility = View.GONE
                }

                if (!slide.note.isNullOrBlank()) {
                    winStageNote.text = "— ${slide.note}"
                    winStageNote.visibility = View.VISIBLE
                } else {
                    winStageNote.visibility = View.GONE
                }

                prevBtn.isEnabled = true
                prevBtn.alpha = 1f
                primaryBtn.text = if (slideIndex < slides.lastIndex) "NEXT CATEGORY ›" else "FINISH CEREMONY"

                if (animateStage) Motion.crownReveal(winnerStage)
            }

            Phase.OUTRO -> {
                Motion.flipText(progressText, "FINALE", flipDir)
                progressBar.setProgress(slides.size, true)

                nomineeStage.visibility = View.GONE
                winnerStage.visibility = View.GONE
                outroStage.visibility = View.VISIBLE

                outroYear.text = year.toString()
                val uniqueCount = slides.map { it.winner.id }.toSet().size
                outroStats.text = String.format("%02d CROWNED  •  %02d UNIQUE WINNERS", slides.size, uniqueCount)

                val topEntry = slides
                    .groupBy { it.winner.id }
                    .values
                    .maxWithOrNull(
                        compareBy<List<Slide>> { it.size }
                            .thenBy { it.first().winner.score ?: -1.0 }
                    )

                if (topEntry != null) {
                    val topAnime = topEntry.first().winner
                    val wins = topEntry.size
                    outroSweepCard.visibility = View.VISIBLE
                    outroSweepTitle.text = topAnime.title
                    val word = if (wins == 1) "WIN" else "WINS"
                    val scorePart = topAnime.score?.let {
                        "  •  " + String.format(Locale.US, "%.1f", it)
                    } ?: ""
                    outroSweepMeta.text = String.format("%02d %s IN %d%s", wins, word, year, scorePart)
                    Glide.with(outroSweepPoster).clear(outroSweepPoster)
                    Glide.with(outroSweepPoster).load(topAnime.coverUrl).into(outroSweepPoster)
                } else {
                    outroSweepCard.visibility = View.GONE
                }

                prevBtn.isEnabled = true
                prevBtn.alpha = 1f
                primaryBtn.text = "← AWARDS"

                if (animateStage) animateSlideIn(outroStage, flipDir)
            }
        }
    }

    private fun renderNomineeGrid(nominees: List<Anime>) {
        nomineesContainer.removeAllViews()
        val inflater = LayoutInflater.from(this)

        nominees.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                orientation = LinearLayout.HORIZONTAL
            }

            pair.forEach { anime ->
                val card = inflater.inflate(R.layout.item_ceremony_nominee, row, false)
                val poster = card.findViewById<ImageView>(R.id.cerNomPoster)
                val title = card.findViewById<TextView>(R.id.cerNomTitle)
                title.text = anime.title
                Glide.with(poster).load(anime.coverUrl).into(poster)
                row.addView(card)
            }

            // Keep odd last card half-width instead of stretching across the row
            if (pair.size == 1) {
                val spacer = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 0, 1f).apply {
                        val m = (5 * resources.displayMetrics.density).toInt()
                        setMargins(m, m, m, m)
                    }
                }
                row.addView(spacer)
            }

            nomineesContainer.addView(row)
        }
    }

    private fun animateSlideIn(view: View, dir: Int) {
        view.animate().cancel()
        val density = resources.displayMetrics.density
        val shiftX = if (dir == 0) 0f else 18f * density * if (dir > 0) 1f else -1f
        view.alpha = 0f
        view.translationX = shiftX
        view.translationY = if (dir == 0) 12f * density else 0f
        view.animate()
            .alpha(1f)
            .translationX(0f)
            .translationY(0f)
            .setDuration(200L)
            .setInterpolator(snapOut)
            .start()
    }

    override fun onDestroy() {
        nomineeStage.animate().cancel()
        winnerStage.animate().cancel()
        outroStage.animate().cancel()
        super.onDestroy()
    }
}
