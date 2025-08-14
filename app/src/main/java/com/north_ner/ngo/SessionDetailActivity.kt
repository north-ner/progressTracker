package com.north_ner.ngo

import android.Manifest
import android.app.AlertDialog
import android.app.Dialog
import android.content.ContentValues
import android.content.pm.PackageManager
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.button.MaterialButton
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.storage.FirebaseStorage
import java.util.*

class SessionDetailActivity : AppCompatActivity() {

    private lateinit var tvTitle: EditText
    private lateinit var tvDescription: EditText
    private lateinit var rvBeforeImages: RecyclerView
    private lateinit var rvAfterImages: RecyclerView
    private lateinit var tvStatus: TextView
    private lateinit var tvLocation: TextView
    private lateinit var btnMarkComplete: MaterialButton
    private lateinit var btnSave: MaterialButton
    private lateinit var btnAddBefore: ImageView
    private lateinit var btnAddAfter: ImageView
    private lateinit var rvTaggedUsers: RecyclerView
    private lateinit var btnDeleteSession: MaterialButton

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val storage = FirebaseStorage.getInstance().reference

    private var sessionId: String = ""
    private var session: Session? = null

    private lateinit var beforeAdapter: ImageAdapter
    private lateinit var afterAdapter: ImageAdapter
    private lateinit var taggedAdapter: TaggedUserAdapter

    private val beforeImages = mutableListOf<String>()
    private val afterImages = mutableListOf<String>()
    private var addingBefore = true

    private var cameraImageUri: Uri? = null

    // Upload tracking
    private var activeUploads = 0
    private var uploadsInProgress = false

