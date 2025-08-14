package com.north_ner.ngo

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide

class ImageAdapter(
    private val images: MutableList<String>,
    private val context: Context,
    private val onClick: ((Int) -> Unit)? = null,        // Single tap callback
    private val onLongClick: ((Int) -> Unit)? = null,    // Long press callback
    private val isCreator: Boolean = false
) : RecyclerView.Adapter<ImageAdapter.VH>() {

    inner class VH(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val ivImage: ImageView = itemView.findViewById(R.id.ivImage)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_image, parent, false)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        Glide.with(holder.itemView)
            .load(images[position])
            .centerCrop()
            .into(holder.ivImage)

        // Single tap: open full screen
        holder.ivImage.setOnClickListener {
            onClick?.invoke(position) ?: showFullScreenImage(images[position])
        }

        if (isCreator && onLongClick != null) {
            // Long press: confirm deletion
            holder.ivImage.setOnLongClickListener {
                onLongClick.invoke(position)
                true
            }
        } else {
            holder.ivImage.setOnLongClickListener(null)
        }
    }

    override fun getItemCount(): Int = images.size

    private fun showFullScreenImage(url: String) {
        val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val imageView = ImageView(context)
        imageView.layoutParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT,
            RecyclerView.LayoutParams.MATCH_PARENT
        )
        imageView.scaleType = ImageView.ScaleType.FIT_CENTER
        Glide.with(context).load(url).into(imageView)
        dialog.setContentView(imageView)
        dialog.show()
        imageView.setOnClickListener { dialog.dismiss() }
    }
}
