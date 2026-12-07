package com.biswajeet.animeawards

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.graphics.drawable.ColorDrawable
import androidx.core.content.ContextCompat

class SearchActivity : AppCompatActivity() {

    private val results = mutableListOf<Anime>()
    private lateinit var adapter: AnimeAdapter
    private lateinit var statusText: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var pendingSearch: Runnable? = null
    private var latestRequest = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Force charcoal window to kill the old midnight-blue theme
        val charcoal = ContextCompat.getColor(this, R.color.ed_charcoal)
        window.setBackgroundDrawable(ColorDrawable(charcoal))
        window.statusBarColor = charcoal
        window.navigationBarColor = charcoal
        
        setContentView(R.layout.activity_search)

        val input: EditText = findViewById(R.id.searchInput)
        val searchButton: Button = findViewById(R.id.searchGoButton)
        val recycler: RecyclerView = findViewById(R.id.resultsRecycler)
        val backBtn: View = findViewById(R.id.backButton)
        statusText = findViewById(R.id.statusText)

        // Using "ADD" as the explicit button text
        adapter = AnimeAdapter(results, "ADD") { anime ->
            val added = Storage.addAnime(this, anime)
            val message = if (added) "Added ${anime.title}" else "Already in your list"
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        input.doAfterTextChanged { text ->
            scheduleSearch(text?.toString()?.trim() ?: "")
        }

        searchButton.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
searchNow(input.text.toString().trim())
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                searchNow(input.text.toString().trim())
                true
            } else {
                false
            }
        }
        
        backBtn.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
finish() }
    }

    private fun cancelPending() {
        pendingSearch?.let { handler.removeCallbacks(it) }
        pendingSearch = null
    }

    private fun scheduleSearch(query: String) {
        cancelPending()

        if (query.length < 2) {
            latestRequest++
            results.clear()
            adapter.notifyDataSetChanged()
            statusText.text = "00 ENT"
            return
        }

        val runnable = Runnable { doSearch(query) }
        pendingSearch = runnable
        handler.postDelayed(runnable, 500)
    }

    private fun searchNow(query: String) {
        cancelPending()
        if (query.isNotEmpty()) doSearch(query)
    }

    private fun doSearch(query: String) {
        val requestId = ++latestRequest
        statusText.text = "SEARCHING..."

        AniListApi.search(query) { found ->
            if (requestId != latestRequest) return@search

            if (found == null) {
                statusText.text = "ERR: NETWORK"
            } else {
                results.clear()
                results.addAll(found)
                adapter.notifyDataSetChanged()
                statusText.text = String.format("%02d ENT", found.size)
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cancelPending()
    }
}
