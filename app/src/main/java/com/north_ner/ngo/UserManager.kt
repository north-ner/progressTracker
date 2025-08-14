package com.north_ner.ngo

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

object UserManager {
    var uid: String? = null
    var displayName: String? = null
    var email: String? = null
    var photoUrl: String? = null
    var role: String = "user"

    fun loadFromFirestore(
        onComplete: (() -> Unit)? = null,
        onError: ((Exception) -> Unit)? = null
    ) {
        val currentUid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        FirebaseFirestore.getInstance()
            .collection("users")
            .document(currentUid)
            .get()
            .addOnSuccessListener { doc ->
                uid = currentUid
                displayName = doc.getString("displayName")
                email = doc.getString("email")
                photoUrl = doc.getString("photoUrl")
                role = doc.getString("role") ?: "user"
                onComplete?.invoke()
            }
            .addOnFailureListener { e ->
                onError?.invoke(e)
            }
    }

    fun isAdmin(): Boolean = role == "admin"
}