    // Launchers
    private lateinit var pickFromGalleryLauncher: ActivityResultLauncher<String>
    private lateinit var takePhotoLauncher: ActivityResultLauncher<Uri>
    private lateinit var requestCameraPermissionLauncher: ActivityResultLauncher<String>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_session_detail)

        // ✅ Toolbar setup
        val toolbar = findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.topAppBar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowHomeEnabled(true)
        toolbar.setNavigationOnClickListener { onBackPressed() }

        initViews()
        sessionId = intent.getStringExtra("sessionId") ?: return

        initActivityResultLaunchers()
        loadSessionData()

        btnAddBefore.setOnClickListener {
            addingBefore = true
            showImageSourceChooser()
        }
        btnAddAfter.setOnClickListener {
            addingBefore = false
            showImageSourceChooser()
        }
        btnMarkComplete.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Mark as Complete")
                .setMessage("Are you sure all images are added before closing?")
                .setPositiveButton("Yes") { _, _ -> markSessionAsCompleted() }
                .setNegativeButton("No", null)
                .show()
        }
        btnSave.setOnClickListener {
            if (uploadsInProgress) {
                Toast.makeText(this, "Please wait for image upload to complete", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            saveSessionChanges()
        }
        btnDeleteSession.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Delete Session")
                .setMessage("Are you sure you want to delete this session? All images will be removed.")
                .setPositiveButton("Yes") { _, _ -> deleteSession() }
                .setNegativeButton("No", null)
                .show()
        }
    }


    private fun initViews() {
        tvTitle = findViewById(R.id.tvTitle)
        tvDescription = findViewById(R.id.tvDescription)
        rvBeforeImages = findViewById(R.id.rvBeforeImages)
        rvAfterImages = findViewById(R.id.rvAfterImages)
        tvStatus = findViewById(R.id.tvStatus)
        tvLocation = findViewById(R.id.tvLocation)
        btnMarkComplete = findViewById(R.id.btnMarkComplete)
        btnAddBefore = findViewById(R.id.btnAddBefore)
        btnAddAfter = findViewById(R.id.btnAddAfter)
        rvTaggedUsers = findViewById(R.id.rvTaggedUsers)
        btnSave = findViewById(R.id.btnSave)
        btnDeleteSession = findViewById(R.id.btnDeleteSession)
    }

    private fun initActivityResultLaunchers() {
        pickFromGalleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            uri?.let { uploadImageAndAdd(it) }
        }

        takePhotoLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            if (success && cameraImageUri != null) {
                uploadImageAndAdd(cameraImageUri!!)
            } else {
                Toast.makeText(this, "Failed to capture image", Toast.LENGTH_SHORT).show()
            }
        }

        requestCameraPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                launchCamera()
            } else {
                Toast.makeText(this, "Camera permission denied", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showImageSourceChooser() {
        val options = arrayOf("Camera", "Gallery")
        AlertDialog.Builder(this)
            .setTitle("Select Image Source")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> checkCameraPermissionAndLaunch()
                    1 -> pickFromGalleryLauncher.launch("image/*")
                }
            }
            .show()
    }

    private fun checkCameraPermissionAndLaunch() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            when {
                ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED -> launchCamera()
                shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) -> {
                    AlertDialog.Builder(this)
                        .setTitle("Camera Permission Needed")
                        .setMessage("This app needs camera permission to take photos.")
                        .setPositiveButton("OK") { _, _ -> requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA) }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
                else -> requestCameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        } else {
            launchCamera()
        }
    }

    private fun launchCamera() {
        val contentValues = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "IMG_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        }
        cameraImageUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
        takePhotoLauncher.launch(cameraImageUri)
    }

    private fun uploadImageAndAdd(uri: Uri) {
        activeUploads++
        uploadsInProgress = true
        btnSave.isEnabled = false

        val filename = "sessions/${System.currentTimeMillis()}_${UUID.randomUUID()}.jpg"
        val imageRef = storage.child(filename)

        imageRef.putFile(uri)
            .addOnSuccessListener {
                imageRef.downloadUrl.addOnSuccessListener { downloadUri ->
                    if (addingBefore) {
                        beforeImages.add(downloadUri.toString())
                        beforeAdapter.notifyItemInserted(beforeImages.size - 1)
                    } else {
                        afterImages.add(downloadUri.toString())
                        afterAdapter.notifyItemInserted(afterImages.size - 1)
                    }
                    Toast.makeText(this, "Image uploaded successfully", Toast.LENGTH_SHORT).show()
                    activeUploads--
                    checkUploadsComplete()
                }.addOnFailureListener {
                    activeUploads--
                    checkUploadsComplete()
                }
            }
            .addOnFailureListener {
                activeUploads--
                checkUploadsComplete()
            }
    }

    private fun checkUploadsComplete() {
        if (activeUploads <= 0) {
            uploadsInProgress = false
            btnSave.isEnabled = true
        }
    }

    private fun setupRecyclerViews() {
        beforeAdapter = ImageAdapter(
            beforeImages,
            this,
            onClick = { pos -> showImageFullScreen(beforeImages[pos]) },
            onLongClick = { pos -> confirmRemoveImage(beforeImages, pos) },
            isCreator = isCreator()
        )

        afterAdapter = ImageAdapter(
            afterImages,
            this,
            onClick = { pos -> showImageFullScreen(afterImages[pos]) },
            onLongClick = { pos -> confirmRemoveImage(afterImages, pos) },
            isCreator = isCreator()
        )

        rvBeforeImages.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvAfterImages.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvBeforeImages.adapter = beforeAdapter
        rvAfterImages.adapter = afterAdapter

        taggedAdapter = TaggedUserAdapter(session?.taggedUsers ?: emptyList())
        rvTaggedUsers.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvTaggedUsers.adapter = taggedAdapter
    }

    private fun loadSessionData() {
        db.collection("sessions").document(sessionId).get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) {
                    Toast.makeText(this, "Session not found", Toast.LENGTH_LONG).show()
                    finish()
                    return@addOnSuccessListener
                }

                session = Session(
                    id = doc.id,
                    title = doc.getString("title") ?: "",
                    description = doc.getString("description") ?: "",
                    status = doc.getString("status") ?: "",
                    updatedAt = (doc.get("updatedAt") as? Timestamp)?.toDate()?.time ?: System.currentTimeMillis(),
                    creatorId = doc.getString("createdBy") ?: "",
                    imageUrls = ((doc.get("beforeImages") as? List<*>)?.filterIsInstance<String>() ?: emptyList()) +
                            ((doc.get("afterImages") as? List<*>)?.filterIsInstance<String>() ?: emptyList()),
                    taggedUsers = (doc.get("taggedUsers") as? List<*>)?.mapNotNull {
                        (it as? Map<*, *>)?.let { map ->
                            TaggedUser(
                                id = map["id"] as? String ?: "",
                                displayName = map["displayName"] as? String ?: ""
                            )
                        }
                    } ?: emptyList()
                )

                val geoPoint = doc.getGeoPoint("location")
                tvLocation.text = getAddressFromCoordinates(geoPoint)

                beforeImages.clear()
                beforeImages.addAll((doc.get("beforeImages") as? List<*>)?.filterIsInstance<String>() ?: emptyList())
                afterImages.clear()
                afterImages.addAll((doc.get("afterImages") as? List<*>)?.filterIsInstance<String>() ?: emptyList())

                setupRecyclerViews()
                updateUIForSession()
            }
            .addOnFailureListener {
                Toast.makeText(this, "Failed to load session", Toast.LENGTH_LONG).show()
                finish()
            }
    }

    private fun updateUIForSession() {
        session?.let { sess ->
            tvTitle.setText(sess.title)
            tvDescription.setText(sess.description)
            tvStatus.text = sess.status.uppercase()

            when (sess.status) {
                "in_progress" -> tvStatus.setBackgroundResource(R.drawable.status_in_progress)
                "completed" -> tvStatus.setBackgroundResource(R.drawable.status_completed)
            }
            tvStatus.setPadding(16, 8, 16, 8)

            val currentUserId = auth.currentUser?.uid ?: ""
            val isCreator = currentUserId == sess.creatorId
            val isTagged = sess.taggedUsers.any { it.id == currentUserId }
            val isAdmin = false // Optional

            tvTitle.isEnabled = sess.status == "in_progress" && (isCreator || isAdmin)
            tvDescription.isEnabled = sess.status == "in_progress" && (isCreator || isAdmin)

            btnAddBefore.visibility = if (sess.status == "in_progress" && (isCreator || isAdmin || isTagged)) View.VISIBLE else View.GONE
            btnAddAfter.visibility = if (sess.status == "in_progress" && (isCreator || isAdmin || isTagged)) View.VISIBLE else View.GONE

            btnSave.visibility = if (sess.status == "in_progress" && (isCreator || isAdmin || isTagged)) View.VISIBLE else View.GONE
            btnSave.isEnabled = !uploadsInProgress

            btnMarkComplete.visibility = if (sess.status == "in_progress" && (isCreator || isAdmin)) View.VISIBLE else View.GONE
            btnDeleteSession.visibility = if (isAdmin) View.VISIBLE else View.GONE

            beforeAdapter.notifyDataSetChanged()
            afterAdapter.notifyDataSetChanged()
            taggedAdapter.updateList(sess.taggedUsers)
        }
    }

    private fun getAddressFromCoordinates(geoPoint: GeoPoint?): String {
        if (geoPoint == null) return "Unknown location"
        return try {
            val geocoder = Geocoder(this, Locale.getDefault())
            val addresses = geocoder.getFromLocation(geoPoint.latitude, geoPoint.longitude, 1)
            if (!addresses.isNullOrEmpty()) addresses[0].getAddressLine(0) else "Unknown location"
        } catch (e: Exception) {
            "Unknown location"
        }
    }

    private fun confirmRemoveImage(list: MutableList<String>, pos: Int) {
        AlertDialog.Builder(this)
            .setTitle("Remove Image")
            .setMessage("Do you want to remove this image?")
            .setPositiveButton("Yes") { _, _ ->
                val url = list[pos]
                if (url.startsWith("https://")) {
                    storage.child("sessions/${url.substringAfterLast("/o/").substringBefore("?alt=")}").delete()
                }
                list.removeAt(pos)
                beforeAdapter.notifyDataSetChanged()
                afterAdapter.notifyDataSetChanged()
            }
            .setNegativeButton("No", null)
            .show()
    }

    private fun deleteSession() {
        val allImages = beforeImages + afterImages
        allImages.forEach { url ->
            if (url.startsWith("https://")) {
                storage.child("sessions/${url.substringAfterLast("/o/").substringBefore("?alt=")}").delete()
            }
        }
        db.collection("sessions").document(sessionId).delete()
            .addOnSuccessListener {
                Toast.makeText(this, "Session deleted", Toast.LENGTH_SHORT).show()
                finish()
            }
    }

    private fun saveSessionChanges() {
        val updates = hashMapOf(
            "title" to tvTitle.text.toString(),
            "description" to tvDescription.text.toString(),
            "beforeImages" to beforeImages,
            "afterImages" to afterImages,
            "updatedAt" to Timestamp.now()
        )
        db.collection("sessions").document(sessionId).update(updates)
            .addOnSuccessListener { Toast.makeText(this, "Changes saved successfully", Toast.LENGTH_SHORT).show() }
    }

    private fun markSessionAsCompleted() {
        val updates = hashMapOf(
            "status" to "completed",
            "completedAt" to Timestamp.now(),
            "updatedAt" to Timestamp.now(),
            "beforeImages" to beforeImages,
            "afterImages" to afterImages
        )
        db.collection("sessions").document(sessionId).update(updates)
            .addOnSuccessListener { finish() }
    }

    private fun showImageFullScreen(url: String) {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val imageView = ImageView(this)
        imageView.layoutParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT,
            RecyclerView.LayoutParams.MATCH_PARENT
        )
        imageView.scaleType = ImageView.ScaleType.FIT_CENTER
        Glide.with(this).load(url).into(imageView)
        dialog.setContentView(imageView)
        dialog.show()
        imageView.setOnClickListener { dialog.dismiss() }
    }

    private fun isCreator() = auth.currentUser?.uid == session?.creatorId
}
