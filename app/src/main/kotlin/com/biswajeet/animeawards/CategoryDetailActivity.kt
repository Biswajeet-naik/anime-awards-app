package com.biswajeet.animeawards

import android.app.Dialog
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

class CategoryDetailActivity : AppCompatActivity() {

    private lateinit var category: String
    private lateinit var adapter: NomineeAdapter
    private var year = 0
    private var number = -1
    private var allAnime: List<Anime> = emptyList()
    private val items = mutableListOf<CatItem>()
    private var genre: String? = null

    private lateinit var playerSheet: LinearLayout
    private lateinit var videoContainer: FrameLayout
    private lateinit var portraitDeck: LinearLayout
    private lateinit var exoPlayerView: PlayerView
    private lateinit var playerProgress: SeekBar
    private lateinit var playerTrackName: TextView
    private lateinit var playerTimeText: TextView
    private lateinit var btnRewind: TextView
    private lateinit var btnPlayPause: TextView
    private lateinit var btnForward: TextView
    private lateinit var btnFullscreen: TextView
    private lateinit var btnClosePlayer: TextView
    private lateinit var btnPrevTrack: TextView
    private lateinit var btnAutoPlay: TextView
    private lateinit var btnNextTrack: TextView
    private lateinit var telemetryStatus: TextView
    private lateinit var queuePositionText: TextView
    private lateinit var telemetrySpec: TextView
    private lateinit var seekFlashText: TextView

    private lateinit var landscapeHud: FrameLayout
    private lateinit var fsTrackName: TextView
    private lateinit var fsTimeText: TextView
    private lateinit var fsProgress: SeekBar
    private lateinit var fsBtnRewind: TextView
    private lateinit var fsBtnPlayPause: TextView
    private lateinit var fsBtnForward: TextView
    private lateinit var fsBtnNext: TextView
    private lateinit var fsBtnExit: TextView

    private var isSeeking = false
    private var isFullscreen = false
    private var portraitVideoHeight = 220
    private var savedTopInset = 0
    private var savedBottomInset = 0
    private var currentQualityTag = "720P"
    private var lastScrubBucket = -1

    private var playQueue: List<Anime> = emptyList()
    private var currentQueueIndex = -1
    private var autoAdvance = true
    private var playRequestToken = 0
    private var prefetchedForIndex = -1

    private val hideFlashAction = Runnable { seekFlashText.visibility = View.GONE }
    private val hideHudAction = Runnable {
        if (isFullscreen) landscapeHud.visibility = View.GONE
    }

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
        recycler.setHasFixedSize(true)
        recycler.setItemViewCacheSize(20)

        playerSheet = findViewById(R.id.playerSheet)
        videoContainer = findViewById(R.id.videoContainer)
        portraitDeck = findViewById(R.id.portraitDeck)
        exoPlayerView = findViewById(R.id.exoPlayerView)
        playerProgress = findViewById(R.id.playerProgress)
        playerTrackName = findViewById(R.id.playerTrackName)
        playerTimeText = findViewById(R.id.playerTimeText)
        btnRewind = findViewById(R.id.btnRewind)
        btnPlayPause = findViewById(R.id.btnPlayPause)
        btnForward = findViewById(R.id.btnForward)
        btnFullscreen = findViewById(R.id.btnFullscreen)
        btnClosePlayer = findViewById(R.id.btnClosePlayer)
        btnPrevTrack = findViewById(R.id.btnPrevTrack)
        btnAutoPlay = findViewById(R.id.btnAutoPlay)
        btnNextTrack = findViewById(R.id.btnNextTrack)
        telemetryStatus = findViewById(R.id.telemetryStatus)
        queuePositionText = findViewById(R.id.queuePositionText)
        telemetrySpec = findViewById(R.id.telemetrySpec)
        seekFlashText = findViewById(R.id.seekFlashText)

        landscapeHud = findViewById(R.id.landscapeHud)
        fsTrackName = findViewById(R.id.fsTrackName)
        fsTimeText = findViewById(R.id.fsTimeText)
        fsProgress = findViewById(R.id.fsProgress)
        fsBtnRewind = findViewById(R.id.fsBtnRewind)
        fsBtnPlayPause = findViewById(R.id.fsBtnPlayPause)
        fsBtnForward = findViewById(R.id.fsBtnForward)
        fsBtnNext = findViewById(R.id.fsBtnNext)
        fsBtnExit = findViewById(R.id.fsBtnExit)

