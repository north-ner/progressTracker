package com.north_ner.ngo

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AppCompatActivity
import androidx.drawerlayout.widget.DrawerLayout
import com.bumptech.glide.Glide
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.navigation.NavigationView
import de.hdodenhof.circleimageview.CircleImageView
import com.google.firebase.auth.FirebaseAuth
abstract class BaseDrawerActivity : AppCompatActivity(), NavigationView.OnNavigationItemSelectedListener {

    protected lateinit var drawerLayout: DrawerLayout
    protected lateinit var navView: NavigationView
    protected lateinit var toolbar: MaterialToolbar

    protected fun setupDrawer(currentMenuId: Int) {
        drawerLayout = findViewById(R.id.drawer_layout)
        navView = findViewById(R.id.nav_view)
        toolbar = findViewById(R.id.topAppBar)
        setSupportActionBar(toolbar)

        val toggle = ActionBarDrawerToggle(
            this, drawerLayout, toolbar,
            R.string.navigation_drawer_open, R.string.navigation_drawer_close
        )
        drawerLayout.addDrawerListener(toggle)
        toggle.syncState()
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        navView.setNavigationItemSelectedListener(this)

        // Populate header from UserManager
        val headerView = navView.getHeaderView(0)
        headerView.findViewById<TextView>(R.id.tvUserName).text = UserManager.displayName ?: "User"
        headerView.findViewById<TextView>(R.id.tvUserEmail).text = UserManager.email ?: ""
        val ivProfile = headerView.findViewById<CircleImageView>(R.id.imageViewProfile)
        Glide.with(this).load(UserManager.photoUrl ?: R.drawable.ic_default_user).into(ivProfile)

        navView.menu.findItem(R.id.nav_view_sessions)?.isVisible = UserManager.isAdmin()

        navView.menu.findItem(currentMenuId)?.isChecked = true
    }

    override fun onNavigationItemSelected(item: android.view.MenuItem): Boolean {
        when (item.itemId) {
            R.id.nav_in_progress_sessions -> {
                startActivity(Intent(this, HomeActivity::class.java))
                finish()
                return true
            }
            R.id.nav_completed_sessions -> {
                startActivity(Intent(this, CompletedSessionsActivity::class.java))
                finish()
                return true
            }
            R.id.nav_view_sessions -> {
                startActivity(Intent(this, ViewSessionsActivity::class.java))
                drawerLayout.closeDrawers()
                return true
            }
            R.id.nav_sign_out -> {
                FirebaseAuth.getInstance().signOut()
                val gso = com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(
                    com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN
                )
                    .requestIdToken(getString(R.string.default_web_client_id))
                    .requestEmail()
                    .build()
                com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(this, gso).signOut().addOnCompleteListener {
                    val intent = Intent(this, MainActivity::class.java)
                    intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    startActivity(intent)
                    finish()
                }
                drawerLayout.closeDrawers()
                return true
            }
        }
        return false
    }
}
