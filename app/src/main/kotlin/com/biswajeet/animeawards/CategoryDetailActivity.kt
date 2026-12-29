package com.biswajeet.animeawards

import android.app.Dialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView

class CategoryDetailActivity : AppCompatActivity() {

    private lateinit var category: String
    private lateinit var adapter: NomineeAdapter
    private var year = 0
    private var number = -1
    private var allAnime: List<Anime> = emptyList()
    private val items = mutableListOf<CatItem>()
    private var genre: String? = null

    private lateinit var playerSheet: LinearLayout
    private lateinit var exoPlayerView: PlayerView
    private lateinit var playerProgress: SeekBar
    private lateinit var playerTrackName: TextView
    private lateinit var playerTimeText: TextView
    private lateinit var btnRewind: TextView
    private lateinit var btnPlayPause: TextView
    private lateinit var btnForward: TextView
    private lateinit var btnClosePlayer: TextView
    private var isSeeking = false
    
    private var player: ExoPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val updateProgressAction = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 100)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val charcoal = ContextCompat.getColor(this, R.color.ed_charcoal)
        window.setBackgroundDrawable(ColorDrawable(charcoal))
        window.statusBarColor = charcoal
        window.navigationBarColor = charcoal
        
        setContentView(R.layout.activity_category_detail)

        val root: View = findViewById(R.id.detailRoot)
        val bottomDock: View = findViewById(R.id.bottomDock)
        val recycler: RecyclerView = findViewById(R.id.animeChoiceList)
        
        playerSheet = findViewById(R.id.playerSheet)
        exoPlayerView = findViewById(R.id.exoPlayerView)
        playerProgress = findViewById(R.id.playerProgress)
        playerTrackName = findViewById(R.id.playerTrackName)
        playerTimeText = findViewById(R.id.playerTimeText)
        btnRewind = findViewById(R.id.btnRewind)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnForward = findViewById(R.id.btnForward)
        btnClosePlayer = findViewById(R.id.btnClosePlayer)

        // Lock player frame to exact 16:9 so there is zero vertical letterboxing
        val vp = exoPlayerView.layoutParams
        vp.height = (resources.displayMetrics.widthPixels * 9) / 16
        exoPlayerView.layoutParams = vp

        category = intent.getStringExtra("category") ?: "Award"
        year = intent.getIntExtra("year", Storage.currentYear())
        number = intent.getIntExtra("number", -1)
        genre = Storage.GENRE_CATEGORIES[category]

        val yearAnime = Storage.getAnimeForYear(this, year)
        allAnime = if (genre != null) {
            yearAnime.filter { a -> a.genres.any { it.equals(genre, ignoreCase = true) } }
        } else {
            yearAnime
        }

        val listBasePadding = recycler.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            root.setPadding(0, bars.top, 0, 0)
            bottomDock.setPadding(0, 0, 0, bars.bottom)
            playerSheet.setPadding(0, 0, 0, bars.bottom)
            recycler.setPadding(
                recycler.paddingLeft,
                recycler.paddingTop,
                recycler.paddingRight,
                listBasePadding + bars.bottom
            )
            insets
        }

        adapter = NomineeAdapter(items, { anime -> showOptions(anime) }, { removeWinner() })

        val grid = GridLayoutManager(this, 2)
        grid.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int =
                if (items.getOrNull(position) is CatItem.Tile) 1 else 2
        }
        recycler.layoutManager = grid
        recycler.adapter = adapter

        findViewById<View>(R.id.backButton).setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
finish() }

        btnPlayPause.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
