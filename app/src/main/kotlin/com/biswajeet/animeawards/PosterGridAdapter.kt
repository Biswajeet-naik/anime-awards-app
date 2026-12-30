package com.biswajeet.animeawards

import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import java.util.Locale

class PosterGridAdapter(
    private val items: List<Anime>,
    private val onEdit: (Anime) -> Unit = {},
    private val onRemove: (Anime) -> Unit
) : RecyclerView.Adapter<PosterGridAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val poster: ImageView = view.findViewById(R.id.poster)
        val scoreBadge: TextView = view.findViewById(R.id.scoreBadge)
        val title: TextView = view.findViewById(R.id.animeTitle)
        val genres: TextView = view.findViewById(R.id.animeGenres)
        val note: TextView = view.findViewById(R.id.animeNote)
        val remove: TextView = view.findViewById(R.id.removeButton)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_poster_card, parent, false)
        return ViewHolder(view)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val anime = items[position]
        holder.title.text = anime.title
        holder.genres.text = anime.genres.joinToString(" • ")
        Glide.with(holder.poster).load(anime.coverUrl).into(holder.poster)

        if (anime.score != null) {
            holder.scoreBadge.text = String.format(Locale.US, "%.1f", anime.score)
            holder.scoreBadge.visibility = View.VISIBLE
        } else {
            holder.scoreBadge.visibility = View.GONE
        }

        if (!anime.note.isNullOrBlank()) {
            holder.note.text = "— ${anime.note}"
            holder.note.visibility = View.VISIBLE
        } else {
            holder.note.visibility = View.GONE
        }

        holder.itemView.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
            }
            false
        }

        holder.itemView.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onEdit(anime)
        }

        holder.remove.setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onRemove(anime)
        }
    }

    override fun getItemCount() = items.size
}
