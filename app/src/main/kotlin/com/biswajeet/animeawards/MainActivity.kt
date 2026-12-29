package com.biswajeet.animeawards

import android.content.Intent
import android.os.Bundle
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {

    private val animeList = mutableListOf<Anime>()
    private lateinit var adapter: PosterGridAdapter

    private lateinit var prevYearButton: Button
    private lateinit var nextYearButton: Button
    private lateinit var yearText: TextView
    private lateinit var countText: TextView
    private lateinit var emptyText: TextView

    // 0 means "All"
    private var selectedYear = 0
    private var options: List<Int> = listOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val root: View = findViewById(R.id.mainRoot)
        val content: View = findViewById(R.id.mainContent)
        val recycler: RecyclerView = findViewById(R.id.animeRecycler)
        val searchButton: Button = findViewById(R.id.searchButton)
        val importButton: Button = findViewById(R.id.importButton)
        val awardsButton: Button = findViewById(R.id.awardsButton)
        val bottomDock: View = findViewById(R.id.bottomDock)
        
        prevYearButton = findViewById(R.id.mainPrevYear)
        nextYearButton = findViewById(R.id.mainNextYear)
        yearText = findViewById(R.id.mainYearText)
        countText = findViewById(R.id.mainCountText)
        emptyText = findViewById(R.id.emptyText)
        yearText.fontFeatureSettings = "tnum"
        countText.fontFeatureSettings = "tnum"

        // Keep the header below the status bar, and pad the dock behind the nav bar
        val listBasePadding = recycler.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            content.setPadding(0, bars.top, 0, 0)
            
            // Pushes the background color of the dock down behind the system gesture bar
            bottomDock.setPadding(0, 0, 0, bars.bottom)
            
            recycler.setPadding(
                recycler.paddingLeft,
                recycler.paddingTop,
                recycler.paddingRight,
                listBasePadding + bars.bottom
            )
            insets
        }

        adapter = PosterGridAdapter(animeList) { anime -> confirmRemove(anime) }
        recycler.layoutManager = GridLayoutManager(this, 2)
        recycler.setHasFixedSize(true)
        recycler.setItemViewCacheSize(20)
        recycler.adapter = adapter

        prevYearButton.setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
val i = options.indexOf(selectedYear)
            if (i > 0) {
                selectedYear = options[i - 1]
                refresh()
            }
        }
        nextYearButton.setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
val i = options.indexOf(selectedYear)
            if (i < options.size - 1) {
                selectedYear = options[i + 1]
                refresh()
            }
        }

        searchButton.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
startActivity(Intent(this, SearchActivity::class.java))
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
        importButton.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
startActivity(Intent(this, ImportActivity::class.java))
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
        awardsButton.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
startActivity(Intent(this, CategoriesActivity::class.java))
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun confirmRemove(anime: Anime) {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_brutalist_menu)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        dialog.findViewById<TextView>(R.id.menuTitle).text = anime.title.uppercase()
        val container = dialog.findViewById<LinearLayout>(R.id.menuOptions)

        val actions = listOf("REMOVE FROM LIST", "CANCEL")
        actions.forEachIndexed { idx, label ->
            val btn = TextView(this)
            btn.text = label
            btn.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (idx == 0) R.color.te_orange else R.color.ed_ivory
                )
            )
            btn.textSize = 14f
            btn.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            btn.letterSpacing = 0.06f
            btn.setPadding(56, 48, 56, 48)
            btn.background = ContextCompat.getDrawable(this, R.drawable.bg_te_pad)
            btn.setOnClickListener {
                it.performHapticFeedback(
                    if (idx == 0) HapticFeedbackConstants.VIRTUAL_KEY else HapticFeedbackConstants.KEYBOARD_TAP
                )
                dialog.dismiss()
                if (idx == 0) {
                    val all = Storage.getAnime(this).toMutableList()
                    all.removeAll { a -> a.id == anime.id }
                    Storage.saveAnime(this, all)
                    refresh()
                }
            }
            container.addView(btn)
            if (idx == 0) {
                val line = View(this)
                line.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
                line.setBackgroundColor(ContextCompat.getColor(this, R.color.ed_line))
                container.addView(line)
            }
        }
        dialog.show()
    }

    private fun refresh() {
        val years = Storage.yearsAvailable(this).toList().sortedDescending()
        options = listOf(0) + years
        if (selectedYear !in options) selectedYear = 0

        val shown = if (selectedYear == 0) {
            Storage.getAnime(this)
        } else {
            Storage.getAnimeForYear(this, selectedYear)
        }
        animeList.clear()
        animeList.addAll(shown)
        adapter.notifyDataSetChanged()

        val index = options.indexOf(selectedYear)
        yearText.text = if (selectedYear == 0) "All" else selectedYear.toString()
        prevYearButton.isEnabled = index > 0
        nextYearButton.isEnabled = index < options.size - 1
        prevYearButton.alpha = if (prevYearButton.isEnabled) 1f else 0.3f
        nextYearButton.alpha = if (nextYearButton.isEnabled) 1f else 0.3f
        countText.text = "${animeList.size} anime"
        emptyText.visibility = if (animeList.isEmpty()) View.VISIBLE else View.GONE
    }
}
