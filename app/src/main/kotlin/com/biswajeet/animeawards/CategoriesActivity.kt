package com.biswajeet.animeawards

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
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
    private lateinit var ceremonyReadyText: TextView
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
        ceremonyReadyText = findViewById(R.id.ceremonyReadyText)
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

        adapter = CategoryAdapter(
            items = rows,
            onClick = { categoryName ->
                val activeNames = Storage.getCategories(this).map { it.name }
                val intent = Intent(this, CategoryDetailActivity::class.java)
                intent.putExtra("category", categoryName)
                intent.putExtra("year", year)
                intent.putExtra("number", activeNames.indexOf(categoryName) + 1)
                startActivity(intent)
            },
            onLongClick = { categoryName ->
                confirmRemoveCategory(categoryName)
            }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.setItemViewCacheSize(20)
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

        findViewById<View>(R.id.editCategoriesButton).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            showManageCategoriesMenu()
        }

        val backBtn = findViewById<View>(R.id.backButton)
        Motion.bindPress(backBtn, 0.985f)
        backBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            finish()
        }

        val hofBtn = findViewById<View>(R.id.hallOfFameButton)
        Motion.bindPress(hofBtn, 0.985f)
        hofBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            val intent = Intent(this, HallOfFameActivity::class.java)
            intent.putExtra("year", year)
            startActivity(intent)
        }

        val ceremonyBar = findViewById<View>(R.id.ceremonyLaunchBar)
        Motion.bindPress(ceremonyBar, 0.985f)
        ceremonyBar.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            val intent = Intent(this, CeremonyActivity::class.java)
            intent.putExtra("year", year)
            startActivity(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        if (firstShow) {
            firstShow = false
            // Defer initial row bind by 1 frame so Home -> Awards opens instantaneously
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

    private fun buildMenuRow(label: String, colorRes: Int): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(ContextCompat.getColor(this@CategoriesActivity, colorRes))
            textSize = 14f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.06f
            setPadding(56, 44, 56, 44)
            background = ContextCompat.getDrawable(this@CategoriesActivity, R.drawable.bg_te_pad)
        }
    }

    private fun buildHairline(): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
            setBackgroundColor(ContextCompat.getColor(this@CategoriesActivity, R.color.ed_line))
        }
    }

    private fun showManageCategoriesMenu() {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_brutalist_menu)
        Motion.styleDialog(dialog)

        dialog.findViewById<TextView>(R.id.menuTitle).text = "CATEGORIES"
        val container = dialog.findViewById<LinearLayout>(R.id.menuOptions)

        val actions = listOf(
            "ADD CATEGORY" to R.color.te_orange,
            "REMOVE CATEGORY" to R.color.ed_ivory,
            "RESTORE DEFAULTS" to R.color.ed_ivory,
            "CANCEL" to R.color.ed_muted
        )

        actions.forEachIndexed { idx, (label, colorRes) ->
            val btn = buildMenuRow(label, colorRes)
            btn.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                dialog.dismiss()
                when (idx) {
                    0 -> showAddCategoryDialog()
                    1 -> showRemoveCategoryPicker()
                    2 -> confirmResetCategories()
                }
            }
            container.addView(btn)
            if (idx < actions.lastIndex) container.addView(buildHairline())
        }
        dialog.show()
    }

    private fun showAddCategoryDialog() {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_add_category)
        Motion.styleDialog(dialog)

        val nameInput = dialog.findViewById<EditText>(R.id.newCategoryName)
        val genrePicker = dialog.findViewById<TextView>(R.id.newCategoryGenrePicker)
        val errorText = dialog.findViewById<TextView>(R.id.newCategoryError)
        val cancelBtn = dialog.findViewById<TextView>(R.id.newCategoryCancel)
        val saveBtn = dialog.findViewById<TextView>(R.id.newCategorySave)

        var selectedGenre: String? = null

        fun renderGenre() {
            genrePicker.text = if (selectedGenre == null) {
                "MANUAL (ALL ANIME)  ▾"
            } else {
                "GENRE: ${selectedGenre!!.uppercase()}  ▾"
            }
        }
        renderGenre()

        genrePicker.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            showGenrePickerDialog { picked ->
                selectedGenre = picked
                renderGenre()
            }
        }

        cancelBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            dialog.dismiss()
        }

        saveBtn.setOnClickListener {
            val rawName = nameInput.text.toString().trim()
            if (rawName.isEmpty()) {
                errorText.text = "ENTER A CATEGORY NAME"
                errorText.visibility = View.VISIBLE
                return@setOnClickListener
            }
            val added = Storage.addCategory(this, rawName, selectedGenre)
            if (!added) {
                errorText.text = "CATEGORY ALREADY EXISTS"
                errorText.visibility = View.VISIBLE
                return@setOnClickListener
            }
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            dialog.dismiss()
            refresh(animate = false)
        }

        dialog.show()
    }

    private fun showGenrePickerDialog(onSelect: (String?) -> Unit) {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_brutalist_menu)
        Motion.styleDialog(dialog)

        dialog.findViewById<TextView>(R.id.menuTitle).text = "GENRE FILTER"
        val container = dialog.findViewById<LinearLayout>(R.id.menuOptions)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.5f).toInt()
            )
        }
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val options: List<Pair<String, String?>> =
            listOf("MANUAL (ALL ANIME)" to null) + Storage.AVAILABLE_GENRES.map { it.uppercase() to it }

        options.forEachIndexed { idx, (label, genreValue) ->
            val btn = buildMenuRow(label, if (genreValue == null) R.color.te_orange else R.color.ed_ivory)
            btn.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                dialog.dismiss()
                onSelect(genreValue)
            }
            listLayout.addView(btn)
            if (idx < options.lastIndex) listLayout.addView(buildHairline())
        }

        scroll.addView(listLayout)
        container.addView(scroll)
        dialog.show()
    }

    private fun showRemoveCategoryPicker() {
        val categories = Storage.getCategories(this)
        if (categories.size <= 1) return

        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_brutalist_menu)
        Motion.styleDialog(dialog)

        dialog.findViewById<TextView>(R.id.menuTitle).text = "REMOVE CATEGORY"
        val container = dialog.findViewById<LinearLayout>(R.id.menuOptions)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                (resources.displayMetrics.heightPixels * 0.55f).toInt()
            )
        }
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        categories.forEachIndexed { idx, cat ->
            val btn = buildMenuRow("${"%02d".format(idx + 1)}  ${cat.name.uppercase()}", R.color.ed_ivory)
            btn.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                dialog.dismiss()
                confirmRemoveCategory(cat.name)
            }
            listLayout.addView(btn)
            if (idx < categories.lastIndex) listLayout.addView(buildHairline())
        }

        scroll.addView(listLayout)
        container.addView(scroll)
        dialog.show()
    }

    private fun confirmRemoveCategory(categoryName: String) {
        if (Storage.getCategories(this).size <= 1) return
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_brutalist_menu)
        Motion.styleDialog(dialog)

        dialog.findViewById<TextView>(R.id.menuTitle).text = categoryName.uppercase()
        val container = dialog.findViewById<LinearLayout>(R.id.menuOptions)

        val removeBtn = buildMenuRow("REMOVE CATEGORY", R.color.te_orange)
        removeBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            dialog.dismiss()
            Storage.removeCategory(this, categoryName)
            refresh(animate = false)
        }
        container.addView(removeBtn)
        container.addView(buildHairline())

        val cancelBtn = buildMenuRow("CANCEL", R.color.ed_ivory)
        cancelBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            dialog.dismiss()
        }
        container.addView(cancelBtn)
        dialog.show()
    }

    private fun confirmResetCategories() {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_brutalist_menu)
        Motion.styleDialog(dialog)

        dialog.findViewById<TextView>(R.id.menuTitle).text = "RESTORE DEFAULTS?"
        val container = dialog.findViewById<LinearLayout>(R.id.menuOptions)

        val resetBtn = buildMenuRow("RESTORE 15 DEFAULTS", R.color.te_orange)
        resetBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            dialog.dismiss()
            Storage.resetDefaultCategories(this)
            refresh(animate = true)
        }
        container.addView(resetBtn)
        container.addView(buildHairline())

        val cancelBtn = buildMenuRow("CANCEL", R.color.ed_ivory)
        cancelBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            dialog.dismiss()
        }
        container.addView(cancelBtn)
        dialog.show()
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
        Motion.rollInt(countText, Storage.getAnimeForYear(this, year).size, animate)
        countLabel.text = "anime from your list\nreleased in $year"

        val activeCategories = Storage.getCategories(this)
        rows.clear()
        var winners = 0
        var nominations = 0
        activeCategories.forEach { cat ->
            val winner = Storage.getWinner(this, cat.name, year)
            if (winner != null) winners++
            nominations += Storage.getNominees(this, cat.name, year).size
            rows.add(CategoryRow(cat.name, winner))
        }
        val total = activeCategories.size

        val winnersLabel = String.format("%02d / %02d", winners, total)
        val slashStart = winnersLabel.indexOf(" / ").coerceAtLeast(0)
        val spannable = SpannableString(winnersLabel)
        spannable.setSpan(
            ForegroundColorSpan(ContextCompat.getColor(this, R.color.ed_ink_muted)),
            slashStart,
            winnersLabel.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        winnersText.text = spannable
        Motion.rollInt(nominationsText, nominations, animate) { String.format("%02d", it) }
        categoriesRange.text = String.format("01 — %02d", total)
        winnersProgress.max = total.coerceAtLeast(1)
        winnersProgress.setProgress(winners, true)
        ceremonyReadyText.text = String.format("%02d READY  →", winners)
        ceremonyReadyText.setTextColor(
            ContextCompat.getColor(this, if (winners > 0) R.color.ed_ivory else R.color.ed_dim)
        )

        if (animate) adapter.playEntrance()
        adapter.notifyDataSetChanged()
    }
}
