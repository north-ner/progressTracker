package com.north_ner.ngo

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.navigation.NavigationView
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import de.hdodenhof.circleimageview.CircleImageView

class CompletedSessionsActivity : BaseDrawerActivity() {

    private lateinit var rvCompleted: RecyclerView
    private lateinit var progressBar: ProgressBar
    private lateinit var adapter: SessionAdapter
    private val sessions = mutableListOf<Session>()

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private var currentUserId: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_completed_sessions)

        // Setup drawer with current menu item highlighted
        setupDrawer(R.id.nav_completed_sessions)

        // RecyclerView setup
        rvCompleted = findViewById(R.id.rvCompleted)
        progressBar = findViewById(R.id.progressBar)
        currentUserId = auth.currentUser?.uid ?: ""

        adapter = SessionAdapter(sessions, currentUserId) { session, action ->
            if (action == SessionAdapter.Action.OPEN) {
                val intent = Intent(this, SessionDetailActivity::class.java)
                intent.putExtra("sessionId", session.id)
                startActivity(intent)
            }
        }
        rvCompleted.layoutManager = LinearLayoutManager(this)
        rvCompleted.adapter = adapter

        loadCompletedSessions()
    }

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        // Use BaseDrawerActivity's drawer for navigation except override for any special case if needed
        return super.onNavigationItemSelected(item)
    }

    private fun loadCompletedSessions() {
        progressBar.visibility = View.VISIBLE
        if (currentUserId.isEmpty()) {
            Toast.makeText(this, "User not logged in", Toast.LENGTH_SHORT).show()
            progressBar.visibility = View.GONE
            return
        }

        val completedSet = mutableSetOf<Session>()

        fun parseDocument(doc: com.google.firebase.firestore.DocumentSnapshot): Session {
            val updatedAtMillis = doc.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()

            val beforeImages = doc.get("beforeImages") as? List<*> ?: emptyList<Any>()
            val afterImages = doc.get("afterImages") as? List<*> ?: emptyList<Any>()

            val images = mutableListOf<String>()
            beforeImages.filterIsInstance<String>().forEach { images.add(it) }
            afterImages.filterIsInstance<String>().forEach { images.add(it) }

            val tagged = (doc.get("taggedUsers") as? List<Map<String, Any>>)?.map {
                TaggedUser(
                    id = it["id"] as? String ?: it["uid"] as? String ?: "",
                    displayName = it["displayName"] as? String ?: it["name"] as? String ?: ""
                )
            } ?: emptyList()

            return Session(
                id = doc.id,
                title = doc.getString("title") ?: "",
                description = doc.getString("description") ?: "",
                updatedAt = updatedAtMillis,
                status = doc.getString("status") ?: "",
                creatorId = doc.getString("createdBy") ?: "",
                imageUrls = images,
                taggedUsers = tagged
            )
        }

        // Fetch completed sessions created by user
        db.collection("sessions")
            .whereEqualTo("status", "completed")
            .whereEqualTo("createdBy", currentUserId)
            .get()
            .addOnSuccessListener { snapshot ->
                snapshot.documents.forEach { doc -> completedSet.add(parseDocument(doc)) }

                // Fetch sessions where user is tagged
                db.collection("sessions")
                    .whereEqualTo("status", "completed")
                    .whereArrayContains("taggedUserIds", currentUserId)
                    .get()
                    .addOnSuccessListener { taggedSnapshot ->
                        taggedSnapshot.documents.forEach { doc -> completedSet.add(parseDocument(doc)) }
                        sessions.clear()
                        sessions.addAll(completedSet.sortedByDescending { it.updatedAt })
                        adapter.notifyDataSetChanged()
                        progressBar.visibility = View.GONE
                    }
                    .addOnFailureListener {
                        Toast.makeText(this, "Failed to load tagged sessions", Toast.LENGTH_SHORT).show()
                        progressBar.visibility = View.GONE
                    }
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to load created sessions", Toast.LENGTH_SHORT).show()
                progressBar.visibility = View.GONE
            }
    }

    override fun onBackPressed() {
        if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START)
        } else {
            super.onBackPressed()
        }
    }
}
