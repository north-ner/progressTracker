package com.north_ner.ngo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query

class HomeActivity : BaseDrawerActivity() {

    private val PERMISSION_REQUEST_CODE = 1001
    private val requiredPermissions = arrayOf(
        Manifest.permission.CAMERA,
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.ACCESS_FINE_LOCATION
    )

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private lateinit var rvSessions: RecyclerView
    private lateinit var adapter: SessionAdapter
    private val sessionsList = mutableListOf<Session>()
    private val sessionIdSet = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_home)

        // ✅ Setup drawer in one line, highlight current menu item
        setupDrawer(R.id.nav_in_progress_sessions)

        // Welcome text
        val tvWelcome: TextView = findViewById(R.id.tvWelcome)
        tvWelcome.text = "Welcome ${UserManager.displayName ?: "User"}!\nEmail: ${UserManager.email ?: ""}"

        // FAB create session
        val fabAdd: FloatingActionButton = findViewById(R.id.fabAddSession)
        fabAdd.setOnClickListener {
            startActivity(Intent(this, CreateSessionActivity::class.java))
        }

        // RecyclerView for sessions
        rvSessions = findViewById(R.id.rvSessions)
        adapter = SessionAdapter(sessionsList, auth.currentUser?.uid ?: "") { session, action ->
            when (action) {
                SessionAdapter.Action.OPEN -> {
                    startActivity(
                        Intent(this, SessionDetailActivity::class.java)
                            .putExtra("sessionId", session.id)
                    )
                }
                SessionAdapter.Action.MARK_COMPLETE -> {
                    markSessionAsCompleted(session.id)
                }
            }
        }
        rvSessions.layoutManager = LinearLayoutManager(this)
        rvSessions.adapter = adapter

        // Permissions
        requestRequiredPermissions()
    }

    override fun onResume() {
        super.onResume()
        loadCurrentSessions()
    }

    private fun requestRequiredPermissions() {
        val toRequest = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()

        if (toRequest.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, toRequest, PERMISSION_REQUEST_CODE)
        }
    }

    private fun loadCurrentSessions() {
        val currentUserId = auth.currentUser?.uid ?: return
        sessionsList.clear()
        sessionIdSet.clear()
        adapter.notifyDataSetChanged()

        // Creator sessions
        db.collection("sessions")
            .whereEqualTo("createdBy", currentUserId)
            .whereEqualTo("status", "in_progress")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .get()
            .addOnSuccessListener { addDocumentsToList(it.documents) }

        // Tagged sessions
        db.collection("sessions")
            .whereArrayContains("taggedUserIds", currentUserId)
            .whereEqualTo("status", "in_progress")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .get()
            .addOnSuccessListener { addDocumentsToList(it.documents) }
    }

    private fun addDocumentsToList(docs: List<com.google.firebase.firestore.DocumentSnapshot>) {
        for (doc in docs) {
            val id = doc.id
            if (sessionIdSet.contains(id)) continue

            val before = doc.get("beforeImages") as? List<*> ?: emptyList<Any>()
            val after = doc.get("afterImages") as? List<*> ?: emptyList<Any>()
            val images = mutableListOf<String>().apply {
                before.filterIsInstance<String>().forEach { add(it) }
                after.filterIsInstance<String>().forEach { add(it) }
            }

            val tagged = (doc.get("taggedUsers") as? List<Map<String, Any>>)?.map {
                TaggedUser(
                    id = it["id"] as? String ?: it["uid"] as? String ?: "",
                    displayName = it["displayName"] as? String ?: it["name"] as? String ?: ""
                )
            } ?: emptyList()

            val updatedAtMillis = (doc.get("updatedAt") as? Timestamp)?.toDate()?.time
                ?: System.currentTimeMillis()

            val s = Session(
                id = id,
                title = doc.getString("title") ?: "",
                description = doc.getString("description") ?: "",
                updatedAt = updatedAtMillis,
                status = doc.getString("status") ?: "",
                creatorId = doc.getString("createdBy") ?: "",
                imageUrls = images,
                taggedUsers = tagged
            )

            sessionIdSet.add(id)
            sessionsList.add(s)
        }
        sessionsList.sortByDescending { it.updatedAt }
        runOnUiThread { adapter.notifyDataSetChanged() }
    }

    private fun markSessionAsCompleted(sessionId: String) {
        val updates = hashMapOf<String, Any>(
            "status" to "completed",
            "completedAt" to Timestamp.now(),
            "updatedAt" to Timestamp.now()
        )
        db.collection("sessions").document(sessionId)
            .update(updates)
            .addOnSuccessListener {
                Toast.makeText(this, "Session marked completed", Toast.LENGTH_SHORT).show()
                sessionsList.removeAll { it.id == sessionId }
                sessionIdSet.remove(sessionId)
                adapter.notifyDataSetChanged()
            }
    }
}
