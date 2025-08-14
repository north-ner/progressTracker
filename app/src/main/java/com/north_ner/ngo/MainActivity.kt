package com.north_ner.ngo

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.material.navigation.NavigationView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var googleSignInClient: GoogleSignInClient
    private val auth = FirebaseAuth.getInstance()
    private val firestore = FirebaseFirestore.getInstance()

    private lateinit var navView: NavigationView

    private val googleSignInLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                try {
                    val account: GoogleSignInAccount? = task.getResult(ApiException::class.java)
                    account?.idToken?.let { firebaseAuthWithGoogle(it) }
                } catch (e: ApiException) {
                    Log.e("GoogleSignIn", "Sign-in failed: ${e.statusCode}", e)
                    Toast.makeText(this, "Google sign-in failed", Toast.LENGTH_SHORT).show()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        navView = findViewById(R.id.nav_view) // Ensure this ID matches your layout

        val btnGoogleSignIn: Button = findViewById(R.id.btnGoogleSignIn)

        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()

        googleSignInClient = GoogleSignIn.getClient(this, gso)

        btnGoogleSignIn.setOnClickListener { signInWithGoogle() }

        // Auto-login if already signed in
        auth.currentUser?.let { user ->
            // Load user data from Firestore once and then navigate to Home
            UserManager.loadFromFirestore(
                onComplete = {
                    navigateToHome(UserManager.displayName ?: "", UserManager.email ?: "")
                },
                onError = {
                    Log.e("UserManager", "Failed to load user: ${it.message}", it)
                    // Navigate anyway; user may see limited content if failure here
                    navigateToHome(user.displayName ?: "", user.email ?: "")
                }
            )
        }

        navView.setNavigationItemSelectedListener { menuItem ->
            when (menuItem.itemId) {
                R.id.nav_in_progress_sessions -> true
                R.id.nav_completed_sessions -> true
                R.id.nav_view_sessions -> {
                    // Role checks are in HomeActivity
                    startActivity(Intent(this, ViewSessionsActivity::class.java))
                    true
                }
                R.id.nav_sign_out -> {
                    auth.signOut()
                    Toast.makeText(this, "Signed out", Toast.LENGTH_SHORT).show()
                    true
                }
                else -> false
            }
        }
    }

    private fun signInWithGoogle() {
        val signInIntent: Intent = googleSignInClient.signInIntent
        googleSignInLauncher.launch(signInIntent)
    }

    private fun firebaseAuthWithGoogle(idToken: String) {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential)
            .addOnCompleteListener(this) { task ->
                if (task.isSuccessful) {
                    auth.currentUser?.let { user ->
                        saveUserToFirestore(
                            user.uid,
                            user.displayName ?: "",
                            user.email ?: "",
                            user.photoUrl?.toString() ?: ""
                        )
                        // Load user data once into UserManager then navigate
                        UserManager.loadFromFirestore(
                            onComplete = {
                                navigateToHome(UserManager.displayName ?: "", UserManager.email ?: "")
                            },
                            onError = {
                                Log.e("UserManager", "Failed loading user after login: ${it.message}", it)
                                // Still navigate; user might see limited content
                                navigateToHome(user.displayName ?: "", user.email ?: "")
                            }
                        )
                    }
                } else {
                    Toast.makeText(this, "Firebase auth failed", Toast.LENGTH_SHORT).show()
                }
            }
    }

    private fun saveUserToFirestore(uid: String, name: String, email: String, photoUrl: String) {
        val normalizedEmail = email.trim().lowercase(Locale.getDefault())
        val approvedUsersRef = firestore.collection("approved_users")
        val usersRef = firestore.collection("users")

        approvedUsersRef.whereEqualTo("email", normalizedEmail).get()
            .addOnSuccessListener { querySnapshot ->
                if (!querySnapshot.isEmpty) {
                    val approvedDoc = querySnapshot.documents.first()
                    val role = approvedDoc.getString("role") ?: "user"

                    val userData = mapOf(
                        "displayName" to name,
                        "email" to normalizedEmail,
                        "photoUrl" to photoUrl,
                        "role" to role,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )

                    usersRef.document(uid)
                        .set(userData, SetOptions.merge())
                        .addOnSuccessListener {
                            Log.d("Firestore", "User created/updated with approved role: $role")
                        }
                        .addOnFailureListener { e ->
                            Log.e("Firestore", "Error saving user", e)
                        }
                } else {
                    Toast.makeText(this, "Your account is not approved. Please contact admin.", Toast.LENGTH_LONG).show()
                    FirebaseAuth.getInstance().signOut()
                }
            }
            .addOnFailureListener { e ->
                Log.e("Firestore", "Failed to check approved_users", e)
            }
    }

    private fun navigateToHome(name: String, email: String) {
        val intent = Intent(this, HomeActivity::class.java)
        intent.putExtra("userName", name)
        intent.putExtra("userEmail", email)
        startActivity(intent)
        finish()
    }
}