        // Lock portrait video frame to exact 16:9 using the shorter screen edge
        val shortEdge = minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        portraitVideoHeight = (shortEdge * 9) / 16
        val vp = videoContainer.layoutParams
        vp.height = portraitVideoHeight
        videoContainer.layoutParams = vp

        category = intent.getStringExtra("category") ?: "Award"
        year = intent.getIntExtra("year", Storage.currentYear())
        number = intent.getIntExtra("number", -1)
        genre = Storage.getGenreForCategory(this, category)

        val yearAnime = Storage.getAnimeForYear(this, year)
        allAnime = if (genre != null) {
            yearAnime.filter { a -> a.genres.any { it.equals(genre, ignoreCase = true) } }
        } else {
            yearAnime
        }

        val listBasePadding = recycler.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            savedTopInset = bars.top
            savedBottomInset = bars.bottom
            if (isFullscreen) {
                root.setPadding(0, 0, 0, 0)
                playerSheet.setPadding(0, 0, 0, 0)
            } else {
                root.setPadding(0, bars.top, 0, 0)
                bottomDock.setPadding(0, 0, 0, bars.bottom)
                playerSheet.setPadding(0, 0, 0, bars.bottom)
            }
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

        findViewById<View>(R.id.backButton).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            finish()
        }

        btnClosePlayer.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            hidePlayerSheet()
        }

        btnPrevTrack.setOnClickListener {
            if (playQueue.size <= 1) return@setOnClickListener
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            val prevIdx = (currentQueueIndex - 1 + playQueue.size) % playQueue.size
            loadQueueIndex(prevIdx)
        }

        btnNextTrack.setOnClickListener {
            if (playQueue.size <= 1) return@setOnClickListener
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            val nextIdx = (currentQueueIndex + 1) % playQueue.size
            loadQueueIndex(nextIdx)
        }

        fsBtnNext.setOnClickListener {
            if (playQueue.size <= 1) return@setOnClickListener
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            val nextIdx = (currentQueueIndex + 1) % playQueue.size
            loadQueueIndex(nextIdx)
            scheduleHudHide()
        }

        btnAutoPlay.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            autoAdvance = !autoAdvance
            renderAutoButton()
        }
        renderAutoButton()

        btnRewind.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            player?.let { p -> p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L)) }
        }

        btnForward.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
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
                        val bucket = (target / 5_000L).toInt()
                        if (bucket != lastScrubBucket) {
                            lastScrubBucket = bucket
                            seekBar?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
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

        fsProgress.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isSeeking = true
                exoPlayerView.keepScreenOn = false
                handler.removeCallbacks(hideHudAction)
                handler.removeCallbacks(hideFlashAction)
            }
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    val dur = player?.duration ?: 0L
                    if (dur > 0) {
                        val target = (dur * progress) / 1000L
                        val t = "${formatTime(target)} / ${formatTime(dur)}"
                        playerTimeText.text = t
                        fsTimeText.text = t
                        val bucket = (target / 5_000L).toInt()
                        if (bucket != lastScrubBucket) {
                            lastScrubBucket = bucket
                            seekBar?.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                    }
                }
            }
            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                val dur = player?.duration ?: 0L
                if (dur > 0 && seekBar != null) {
                    player?.seekTo((dur * seekBar.progress) / 1000L)
                }
                isSeeking = false
                scheduleHudHide()
            }
        })

        btnFullscreen.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            enterFullscreen()
        }

        fsBtnExit.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            exitFullscreen()
        }

        btnPlayPause.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            if (player?.isPlaying == true) player?.pause() else player?.play()
        }

        fsBtnPlayPause.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            if (player?.isPlaying == true) player?.pause() else player?.play()
            scheduleHudHide()
        }

        fsBtnRewind.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            player?.let { p -> p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L)) }
            scheduleHudHide()
        }

        fsBtnForward.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            player?.let { p ->
                val maxPos = if (p.duration > 0) p.duration else Long.MAX_VALUE
                p.seekTo((p.currentPosition + 10_000L).coerceAtMost(maxPos))
            }
            scheduleHudHide()
        }

        val videoGestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (isFullscreen) {
                    if (landscapeHud.visibility == View.VISIBLE) {
                        landscapeHud.visibility = View.GONE
                        handler.removeCallbacks(hideHudAction)
                    } else {
                        landscapeHud.visibility = View.VISIBLE
                        scheduleHudHide()
                    }
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                val isLeft = e.x < (videoContainer.width / 2f)
                videoContainer.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                player?.let { p ->
                    if (isLeft) {
                        p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L))
                        showSeekFlash("« -10S")
                    } else {
                        val maxPos = if (p.duration > 0) p.duration else Long.MAX_VALUE
                        p.seekTo((p.currentPosition + 10_000L).coerceAtMost(maxPos))
                        showSeekFlash("+10S »")
                    }
                }
                if (isFullscreen && landscapeHud.visibility == View.VISIBLE) scheduleHudHide()
                return true
            }
        })

        videoContainer.setOnTouchListener { _, event ->
            videoGestureDetector.onTouchEvent(event)
            true
        }

        var startY = 0f
        playerSheet.setOnTouchListener { v, event ->
            if (isFullscreen) return@setOnTouchListener false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - startY
                    if (dy > 0) playerSheet.translationY = dy
                    true
                }
                MotionEvent.ACTION_UP -> {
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

        refresh()
    }

    private fun currentThemeType(): String =
        if (category.contains("Ending", ignoreCase = true)) "ED" else "OP"

    private fun renderAutoButton() {
        btnAutoPlay.text = if (autoAdvance) "AUTO: ON" else "AUTO: OFF"
        btnAutoPlay.setTextColor(
            ContextCompat.getColor(this, if (autoAdvance) R.color.te_orange else R.color.ed_dim)
        )
    }

    private fun buildPlaybackQueue(startAnime: Anime): List<Anime> {
        val eligibleIds = allAnime.mapTo(HashSet()) { it.id }
        val nominees = Storage.getNominees(this, category, year).filter { it in eligibleIds }
        val winner = Storage.getWinner(this, category, year)?.takeIf { it.id in eligibleIds }

        val curated = linkedMapOf<Int, Anime>()
        if (winner != null) curated[winner.id] = winner
        nominees.forEach { id ->
            allAnime.firstOrNull { it.id == id }?.let { curated[it.id] = it }
        }

        if (curated.size >= 2 && startAnime.id in curated) {
            return curated.values.toList()
        }

        val full = linkedMapOf<Int, Anime>()
        curated.values.forEach { full[it.id] = it }
        allAnime.forEach { full[it.id] = it }
        return full.values.toList().ifEmpty { listOf(startAnime) }
    }

    private fun startQueuePlayback(startAnime: Anime) {
        playQueue = buildPlaybackQueue(startAnime)
        val idx = playQueue.indexOfFirst { it.id == startAnime.id }.coerceAtLeast(0)

        if (playerSheet.visibility != View.VISIBLE) {
            playerSheet.visibility = View.VISIBLE
            playerSheet.translationY = resources.displayMetrics.heightPixels.toFloat()
            playerSheet.animate()
                .translationY(0f)
                .setDuration(400)
                .setInterpolator(FastOutSlowInInterpolator())
                .start()
        }

        loadQueueIndex(idx)
    }

    private fun loadQueueIndex(index: Int) {
        if (playQueue.isEmpty()) return
        val safeIdx = index.coerceIn(0, playQueue.lastIndex)
        currentQueueIndex = safeIdx
        prefetchedForIndex = -1
        val token = ++playRequestToken
        val anime = playQueue[safeIdx]

        val hasMulti = playQueue.size > 1
        btnPrevTrack.isEnabled = hasMulti
        btnNextTrack.isEnabled = hasMulti
        fsBtnNext.isEnabled = hasMulti
        btnPrevTrack.alpha = if (hasMulti) 1f else 0.3f
        btnNextTrack.alpha = if (hasMulti) 1f else 0.3f
        fsBtnNext.alpha = if (hasMulti) 1f else 0.3f
        queuePositionText.text = "%02d / %02d".format(safeIdx + 1, playQueue.size)

        val fallbackTitle = anime.title.uppercase()
        playerTrackName.text = fallbackTitle
        fsTrackName.text = fallbackTitle
        playerTimeText.text = "LOADING..."
        fsTimeText.text = "LOADING..."
        playerProgress.progress = 0
        playerProgress.secondaryProgress = 0
        fsProgress.progress = 0
        fsProgress.secondaryProgress = 0
        telemetryStatus.text = "◌ EXTRACT"
        telemetryStatus.setTextColor(ContextCompat.getColor(this, R.color.te_orange))
        telemetrySpec.text = "FETCHING ${currentThemeType()}..."

        player?.pause()
        handler.removeCallbacks(updateProgressAction)

        YouTubeStreamApi.fetchThemeStream(anime, currentThemeType()) { stream, err ->
            if (token != playRequestToken || playerSheet.visibility != View.VISIBLE) return@fetchThemeStream
            if (stream != null) {
                playStreamInSheet(
                    videoUrl = stream.videoUrl,
                    audioUrl = stream.audioUrl,
                    trackName = cleanTrackTitle(stream.title, anime.title),
                    qualityTag = stream.qualityTag
                )
            } else {
                telemetryStatus.text = "✕ ERR"
                telemetryStatus.setTextColor(ContextCompat.getColor(this, R.color.te_orange))
                telemetrySpec.text = (err ?: "STREAM ERROR").take(34)
                playerTimeText.text = "FAILED"
                fsTimeText.text = "FAILED"
            }
        }
    }

    private fun removeWinner() {
        Storage.setWinner(this, category, null, year)
        refresh()
    }

    private fun refresh() {
        val eligibleIds = allAnime.map { it.id }.toSet()
        val nominees = Storage.getNominees(this, category, year).filter { it in eligibleIds }
        val winner = Storage.getWinner(this, category, year)?.takeIf { it.id in eligibleIds }
        val notes = Storage.getAwardNotes(this, category, year)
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
        items.add(CatItem.Winner(winner, winner?.let { notes[it.id] }))

        val hint = when {
            allAnime.isEmpty() -> if (g != null) "No $g anime from $year in your list yet." else "No anime from $year in your list yet."
            else -> "Tap an anime from $year to nominate, add a note, or pick the winner."
        }
        items.add(CatItem.Note(hint))

        val nomineeAnime = sorted.filter { rank(it) == 1 }
        if (nomineeAnime.isNotEmpty()) {
            items.add(CatItem.Section(if (winner != null) "Other nominees" else "Nominees", nomineeAnime.size))
            nomineeAnime.forEachIndexed { i, anime ->
                items.add(CatItem.Tile(NomineeRow(anime, 1, "", notes[anime.id]), i + 1))
            }
        }

        val rest = sorted.filter { rank(it) >= 2 }
        if (rest.isNotEmpty()) {
            items.add(CatItem.Section(if (g != null) "$g anime from $year" else "All anime from $year", rest.size))
            rest.forEach { anime ->
                val r = rank(anime)
                val label = if (r == 2) (g ?: "") else ""
                items.add(CatItem.Tile(NomineeRow(anime, r, label, notes[anime.id]), 0))
            }
        }
        adapter.notifyDataSetChanged()
    }

    private fun showAwardNoteDialog(anime: Anime) {
        val dialog = Dialog(this)
        dialog.setContentView(R.layout.dialog_award_note)
        dialog.window?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        val kicker = dialog.findViewById<TextView>(R.id.awardNoteKicker)
        val title = dialog.findViewById<TextView>(R.id.awardNoteTitle)
        val input = dialog.findViewById<EditText>(R.id.awardNoteInput)
        val clearBtn = dialog.findViewById<TextView>(R.id.awardNoteClear)
        val cancelBtn = dialog.findViewById<TextView>(R.id.awardNoteCancel)
        val saveBtn = dialog.findViewById<TextView>(R.id.awardNoteSave)

        val existing = Storage.getAwardNote(this, category, anime.id, year) ?: ""
        kicker.text = "${category.uppercase()} / $year"
        title.text = anime.title.uppercase()
        input.setText(existing)
        input.setSelection(input.text.length)

        clearBtn.alpha = if (existing.isNotEmpty()) 1f else 0.35f
        clearBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            Storage.setAwardNote(this, category, anime.id, null, year)
            dialog.dismiss()
            refresh()
        }

        cancelBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            dialog.dismiss()
        }

        saveBtn.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            Storage.setAwardNote(this, category, anime.id, input.text.toString(), year)
            dialog.dismiss()
            refresh()
        }

        dialog.show()
    }

    private fun showOptions(anime: Anime) {
        val winner = Storage.getWinner(this, category, year)
        val isWinner = winner?.id == anime.id
        val nominees = Storage.getNominees(this, category, year).toMutableList()
        val isNominee = anime.id in nominees
        val hasNote = !Storage.getAwardNote(this, category, anime.id, year).isNullOrBlank()

        val hasMedia = category.contains("Opening", ignoreCase = true) || category.contains("Ending", ignoreCase = true)
        val options = mutableListOf<String>()

        if (hasMedia) {
            options.add("PLAY TRACK (ARCHIVE)")
            options.add("SEARCH YOUTUBE")
        }
        options.add(if (isNominee) "REMOVE NOMINATION" else "NOMINATE")
        options.add(if (isWinner) "REMOVE WINNER" else "MAKE WINNER")
        options.add(if (hasNote) "EDIT AWARD NOTE" else "ADD AWARD NOTE")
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

            btn.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                dialog.dismiss()
                when (opt) {
                    "PLAY TRACK (ARCHIVE)" -> {
                        startQueuePlayback(anime)
                    }
                    "SEARCH YOUTUBE" -> {
                        val suffix = if (category.contains("Ending", ignoreCase = true)) "ending" else "opening"
                        val query = "${anime.title} anime $suffix"

                        try {
                            val uri = Uri.parse("vnd.youtube://results?search_query=" + Uri.encode(query))
                            val intent = Intent(Intent.ACTION_VIEW, uri)
                            startActivity(Intent.createChooser(intent, "Open via..."))
                        } catch (e: Exception) {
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
                        it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        if (!isNominee) nominees.add(anime.id)
                        Storage.saveNominees(this, category, nominees, year)
                        Storage.setWinner(this, category, anime.id, year)
                        refresh()
                    }
                    "ADD AWARD NOTE", "EDIT AWARD NOTE" -> {
                        showAwardNoteDialog(anime)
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

    @OptIn(UnstableApi::class)
    private fun playStreamInSheet(videoUrl: String, audioUrl: String?, trackName: String, qualityTag: String = "720P") {
        val upperTitle = trackName.uppercase()
        playerTrackName.text = upperTitle
        fsTrackName.text = upperTitle
        currentQualityTag = qualityTag
        telemetrySpec.text = "$currentQualityTag  •  BUF 0%"

        if (player == null) {
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(45_000, 120_000, 3_000, 5_000)
                .build()
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()
            player = ExoPlayer.Builder(this)
                .setLoadControl(loadControl)
                .setAudioAttributes(audioAttrs, true)
                .setHandleAudioBecomingNoisy(true)
                .build()
            exoPlayerView.player = player
            player?.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    updatePlayPauseLabel()
                }
                override fun onPlaybackStateChanged(state: Int) {
                    updatePlayPauseLabel()
                    if (state == Player.STATE_ENDED && autoAdvance && playQueue.size > 1 && playerSheet.visibility == View.VISIBLE) {
                        val nextIdx = (currentQueueIndex + 1) % playQueue.size
                        loadQueueIndex(nextIdx)
                    }
                }
            })
        }

        val dataSourceFactory = MediaCache.buildDataSourceFactory(this)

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
        handler.removeCallbacks(updateProgressAction)
        handler.post(updateProgressAction)
    }

    private fun hidePlayerSheet() {
        playRequestToken++
        if (isFullscreen) exitFullscreen()
        player?.pause()
        val slideOut = playerSheet.height.toFloat().coerceAtLeast(800f)
        playerSheet.animate()
            .translationY(slideOut)
            .setDuration(320)
            .setInterpolator(FastOutSlowInInterpolator())
            .withEndAction {
                playerSheet.visibility = View.GONE
                player?.release()
                player = null
                exoPlayerView.player = null
                handler.removeCallbacks(updateProgressAction)
                handler.removeCallbacks(hideHudAction)
            }
            .start()
    }

    private fun updatePlayPauseLabel() {
        val isBuf = player?.playbackState == Player.STATE_BUFFERING
        val isPlaying = player?.isPlaying == true
        val label = when {
            isBuf -> "•••\nLOAD"
            isPlaying -> "II\nPAUSE"
            else -> "►\nPLAY"
        }
        btnPlayPause.text = label
        fsBtnPlayPause.text = label

        val bgRes = if (isPlaying) R.drawable.bg_te_pad else R.drawable.bg_te_orange_pad
        val textCol = ContextCompat.getColor(this, if (isPlaying) R.color.te_orange else R.color.ed_charcoal)
        btnPlayPause.setBackgroundResource(bgRes)
        btnPlayPause.setTextColor(textCol)
        fsBtnPlayPause.setBackgroundResource(bgRes)
        fsBtnPlayPause.setTextColor(textCol)

        exoPlayerView.keepScreenOn = isPlaying || isBuf

        telemetryStatus.text = when {
            isBuf -> "◌ LOAD"
            isPlaying -> "● LIVE"
            else -> "■ PAUSED"
        }
        telemetryStatus.setTextColor(
            ContextCompat.getColor(this, if (isPlaying || isBuf) R.color.te_orange else R.color.ed_dim)
        )
    }

    private fun showSeekFlash(text: String) {
        handler.removeCallbacks(hideFlashAction)
        seekFlashText.text = text
        seekFlashText.visibility = View.VISIBLE
        handler.postDelayed(hideFlashAction, 600L)
    }

    private fun enterFullscreen() {
        isFullscreen = true
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())

        findViewById<View>(R.id.detailRoot).setPadding(0, 0, 0, 0)
        playerSheet.setPadding(0, 0, 0, 0)
        portraitDeck.visibility = View.GONE

        val sp = playerSheet.layoutParams
        sp.height = ViewGroup.LayoutParams.MATCH_PARENT
        playerSheet.layoutParams = sp

        val vp = videoContainer.layoutParams
        vp.height = ViewGroup.LayoutParams.MATCH_PARENT
        videoContainer.layoutParams = vp

        landscapeHud.visibility = View.VISIBLE
        scheduleHudHide()
    }

    private fun exitFullscreen() {
        isFullscreen = false
        handler.removeCallbacks(hideHudAction)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())

        landscapeHud.visibility = View.GONE
        portraitDeck.visibility = View.VISIBLE
        findViewById<View>(R.id.detailRoot).setPadding(0, savedTopInset, 0, 0)
        playerSheet.setPadding(0, 0, 0, savedBottomInset)

        val vp = videoContainer.layoutParams
        vp.height = portraitVideoHeight
        videoContainer.layoutParams = vp
    }

    private fun scheduleHudHide() {
        handler.removeCallbacks(hideHudAction)
        handler.postDelayed(hideHudAction, 2500L)
    }

    private fun cleanTrackTitle(raw: String, fallback: String): String {
        val cleaned = raw
            .replace(Regex("""[「『【\[(][^」』】\])]*?(4k|24fps|60fps|hd|uhd|creditless|ncop|nced|official|audio|mv|sub|dub|eng|jp)[^」』】\])]*?[」』】\])]?""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim(' ', '-', '|', '/', ':')
        return if (cleaned.length >= 3) cleaned else fallback
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        when {
            isFullscreen -> exitFullscreen()
            playerSheet.visibility == View.VISIBLE -> hidePlayerSheet()
            else -> super.onBackPressed()
        }
    }

    private fun updateProgress() {
        player?.let {
            val pos = it.currentPosition.coerceAtLeast(0L)
            val dur = it.duration
            if (dur > 0) {
                val bufProg = ((it.bufferedPosition.coerceAtLeast(0L) * 1000) / dur).toInt().coerceIn(0, 1000)
                playerProgress.secondaryProgress = bufProg
                fsProgress.secondaryProgress = bufProg
                telemetrySpec.text = "$currentQualityTag  •  BUF ${it.bufferedPercentage}%"

                // Silently preload the next nominee's OP/ED once past halfway or <= 25s left
                if (playQueue.size > 1 && prefetchedForIndex != currentQueueIndex && (pos >= dur / 2 || (dur - pos) <= 25_000L)) {
                    prefetchedForIndex = currentQueueIndex
                    val nextIdx = (currentQueueIndex + 1) % playQueue.size
                    YouTubeStreamApi.prefetchThemeStream(playQueue[nextIdx], currentThemeType())
                }

                if (!isSeeking) {
                    val prog = ((pos * 1000) / dur).toInt()
                    val t = "${formatTime(pos)} / ${formatTime(dur)}"
                    playerProgress.progress = prog
                    fsProgress.progress = prog
                    playerTimeText.text = t
                    fsTimeText.text = t
                }
            } else {
                playerTimeText.text = "LOADING..."
                fsTimeText.text = "LOADING..."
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
        playRequestToken++
        player?.release()
        player = null
        handler.removeCallbacks(updateProgressAction)
        handler.removeCallbacks(hideHudAction)
        handler.removeCallbacks(hideFlashAction)
    }
}
