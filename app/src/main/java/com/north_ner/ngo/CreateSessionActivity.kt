package com.north_ner.ngo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Location
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.material.appbar.MaterialToolbar
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageReference
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class CreateSessionActivity : AppCompatActivity() {

    // UI
    private lateinit var etTitle: EditText
    private lateinit var etDescription: EditText
    private lateinit var etTagSearch: EditText
    private lateinit var rvTagSuggestions: RecyclerView
    private lateinit var llTaggedUsers: LinearLayout
    private lateinit var btnAddImages: Button
    private lateinit var btnCreateSession: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var tvUploadProgress: TextView
    private lateinit var rvImagePreview: RecyclerView

    // Location & Firebase
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var currentLocation: GeoPoint? = null
    private val storageReference: StorageReference = FirebaseStorage.getInstance().reference
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()

    // Image data
    private val pickedImages = mutableListOf<String>()   // uploaded Firebase URLs
    private val previewUris = mutableListOf<Uri>()       // local preview URIs

    // Camera file tracking
    private var cameraImageUri: Uri? = null
    private var cameraImageFile: File? = null

    // Upload batch tracking (per batch)
    private var uploadsInProgress = false
    private var batchTotalUploads = 0
    private var batchCompletedUploads = 0
    private var batchSuccessfulUploads = 0

    // Recycler adapter (images)
    private lateinit var imageAdapter: SessionImageAdapter

    // Activity result launcher
    private lateinit var pickImagesLauncher: ActivityResultLauncher<Intent>

    // --- Tagging state ---
    data class User(val id: String, val displayName: String)

    private val userSuggestions = mutableListOf<User>()
    private lateinit var suggestionAdapter: TagSuggestionAdapter
    private val taggedUsers = mutableListOf<User>()

    // Debounce for Firestore search
    private val searchHandler = Handler(Looper.getMainLooper())
    private var pendingSearch: Runnable? = null
    private val searchDelayMs = 250L

    companion object {
        private const val MAX_IMAGE_DIMENSION = 1024
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_session)

        // toolbar
        val toolbar: MaterialToolbar = findViewById(R.id.topAppBar)
        setSupportActionBar(toolbar)
        toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        // ui bindings
        etTitle = findViewById(R.id.etTitle)
        etDescription = findViewById(R.id.etDescription)
        etTagSearch = findViewById(R.id.actTagUser) // AutoCompleteTextView in XML, used like EditText
        rvTagSuggestions = findViewById(R.id.rvTagSuggestions)
        llTaggedUsers = findViewById(R.id.llTaggedUsers)
        btnAddImages = findViewById(R.id.btnAddImages)
        btnCreateSession = findViewById(R.id.btnCreateSession)
        progressBar = findViewById(R.id.progressBar)
        tvUploadProgress = findViewById(R.id.tvUploadProgress)
        rvImagePreview = findViewById(R.id.rvImagePreview)

        // Location
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        getCurrentLocation()

        // initial state
        btnCreateSession.isEnabled = false
        hideUploadProgress()

        // setup RecyclerView (images)
        rvImagePreview.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        imageAdapter = SessionImageAdapter(previewUris)
        rvImagePreview.adapter = imageAdapter

        // setup RecyclerView (tag suggestions)
        suggestionAdapter = TagSuggestionAdapter(userSuggestions) { user ->
            addTag(user)
        }
        rvTagSuggestions.layoutManager = LinearLayoutManager(this)
        rvTagSuggestions.adapter = suggestionAdapter

        // search-as-you-type for users (dynamic Firestore)
        etTagSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {}
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim() ?: ""
                pendingSearch?.let { searchHandler.removeCallbacks(it) }
                if (q.length < 2) {
                    userSuggestions.clear()
                    suggestionAdapter.notifyDataSetChanged()
                    return
                }
                pendingSearch = Runnable { fetchUserSuggestions(q) }
                searchHandler.postDelayed(pendingSearch!!, searchDelayMs)
            }
        })

        // register activity result
        pickImagesLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == RESULT_OK) {
                    val newUris = mutableListOf<Uri>()

                    val data = result.data
                    val clip = data?.clipData

                    val fromCamera =
                        (data == null || (data.data == null && clip == null)) &&
                                (cameraImageFile?.exists() == true && (cameraImageFile?.length() ?: 0L) > 0L)

                    if (fromCamera && cameraImageUri != null) {
                        newUris.add(cameraImageUri!!)
                    }

                    if (clip != null) {
                        for (i in 0 until clip.itemCount) {
                            val uri = clip.getItemAt(i).uri
                            newUris.add(uri)
                        }
                    } else {
                        data?.data?.let { uri ->
                            newUris.add(uri)
                        }
                    }

                    // Clean up temp camera file reference if not used
                    if (!fromCamera) {
                        if (cameraImageFile?.exists() == true && (cameraImageFile?.length() ?: 0L) == 0L) {
                            try { cameraImageFile?.delete() } catch (_: Exception) {}
                        }
                    }
                    cameraImageFile = null
                    cameraImageUri = null

                    if (newUris.isNotEmpty()) {
                        val startIndex = previewUris.size
                        previewUris.addAll(newUris)                // append, do NOT clear
                        imageAdapter.notifyItemRangeInserted(startIndex, newUris.size)

                        // start upload for the new batch
                        Handler(Looper.getMainLooper()).postDelayed({
                            startBatchImageUpload(newUris)
                        }, 300)
                    }
                }
            }

        // button actions
        btnAddImages.setOnClickListener { openImagePicker() }
        btnCreateSession.setOnClickListener { createSessionInFirestore() }
    }

    // ----- Tagging -----

    private fun fetchUserSuggestions(query: String) {
        firestore.collection("users")
            .orderBy("displayName")
            .startAt(query)
            .endAt(query + "\uf8ff")
            .limit(10)
            .get()
            .addOnSuccessListener { snapshot ->
                userSuggestions.clear()
                val taggedIds = taggedUsers.map { it.id }.toSet()
                for (doc in snapshot.documents) {
                    val uid = doc.id
                    val name = doc.getString("displayName") ?: continue
                    // prevent duplicate chips for same user
                    if (!taggedIds.contains(uid)) {
                        userSuggestions.add(User(uid, name))
                    }
                }
                suggestionAdapter.notifyDataSetChanged()
            }
            .addOnFailureListener {
                // silent fail; leave old suggestions
            }
    }

    private fun addTag(user: User) {
        // de-dupe just in case
        if (taggedUsers.any { it.id == user.id }) return
        taggedUsers.add(user)
        etTagSearch.setText("")
        userSuggestions.clear()
        suggestionAdapter.notifyDataSetChanged()
        refreshTaggedChips()
    }

    private fun removeTag(user: User) {
        taggedUsers.removeAll { it.id == user.id }
        refreshTaggedChips()
        // Optionally refresh suggestions so the removed user reappears in results
        val q = etTagSearch.text?.toString()?.trim().orEmpty()
        if (q.length >= 2) fetchUserSuggestions(q)
    }

    private fun refreshTaggedChips() {
        llTaggedUsers.removeAllViews()
        for (user in taggedUsers) {
            val chip = layoutInflater.inflate(R.layout.item_tag, llTaggedUsers, false)
            val tv = chip.findViewById<TextView>(R.id.tagName)
            val btn = chip.findViewById<ImageButton>(R.id.removeTag)
            tv.text = user.displayName
            btn.setOnClickListener { removeTag(user) }
            llTaggedUsers.addView(chip)
        }
    }

    // ----- Uploading -----

    private fun startBatchImageUpload(uris: List<Uri>) {
        if (uris.isEmpty()) return

        btnAddImages.isEnabled = false
        btnCreateSession.isEnabled = false
        uploadsInProgress = true

        batchTotalUploads = uris.size
        batchCompletedUploads = 0
        batchSuccessfulUploads = 0

        showUploadProgress(0)

        for (uri in uris) {
            uploadSingleImage(uri)
        }
    }

    private fun uploadSingleImage(uri: Uri) {
        val inputStream = try {
            contentResolver.openInputStream(uri)
        } catch (e: Exception) {
            null
        }

        if (inputStream == null) {
            Toast.makeText(this, "Failed to open image", Toast.LENGTH_SHORT).show()
            onSingleUploadFinished(success = false)
            return
        }

        val originalBitmap = BitmapFactory.decodeStream(inputStream)
        try { inputStream.close() } catch (_: Exception) {}

        if (originalBitmap == null) {
            Toast.makeText(this, "Failed to decode image", Toast.LENGTH_SHORT).show()
            onSingleUploadFinished(success = false)
            return
        }

        val resized = resizeBitmap(originalBitmap, MAX_IMAGE_DIMENSION)
        val baos = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 80, baos)
        val imageData = baos.toByteArray()

        val filename = "sessions/${System.currentTimeMillis()}_${(uri.lastPathSegment ?: "image")}.jpg"
        val imageRef = storageReference.child(filename)

        imageRef.putBytes(imageData)
            .addOnSuccessListener {
                imageRef.downloadUrl.addOnSuccessListener { downloadUri ->
                    pickedImages.add(downloadUri.toString())
                    onSingleUploadFinished(success = true)
                }.addOnFailureListener {
                    onSingleUploadFinished(success = false)
                }
            }
            .addOnFailureListener {
                onSingleUploadFinished(success = false)
            }
    }

    private fun onSingleUploadFinished(success: Boolean) {
        if (success) batchSuccessfulUploads++
        batchCompletedUploads++

        updateProgressIndicator()

        if (batchCompletedUploads >= batchTotalUploads) {
            uploadsInProgress = false
            btnAddImages.isEnabled = true

            btnCreateSession.isEnabled = pickedImages.isNotEmpty()
            if (!btnCreateSession.isEnabled) {
                Toast.makeText(this, "All uploads failed. Please try again.", Toast.LENGTH_SHORT).show()
            }

            hideUploadProgress()

            batchTotalUploads = 0
            batchCompletedUploads = 0
            batchSuccessfulUploads = 0
        }
    }

    private fun updateProgressIndicator() {
        val percent = if (batchTotalUploads == 0) 100 else (batchCompletedUploads * 100) / batchTotalUploads
        progressBar.progress = percent
        tvUploadProgress.text = "Uploading images: $percent%"
    }

    private fun showUploadProgress(initial: Int) {
        progressBar.visibility = View.VISIBLE
        tvUploadProgress.visibility = View.VISIBLE
        progressBar.progress = initial
        tvUploadProgress.text = "Uploading images: $initial%"
    }

    private fun hideUploadProgress() {
        progressBar.visibility = View.GONE
        tvUploadProgress.visibility = View.GONE
    }

    // ----- Image picker -----

    private fun openImagePicker() {
        val galleryIntent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }

        val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        cameraImageFile = createImageFile()
        cameraImageUri = getUriForFile(cameraImageFile!!)
        cameraIntent.putExtra(MediaStore.EXTRA_OUTPUT, cameraImageUri)
        cameraIntent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)

        val chooser = Intent.createChooser(galleryIntent, "Select images or capture photo")
        chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(cameraIntent))

        val resInfoList = packageManager.queryIntentActivities(cameraIntent, PackageManager.MATCH_DEFAULT_ONLY)
        for (resolveInfo in resInfoList) {
            val packageName = resolveInfo.activityInfo.packageName
            grantUriPermission(packageName, cameraImageUri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        pickImagesLauncher.launch(chooser)
    }

    private fun createImageFile(): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val storageDir = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        return File.createTempFile("JPEG_${timeStamp}_", ".jpg", storageDir)
    }

    private fun getUriForFile(file: File): Uri =
        FileProvider.getUriForFile(this, "${applicationContext.packageName}.fileprovider", file)

    private fun resizeBitmap(bitmap: Bitmap, maxSize: Int): Bitmap {
        val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
        return if (ratio > 1) {
            val width = maxSize
            val height = (width / ratio).toInt()
            Bitmap.createScaledBitmap(bitmap, width, height, true)
        } else {
            val height = maxSize
            val width = (height * ratio).toInt()
            Bitmap.createScaledBitmap(bitmap, width, height, true)
        }
    }

    // ----- Location -----

    private fun getCurrentLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            fusedLocationClient.lastLocation.addOnSuccessListener { location: Location? ->
                location?.let {
                    currentLocation = GeoPoint(it.latitude, it.longitude)
                    Toast.makeText(this, "Location captured", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ----- Firestore session -----

    private fun createSessionInFirestore() {
        val title = etTitle.text.toString().trim()
        val description = etDescription.text.toString().trim()

        if (title.isEmpty()) {
            Toast.makeText(this, "Please enter a title", Toast.LENGTH_SHORT).show()
            return
        }
        if (description.isEmpty()) {
            Toast.makeText(this, "Please enter a description", Toast.LENGTH_SHORT).show()
            return
        }

        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: run {
            Toast.makeText(this, "User not signed in", Toast.LENGTH_SHORT).show()
            return
        }

        if (pickedImages.isEmpty()) {
            Toast.makeText(this, "Please upload at least one image before creating session", Toast.LENGTH_SHORT).show()
            return
        }

        // participants = creator + unique tagged users
        val participantIds = LinkedHashSet<String>()
        participantIds.add(uid)
        taggedUsers.forEach { participantIds.add(it.id) }

        val sessionData = hashMapOf(
            "title" to title,
            "description" to description,
            "location" to currentLocation,
            "date" to Timestamp.now(),
            "createdBy" to uid,
            "status" to "in_progress",
            "beforeImages" to pickedImages,
            "taggedUsers" to taggedUsers.map { mapOf("id" to it.id, "displayName" to it.displayName) },
            "taggedUserIds" to taggedUsers.map { it.id },
            "createdAt" to Timestamp.now(),
            "updatedAt" to Timestamp.now()
        )

        FirebaseFirestore.getInstance().collection("sessions")
            .add(sessionData)
            .addOnSuccessListener {
                Toast.makeText(this, "Session created ✅", Toast.LENGTH_SHORT).show()
                finish()
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    // --- Inner RecyclerView adapter for image previews ---
    private inner class SessionImageAdapter(private val uris: MutableList<Uri>) :
        RecyclerView.Adapter<SessionImageAdapter.PreviewVH>() {

        inner class PreviewVH(view: View) : RecyclerView.ViewHolder(view) {
            val ivPreview: ImageView = view.findViewById(R.id.ivPreview)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PreviewVH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_image_preview, parent, false)
            return PreviewVH(v)
        }

        override fun onBindViewHolder(holder: PreviewVH, position: Int) {
            val uri = uris[position]
            Glide.with(holder.itemView.context)
                .load(uri)
                .centerCrop()
                .into(holder.ivPreview)
        }

        override fun getItemCount(): Int = uris.size
    }

    // --- Inner RecyclerView adapter for tag suggestions ---
    private inner class TagSuggestionAdapter(
        private val suggestions: List<User>,
        private val onPick: (User) -> Unit
    ) : RecyclerView.Adapter<TagSuggestionAdapter.SuggestionVH>() {

        inner class SuggestionVH(itemView: View) : RecyclerView.ViewHolder(itemView) {
            val nameText: TextView = itemView.findViewById(R.id.suggestionName)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SuggestionVH {
            val v = layoutInflater.inflate(R.layout.item_suggestion, parent, false)
            return SuggestionVH(v)
        }

        override fun onBindViewHolder(holder: SuggestionVH, position: Int) {
            val user = suggestions[position]
            holder.nameText.text = user.displayName
            holder.itemView.setOnClickListener { onPick(user) }
        }

        override fun getItemCount(): Int = suggestions.size
    }
}