if (player?.isPlaying == true) player?.pause() else player?.play()
        }
        
        btnClosePlayer.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            hidePlayerSheet()
        }

        btnRewind.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            player?.let { p -> p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L)) }
        }

        btnForward.setOnClickListener {
            it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            player?.let { p ->
                val maxPos = if (p.duration > 0) p.duration else Long.MAX_VALUE
                p.seekTo((p.currentPosition + 10_000L).coerceAtMost(maxPos))
            }
        }

        playerProgress.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(seekBar: SeekBar?) { isSeeking = true }
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val dur = player?.duration ?: 0L
                    if (dur > 0) {
                        val target = (dur * progress) / 1000L
                        playerTimeText.text = "${formatTime(target)} / ${formatTime(dur)}"
                    }
                }
            }
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                val dur = player?.duration ?: 0L
                if (dur > 0 && seekBar != null) {
                    player?.seekTo((dur * seekBar.progress) / 1000L)
                }
                isSeeking = false
            }
        })

        refresh()
    }

    private fun removeWinner() {
        Storage.setWinner(this, category, null, year)
        refresh()
    }

    private fun refresh() {
        val eligibleIds = allAnime.map { it.id }.toSet()
        val nominees = Storage.getNominees(this, category, year).filter { it in eligibleIds }
        val winner = Storage.getWinner(this, category, year)?.takeIf { it.id in eligibleIds }
        val g = genre

        fun rank(anime: Anime): Int = when {
            anime.id == winner?.id -> 0
            anime.id in nominees -> 1
            g != null && g in anime.genres -> 2
            else -> 3
        }

        val sorted = allAnime.sortedBy { rank(it) }

        items.clear()
        items.add(CatItem.Header(year, number, category, nominees.size, allAnime.size))
        items.add(CatItem.Winner(winner))

        val hint = when {
            allAnime.isEmpty() -> if (g != null) "No $g anime from $year in your list yet." else "No anime from $year in your list yet."
            g != null -> "Tap an anime from $year to nominate it or pick the winner."
            else -> "Tap an anime from $year to nominate it or pick the winner."
        }
        items.add(CatItem.Note(hint))

        val nomineeAnime = sorted.filter { rank(it) == 1 }
        if (nomineeAnime.isNotEmpty()) {
            items.add(CatItem.Section(if (winner != null) "Other nominees" else "Nominees", nomineeAnime.size))
            nomineeAnime.forEachIndexed { i, anime -> items.add(CatItem.Tile(NomineeRow(anime, 1, ""), i + 1)) }
        }

        val rest = sorted.filter { rank(it) >= 2 }
        if (rest.isNotEmpty()) {
            items.add(CatItem.Section(if (g != null) "$g anime from $year" else "All anime from $year", rest.size))
            rest.forEach { anime ->
                val r = rank(anime)
                val label = if (r == 2) (g ?: "") else ""
                items.add(CatItem.Tile(NomineeRow(anime, r, label), 0))
            }
        }
        adapter.notifyDataSetChanged()
    }

    private fun showOptions(anime: Anime) {
        val winner = Storage.getWinner(this, category, year)
        val isWinner = winner?.id == anime.id
        val nominees = Storage.getNominees(this, category, year).toMutableList()
        val isNominee = anime.id in nominees

        val hasMedia = category.contains("Opening", ignoreCase = true) || category.contains("Ending", ignoreCase = true)
        val options = mutableListOf<String>()
        
        if (hasMedia) {
            options.add("PLAY TRACK (ARCHIVE)")
            options.add("SEARCH YOUTUBE")
        }
        options.add(if (isNominee) "REMOVE NOMINATION" else "NOMINATE")
        options.add(if (isWinner) "REMOVE WINNER" else "MAKE WINNER")
        options.add("CANCEL")

        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_brutalist_menu)
        dialog.window?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        dialog.findViewById<TextView>(R.id.menuTitle).text = anime.title
        val container = dialog.findViewById<LinearLayout>(R.id.menuOptions)

        options.forEach { opt ->
            val btn = TextView(this)
            btn.text = opt
            btn.setTextColor(ContextCompat.getColor(this, R.color.ed_ivory))
            btn.textSize = 14f
            btn.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            btn.letterSpacing = 0.05f
            btn.setPadding(56, 48, 56, 48)
            btn.background = ContextCompat.getDrawable(this, R.drawable.bg_brutalist_touch)
            
            btn.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
dialog.dismiss()
                when (opt) {
                    "PLAY TRACK (ARCHIVE)" -> {
                        Toast.makeText(this, "EXTRACTING STREAM...", Toast.LENGTH_SHORT).show()
                        val type = if (category.contains("Ending", ignoreCase = true)) "ED" else "OP"
                        YouTubeStreamApi.fetchThemeStream(anime, type) { stream, err ->
                            if (stream != null) showPlayerSheet(stream.videoUrl, stream.audioUrl, stream.title)
                            else showDiagnosticReport(err ?: "UNKNOWN ERROR")
                        }
                    }
                    "SEARCH YOUTUBE" -> {
                        val suffix = if (category.contains("Ending", ignoreCase = true)) "ending" else "opening"
                        val query = "${anime.title} anime $suffix"
                        
                        try {
                            // The custom scheme bypasses domain verification and hooks directly into Modded APKs
                            val uri = Uri.parse("vnd.youtube://results?search_query=" + Uri.encode(query))
                            val intent = Intent(Intent.ACTION_VIEW, uri)
                            // Force Android to show the App Chooser if multiple YouTube variants intercept the scheme
                            startActivity(Intent.createChooser(intent, "Open via..."))
                        } catch (e: Exception) {
                            // Fallback to web browser if both are missing
                            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query)))
                            startActivity(webIntent)
                        }
                    }
                    "REMOVE NOMINATION" -> {
                        nominees.remove(anime.id)
                        if (isWinner) Storage.setWinner(this, category, null, year)
                        Storage.saveNominees(this, category, nominees, year)
                        refresh()
                    }
                    "NOMINATE" -> {
                        nominees.add(anime.id)
                        Storage.saveNominees(this, category, nominees, year)
                        refresh()
                    }
                    "REMOVE WINNER" -> {
                        Storage.setWinner(this, category, null, year)
                        refresh()
                    }
                    "MAKE WINNER" -> {
                        if (!isNominee) nominees.add(anime.id)
                        Storage.saveNominees(this, category, nominees, year)
                        Storage.setWinner(this, category, anime.id, year)
                        refresh()
                    }
                }
            }
            container.addView(btn)
            
            if (opt != options.last()) {
                val line = View(this)
                line.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
                line.setBackgroundColor(ContextCompat.getColor(this, R.color.ed_line))
                container.addView(line)
            }
        }
        dialog.show()
    }

    private fun showDiagnosticReport(message: String) {
        val errDialog = Dialog(this)
        errDialog.setContentView(R.layout.dialog_brutalist_menu)
        errDialog.window?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        errDialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        
        errDialog.findViewById<TextView>(R.id.menuTitle).text = "SERVER OUTAGE"
        errDialog.findViewById<TextView>(R.id.menuTitle).setTextColor(ContextCompat.getColor(this, R.color.ed_dim))
        
        val msg = TextView(this)
        msg.text = message
        msg.setTextColor(ContextCompat.getColor(this, R.color.ed_ivory))
        msg.textSize = 14f
        msg.typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
        msg.setPadding(56, 48, 56, 48)
        
        errDialog.findViewById<LinearLayout>(R.id.menuOptions).addView(msg)
        errDialog.show()
    }

    @OptIn(UnstableApi::class)
    private fun showPlayerSheet(videoUrl: String, audioUrl: String?, trackName: String) {
        playerSheet.visibility = View.VISIBLE
        playerSheet.translationY = resources.displayMetrics.heightPixels.toFloat()
        
        playerSheet.animate()
            .translationY(0f)
            .setDuration(450)
            .setInterpolator(FastOutSlowInInterpolator())
            .start()

        playerTrackName.text = trackName.uppercase()
        
        if (player == null) {
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 50_000, 1_500, 3_000)
                .build()
            player = ExoPlayer.Builder(this)
                .setLoadControl(loadControl)
                .build()
            exoPlayerView.player = player
            player?.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (player?.playbackState != Player.STATE_BUFFERING) {
                        btnPlayPause.text = if (isPlaying) "II PAUSE" else "► PLAY"
                    }
                }
                override fun onPlaybackStateChanged(state: Int) {
                    btnPlayPause.text = when {
                        state == Player.STATE_BUFFERING -> "BUFFERING..."
                        player?.isPlaying == true -> "II PAUSE"
                        else -> "► PLAY"
                    }
                }
            })
        }

        val dataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

        if (audioUrl != null) {
            val videoSource = ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(MediaItem.fromUri(videoUrl))
            val audioSource = ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(MediaItem.fromUri(audioUrl))
            player?.setMediaSource(MergingMediaSource(videoSource, audioSource))
        } else {
            val singleSource = ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(MediaItem.fromUri(videoUrl))
            player?.setMediaSource(singleSource)
        }
        player?.prepare()
        player?.play()
        handler.post(updateProgressAction)

        var startY = 0f
        playerSheet.setOnTouchListener { v, event ->
            when (event.action) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
                    true
                }
                android.view.MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - startY
                    if (dy > 0) playerSheet.translationY = dy
                    true
                }
                android.view.MotionEvent.ACTION_UP -> {
                    if (playerSheet.translationY > 250f) {
                        hidePlayerSheet()
                    } else {
                        playerSheet.animate().translationY(0f).setDuration(250).setInterpolator(FastOutSlowInInterpolator()).start()
                    }
                    true
                }
                else -> false
            }
        }

    }

    private fun hidePlayerSheet() {
        player?.pause()
        playerSheet.animate()
            .translationY(playerSheet.height.toFloat())
            .setDuration(350)
            .setInterpolator(FastOutSlowInInterpolator())
            .withEndAction { 
                playerSheet.visibility = View.INVISIBLE 
                player?.stop()
                handler.removeCallbacks(updateProgressAction)
            }
            .start()
    }

    private fun updateProgress() {
        player?.let {
            val pos = it.currentPosition.coerceAtLeast(0L)
            val dur = it.duration
            if (dur > 0) {
                if (!isSeeking) {
                    playerProgress.progress = ((pos * 1000) / dur).toInt()
                    playerTimeText.text = "${formatTime(pos)} / ${formatTime(dur)}"
                }
            } else {
                playerTimeText.text = "LOADING..."
            }
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val m = totalSec / 60
        val s = totalSec % 60
        return String.format("%02d:%02d", m, s)
    }

    override fun onDestroy() {
        super.onDestroy()
        player?.release()
        player = null
        handler.removeCallbacks(updateProgressAction)
    }
}
