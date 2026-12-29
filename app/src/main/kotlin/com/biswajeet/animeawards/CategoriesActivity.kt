package com.biswajeet.animeawards

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class CategoriesActivity : AppCompatActivity() {

    private lateinit var adapter: CategoryAdapter
    private lateinit var yearText: TextView
    private lateinit var statusText: TextView
    private lateinit var countText: TextView
    private lateinit var countLabel: TextView
    private lateinit var winnersText: TextView
    private lateinit var nominationsText: TextView
    private lateinit var categoriesRange: TextView
    private lateinit var winnersProgress: ProgressBar
    private lateinit var prevButton: Button
    private lateinit var nextButton: Button
    private val rows = mutableListOf<CategoryRow>()
    private var year = Storage.currentYear()
    private var firstShow = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val charcoal = ContextCompat.getColor(this, R.color.ed_charcoal)
        window.setBackgroundDrawable(ColorDrawable(charcoal))
        window.statusBarColor = charcoal
        window.navigationBarColor = charcoal

        setContentView(R.layout.activity_categories)

        val root: View = findViewById(R.id.categoriesRoot)
        val scrollView: View = findViewById(R.id.scrollView)
        val bottomDock: View = findViewById(R.id.bottomDock)
        val recycler: RecyclerView = findViewById(R.id.categoryList)

        yearText = findViewById(R.id.yearText)
        statusText = findViewById(R.id.statusText)
        countText = findViewById(R.id.countText)
        countLabel = findViewById(R.id.countLabel)
        winnersText = findViewById(R.id.winnersText)
        nominationsText = findViewById(R.id.nominationsText)
        categoriesRange = findViewById(R.id.categoriesRange)
        winnersProgress = findViewById(R.id.winnersProgress)
        prevButton = findViewById(R.id.prevYear)
        nextButton = findViewById(R.id.nextYear)

        val scrollBasePadding = scrollView.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            root.setPadding(0, bars.top, 0, 0)
            bottomDock.setPadding(0, 0, 0, bars.bottom)
            scrollView.setPadding(
                scrollView.paddingLeft,
                scrollView.paddingTop,
                scrollView.paddingRight,
                scrollBasePadding + bars.bottom
            )
            insets
        }

        adapter = CategoryAdapter(rows) { categoryName ->
            val intent = Intent(this, CategoryDetailActivity::class.java)
            intent.putExtra("category", categoryName)
            intent.putExtra("year", year)
            intent.putExtra("number", Storage.CATEGORIES.indexOf(categoryName) + 1)
            startActivity(intent)
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.setItemViewCacheSize(16)
        recycler.adapter = adapter

        // Pre-fill header year immediately so frame 0 looks complete with zero delay
        yearText.text = year.toString()

        prevButton.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            moveYear(-1)
        }
        nextButton.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            moveYear(1)
        }

        findViewById<View>(R.id.backButton).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        if (firstShow) {
            firstShow = false
            // Defer initial 15-row bind by 1 frame so Home -> Awards opens instantaneously
            window.decorView.post {
                if (isFinishing || isDestroyed) return@post
                refresh(animate = true)
                syncYears()
            }
        } else {
            refresh(animate = false)
            syncYears()
        }
    }

    private fun syncYears() {
        YearSync.sync(this) { ok ->
            if (isFinishing || isDestroyed) return@sync
            refresh(animate = false)
            if (ok) {
                setStatus(null)
            } else {
                setStatus("Couldn't reach AniList for some anime.\nCheck your internet and reopen.")
            }
        }
    }

    private fun setStatus(message: String?) {
        statusText.text = message ?: ""
        statusText.visibility = if (message == null) View.GONE else View.VISIBLE
    }

    private fun moveYear(step: Int) {
        val years = Storage.yearsAvailable(this)
        val index = years.indexOf(year)
        val newIndex = (index + step).coerceIn(0, years.size - 1)
        if (years[newIndex] == year) return
        year = years[newIndex]
        refresh(animate = true)
    }

    private fun refresh(animate: Boolean = false) {
        val years = Storage.yearsAvailable(this)
        if (year !in years) year = Storage.currentYear()

        val index = years.indexOf(year)
        prevButton.isEnabled = index > 0
        nextButton.isEnabled = index < years.size - 1
        prevButton.alpha = if (prevButton.isEnabled) 1f else 0.3f
        nextButton.alpha = if (nextButton.isEnabled) 1f else 0.3f

        yearText.text = year.toString()
        countText.text = Storage.getAnimeForYear(this, year).size.toString()
        countLabel.text = "anime from your list\nreleased in $year"

        rows.clear()
        var winners = 0
        var nominations = 0
        Storage.CATEGORIES.forEach { category ->
            val winner = Storage.getWinner(this, category, year)
            if (winner != null) winners++
            nominations += Storage.getNominees(this, category, year).size
            rows.add(CategoryRow(category, winner))
        }
        val total = Storage.CATEGORIES.size

        val winnersLabel = String.format("%02d / %02d", winners, total)
        val spannable = SpannableString(winnersLabel)
        spannable.setSpan(
            ForegroundColorSpan(ContextCompat.getColor(this, R.color.ed_ink_muted)),
            2,
            winnersLabel.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        winnersText.text = spannable
        nominationsText.text = String.format("%02d", nominations)
        categoriesRange.text = String.format("01 — %02d", total)
        winnersProgress.max = total
        winnersProgress.setProgress(winners, true)

        if (animate) adapter.playEntrance()
        adapter.notifyDataSetChanged()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right)
    }
}
