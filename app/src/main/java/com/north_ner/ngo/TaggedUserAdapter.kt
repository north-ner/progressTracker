package com.north_ner.ngo

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class TaggedUserAdapter(private var users: List<TaggedUser>) :
    RecyclerView.Adapter<TaggedUserAdapter.UserViewHolder>() {

    inner class UserViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvName: TextView = itemView.findViewById(R.id.tvName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UserViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_tagged_user, parent, false)
        return UserViewHolder(view)
    }

    override fun onBindViewHolder(holder: UserViewHolder, position: Int) {
        holder.tvName.text = users[position].displayName
    }

    override fun getItemCount(): Int = users.size

    fun updateList(newUsers: List<TaggedUser>) {
        users = newUsers
        notifyDataSetChanged()
    }
}
