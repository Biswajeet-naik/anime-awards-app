package com.biswajeet.animeawards

import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Calendar

class ImportActivity : AppCompatActivity() {

    private lateinit var usernameInput: EditText
    private lateinit var yearInput: EditText
    private lateinit var importButton: Button
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_import)
        val teCharcoal = androidx.core.content.ContextCompat.getColor(this, R.color.ed_charcoal)
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(teCharcoal))
        window.statusBarColor = teCharcoal
        window.navigationBarColor = teCharcoal
        findViewById<android.view.View>(R.id.backButton)?.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            finish()
        }

        usernameInput = findViewById(R.id.usernameInput)
        yearInput = findViewById(R.id.yearInput)
        importButton = findViewById(R.id.importGoButton)
        statusText = findViewById(R.id.importStatusText)

        val prefs = getSharedPreferences("anime_prefs", MODE_PRIVATE)
        usernameInput.setText(prefs.getString("anilist_username", ""))
        yearInput.setText(Calendar.getInstance().get(Calendar.YEAR).toString())

        importButton.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            val username = usernameInput.text.toString().trim()
            if (username.isEmpty()) {
                showStatus("Type your AniList username first.")
            } else if (!yearIsValid()) {
                showStatus("The year must be a number like 2026, or leave it empty.")
            } else {
                prefs.edit().putString("anilist_username", username).apply()
                startUserImport(username, readYear())
            }
        }
    }

    private fun yearIsValid(): Boolean {
        val text = yearInput.text.toString().trim()
        return text.isEmpty() || text.toIntOrNull() != null
    }

    private fun readYear(): Int? = yearInput.text.toString().trim().toIntOrNull()

    private fun showStatus(message: String) {
        statusText.text = message
        statusText.visibility = View.VISIBLE
    }

    private fun setBusy(busy: Boolean) {
        importButton.isEnabled = !busy
    }

    private fun startUserImport(username: String, year: Int?) {
        setBusy(true)
        showStatus("Starting...")
        AniListImport.importUser(
            username,
            year,
            onProgress = { message -> if (!isFinishing) showStatus(message) },
            onDone = { result, error -> handleDone(result, error) }
        )
    }

    private fun handleDone(result: ImportResult?, error: String?) {
        if (isFinishing) return
        setBusy(false)

        if (result == null) {
            showStatus(error ?: "Something went wrong.")
            return
        }

        val current = Storage.getAnime(this).toMutableList()
        val existingIds = current.map { it.id }.toSet()
        val fresh = result.anime.filter { it.id !in existingIds }
        current.addAll(fresh)
        Storage.saveAnime(this, current)

        val alreadyThere = result.anime.size - fresh.size
        val lines = mutableListOf("Done! Added ${fresh.size} new anime.")
        if (alreadyThere > 0) lines.add("$alreadyThere were already in your list.")
        lines.addAll(result.notes)
        lines.add("Go back to see your list.")
        showStatus(lines.joinToString("\n"))
    }
}
