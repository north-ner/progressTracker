package com.north_ner.ngo

import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class SessionAdapter(
    private val sessions: MutableList<Session>,
    private val currentUserId: String,
    private val onAction: (Session, Action) -> Unit
) : RecyclerView.Adapter<SessionAdapter.SessionVH>() {

    enum class Action { OPEN, MARK_COMPLETE }

    inner class SessionVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvTitle: TextView = itemView.findViewById(R.id.tvTitle)
        val tvDescription: TextView = itemView.findViewById(R.id.tvDescription)
        val tvDate: TextView = itemView.findViewById(R.id.tvDate)
        val tvBadge: TextView = itemView.findViewById(R.id.tvBadge)
        val rvImages: RecyclerView = itemView.findViewById(R.id.rvImages)
        val btnMarkCompleted: Button = itemView.findViewById(R.id.btnMarkCompleted)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SessionVH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_session, parent, false)
        return SessionVH(v)
    }

    override fun onBindViewHolder(holder: SessionVH, position: Int) {
        val s = sessions[position]

        holder.tvTitle.text = s.title
        holder.tvDescription.text = s.description
        holder.tvDate.text = DateFormat.format("dd MMM yyyy, HH:mm", s.updatedAt)

        // Badge visibility and background
        if (s.status == "in_progress") {
            holder.tvBadge.visibility = View.VISIBLE
            holder.tvBadge.text = "In Progress"
            holder.tvBadge.setBackgroundResource(R.drawable.status_placeholder_orange)
        } else if (s.status == "completed") {
            holder.tvBadge.visibility = View.VISIBLE
            holder.tvBadge.text = "COMPLETED"
            holder.tvBadge.setBackgroundResource(R.drawable.status_placeholder_green)
        } else {
            holder.tvBadge.visibility = View.GONE
        }

        // Images horizontal list (pass context from holder.itemView)
        holder.rvImages.layoutManager = LinearLayoutManager(holder.itemView.context, LinearLayoutManager.HORIZONTAL, false)
        holder.rvImages.adapter = ImageAdapter(s.imageUrls.toMutableList(), holder.itemView.context)


        // Mark completed button visibility
        if (s.creatorId == currentUserId && s.status == "in_progress") {
            holder.btnMarkCompleted.visibility = View.VISIBLE
            holder.btnMarkCompleted.setOnClickListener { onAction(s, Action.MARK_COMPLETE) }
        } else {
            holder.btnMarkCompleted.visibility = View.GONE
        }

        // Open session detail on card click
        holder.itemView.setOnClickListener { onAction(s, Action.OPEN) }
    }

    override fun getItemCount(): Int = sessions.size
}
