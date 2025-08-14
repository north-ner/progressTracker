package com.north_ner.ngo

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.tabs.TabLayout
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import java.text.SimpleDateFormat
import java.util.*

// Import the Session and TaggedUser models from SessionModel.kt
import com.north_ner.ngo.Session
import com.north_ner.ngo.TaggedUser

class ViewSessionsActivity : AppCompatActivity() {

    private lateinit var tabLayout: TabLayout
    private lateinit var recyclerView: RecyclerView
    private lateinit var adapter: SessionsAdapter
    private val db = FirebaseFirestore.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_view_sessions)

        tabLayout = findViewById(R.id.tabLayout)
        recyclerView = findViewById(R.id.rvSessions)

        adapter = SessionsAdapter(emptyList()) { session ->
            val intent = Intent(this, SessionDetailActivity::class.java)
            intent.putExtra("sessionId", session.id)
            startActivity(intent)
        }
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        tabLayout.addTab(tabLayout.newTab().setText("In Progress"))
        tabLayout.addTab(tabLayout.newTab().setText("Completed"))

        loadSessions("in_progress")

        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                val status = if (tab.position == 0) "in_progress" else "completed"
                loadSessions(status)
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun loadSessions(status: String) {
        db.collection("sessions")
            .whereEqualTo("status", status)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .get()
            .addOnSuccessListener { snapshot ->
                // Manually parse each document to Session, explicitly setting id from doc.id
                val list = snapshot.documents.mapNotNull { doc ->
                    val updatedAtMillis = (doc.get("updatedAt") as? com.google.firebase.Timestamp)?.toDate()?.time
                        ?: System.currentTimeMillis()
                    val title = doc.getString("title") ?: ""
                    val description = doc.getString("description") ?: ""
                    val status = doc.getString("status") ?: ""
                    val creatorId = doc.getString("creatorId") ?: ""
                    val imageUrls = doc.get("imageUrls") as? List<String> ?: emptyList()
                    val taggedUsersRaw = doc.get("taggedUsers") as? List<Map<String, Any>> ?: emptyList()
                    val taggedUsers = taggedUsersRaw.map {
                        TaggedUser(
                            id = it["id"] as? String ?: "",
                            displayName = it["displayName"] as? String ?: ""
                        )
                    }
                    Session(
                        id = doc.id,
                        title = title,
                        description = description,
                        updatedAt = updatedAtMillis,
                        status = status,
                        creatorId = creatorId,
                        imageUrls = imageUrls,
                        taggedUsers = taggedUsers
                    )
                }
                adapter.updateSessions(list)
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to load sessions", Toast.LENGTH_SHORT).show()
            }
    }

}

// Adapter
class SessionsAdapter(
    private var sessions: List<Session>,
    private val onClick: (Session) -> Unit
) : RecyclerView.Adapter<SessionsAdapter.SessionViewHolder>() {

    inner class SessionViewHolder(v: android.view.View) : RecyclerView.ViewHolder(v) {
        val title: android.widget.TextView = v.findViewById(R.id.tvTitle)
        val status: android.widget.TextView = v.findViewById(R.id.tvStatus)
        val date: android.widget.TextView = v.findViewById(R.id.tvDate)
    }

    override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): SessionViewHolder {
        val v = android.view.LayoutInflater.from(parent.context)
            .inflate(R.layout.item_session, parent, false)
        return SessionViewHolder(v)
    }

    override fun onBindViewHolder(holder: SessionViewHolder, position: Int) {
        val session = sessions[position]
        holder.title.text = session.title
        holder.status.text = session.status.replace("_", " ").uppercase(Locale.getDefault())
        holder.date.text = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
            .format(Date(session.updatedAt))
        holder.itemView.setOnClickListener { onClick(session) }
    }

    override fun getItemCount() = sessions.size

    fun updateSessions(newSessions: List<Session>) {
        sessions = newSessions
        notifyDataSetChanged()
    }
}
