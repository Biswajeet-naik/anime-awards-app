package com.biswajeet.animeawards

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private val animeList = mutableListOf<Anime>()
    private lateinit var adapter: PosterGridAdapter

    private lateinit var prevYearButton: Button
    private lateinit var nextYearButton: Button
    private lateinit var yearText: TextView
    private lateinit var countText: TextView
    private lateinit var emptyText: TextView
    private lateinit var vaultStatusText: TextView

    private val hideStatusRunnable = Runnable {
        vaultStatusText.visibility = View.GONE
    }

    // 0 means "All"
    private var selectedYear = 0
    private var options: List<Int> = listOf(0)

    private val createBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) writeBackupToUri(uri)
        }

    private val openBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) readAndConfirmBackup(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val root: View = findViewById(R.id.mainRoot)
        val content: View = findViewById(R.id.mainContent)
        val recycler: RecyclerView = findViewById(R.id.animeRecycler)
        val searchButton: Button = findViewById(R.id.searchButton)
        val importButton: Button = findViewById(R.id.importButton)
        val backupButton: Button = findViewById(R.id.backupButton)
        val awardsButton: Button = findViewById(R.id.awardsButton)
        val bottomDock: View = findViewById(R.id.bottomDock)

        prevYearButton = findViewById(R.id.mainPrevYear)
        nextYearButton = findViewById(R.id.mainNextYear)
        yearText = findViewById(R.id.mainYearText)
        countText = findViewById(R.id.mainCountText)
        emptyText = findViewById(R.id.emptyText)
        vaultStatusText = findViewById(R.id.vaultStatusText)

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

        adapter = PosterGridAdapter(
            items = animeList,
            onEdit = { anime -> showGradeDialog(anime) },
            onRemove = { anime -> confirmRemove(anime) }
        )
        recycler.layoutManager = GridLayoutManager(this, 2)
        recycler.setHasFixedSize(true)
        recycler.setItemViewCacheSize(20)
        recycler.adapter = adapter

        prevYearButton.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            val i = options.indexOf(selectedYear)
            if (i > 0) {
                selectedYear = options[i - 1]
                refresh()
            }
        }
        nextYearButton.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            val i = options.indexOf(selectedYear)
            if (i < options.size - 1) {
                selectedYear = options[i + 1]
                refresh()
            }
        }

        searchButton.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            startActivity(Intent(this, SearchActivity::class.java))
        }
        importButton.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            startActivity(Intent(this, ImportActivity::class.java))
        }
        backupButton.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            showVaultMenu()
        }
        awardsButton.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            startActivity(Intent(this, CategoriesActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        vaultStatusText.removeCallbacks(hideStatusRunnable)
        super.onDestroy()
    }

    private fun showGradeDialog(anime: Anime) {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_grade_anime)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        val titleView = dialog.findViewById<TextView>(R.id.gradeTitle)
        val scoreText = dialog.findViewById<TextView>(R.id.gradeScoreText)
        val clearScoreBtn = dialog.findViewById<TextView>(R.id.gradeClearScore)
        val minus1 = dialog.findViewById<TextView>(R.id.stepMinus1)
        val minus01 = dialog.findViewById<TextView>(R.id.stepMinus01)
        val plus01 = dialog.findViewById<TextView>(R.id.stepPlus01)
        val plus1 = dialog.findViewById<TextView>(R.id.stepPlus1)
        val noteInput = dialog.findViewById<EditText>(R.id.gradeNoteInput)
        val cancelBtn = dialog.findViewById<TextView>(R.id.gradeCancelButton)
        val saveBtn = dialog.findViewById<TextView>(R.id.gradeSaveButton)

        titleView.text = anime.title.uppercase()
        noteInput.setText(anime.note ?: "")
        noteInput.setSelection(noteInput.text.length)

        var scoreTenths: Int? = anime.score?.let { (it * 10.0).roundToInt().coerceIn(0, 100) }

        fun renderScore() {
            val current = scoreTenths
            if (current == null) {
                scoreText.text = "—"
                scoreText.setTextColor(ContextCompat.getColor(this, R.color.ed_dim))
                clearScoreBtn.alpha = 0.35f
            } else {
                scoreText.text = String.format(Locale.US, "%.1f", current / 10.0)
                scoreText.setTextColor(ContextCompat.getColor(this, R.color.ed_ivory))
                clearScoreBtn.alpha = 1f
            }
        }

        fun step(delta: Int, view: View) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            val current = scoreTenths
            scoreTenths = if (current == null) {
                if (delta > 0) 70 else 50
            } else {
                (current + delta).coerceIn(0, 100)
            }
            renderScore()
        }

        renderScore()

        minus1.setOnClickListener { step(-10, it) }
        minus01.setOnClickListener { step(-1, it) }
        plus01.setOnClickListener { step(1, it) }
        plus1.setOnClickListener { step(10, it) }

        clearScoreBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            scoreTenths = null
            renderScore()
        }

        cancelBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            dialog.dismiss()
        }

        saveBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            val finalScore = scoreTenths?.let { t -> t / 10.0 }
            val finalNote = noteInput.text.toString().trim().ifBlank { null }
            Storage.updateAnimeReview(this, anime.id, finalScore, finalNote)
            dialog.dismiss()
            refresh()
        }

        dialog.show()
    }

    private fun showVaultStatus(message: String, isError: Boolean = false) {
        vaultStatusText.removeCallbacks(hideStatusRunnable)
        vaultStatusText.text = message
        vaultStatusText.setTextColor(
            ContextCompat.getColor(
                this,
                if (isError) R.color.te_orange else R.color.ed_ivory
            )
        )
        vaultStatusText.visibility = View.VISIBLE
        vaultStatusText.postDelayed(hideStatusRunnable, 3500L)
    }

    private fun showVaultMenu() {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_brutalist_menu)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        dialog.findViewById<TextView>(R.id.menuTitle).text = "BACKUP & RESTORE"
        val container = dialog.findViewById<LinearLayout>(R.id.menuOptions)

        val actions = listOf(
            Triple("EXPORT BACKUP", R.color.te_orange, HapticFeedbackConstants.KEYBOARD_TAP),
            Triple("IMPORT BACKUP", R.color.ed_ivory, HapticFeedbackConstants.KEYBOARD_TAP),
            Triple("CANCEL", R.color.ed_muted, HapticFeedbackConstants.KEYBOARD_TAP)
        )

        actions.forEachIndexed { idx, (label, colorRes, haptic) ->
            val btn = buildMenuRow(label, colorRes)
            btn.setOnClickListener {
                it.performHapticFeedback(haptic)
                dialog.dismiss()
                when (idx) {
                    0 -> {
                        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                        createBackupLauncher.launch("SLATE-backup-$today.json")
                    }
                    1 -> openBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }
            }
            container.addView(btn)
            if (idx < actions.lastIndex) container.addView(buildHairline())
        }
        dialog.show()
    }

    private fun writeBackupToUri(uri: Uri) {
        try {
            val (json, summary) = Storage.exportBackupJson(this)
            contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                writer.write(json)
            } ?: throw IllegalStateException("Could not open file")
            window.decorView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            showVaultStatus(
                "[ SAVED: ${summary.animeCount} ANIME • ${summary.winnerCount} WINNERS ]"
            )
        } catch (_: Exception) {
            showVaultStatus("[ ERR: COULD NOT SAVE BACKUP ]", isError = true)
        }
    }

    private fun readAndConfirmBackup(uri: Uri) {
        val parsed = try {
            val raw = contentResolver.openInputStream(uri)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                ?: throw IllegalStateException("Empty file")
            Storage.parseBackup(raw)
        } catch (_: Exception) {
            showVaultStatus("[ ERR: INVALID BACKUP FILE ]", isError = true)
            return
        }

        val s = parsed.summary
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_brutalist_menu)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        dialog.findViewById<TextView>(R.id.menuTitle).text = "RESTORE BACKUP?"
        val container = dialog.findViewById<LinearLayout>(R.id.menuOptions)

        val info = TextView(this).apply {
            text = "${s.animeCount} ANIME • ${s.yearCount} YEARS • ${s.winnerCount} WINNERS\nREPLACES YOUR CURRENT LIST."
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ed_muted))
            textSize = 12f
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.04f
            setPadding(56, 40, 56, 40)
        }
        container.addView(info)
        container.addView(buildHairline())

        val confirmBtn = buildMenuRow("OVERWRITE & RESTORE", R.color.te_orange)
        confirmBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            dialog.dismiss()
            Storage.restoreBackup(this, parsed)
            refresh()
            showVaultStatus("[ RESTORED: ${s.animeCount} ANIME • ${s.winnerCount} WINNERS ]")
        }
        container.addView(confirmBtn)
        container.addView(buildHairline())

        val cancelBtn = buildMenuRow("CANCEL", R.color.ed_ivory)
        cancelBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            dialog.dismiss()
        }
        container.addView(cancelBtn)
        dialog.show()
    }

    private fun buildMenuRow(label: String, colorRes: Int): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(ContextCompat.getColor(this@MainActivity, colorRes))
            textSize = 14f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.06f
            setPadding(56, 48, 56, 48)
            background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_te_pad)
        }
    }

    private fun buildHairline(): View {
        return View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.ed_line))
        }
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
            val btn = buildMenuRow(label, if (idx == 0) R.color.te_orange else R.color.ed_ivory)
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
            if (idx == 0) container.addView(buildHairline())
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
