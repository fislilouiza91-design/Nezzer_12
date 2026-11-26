package com.cookiegames.smartcookie

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy

class ProductAdapter(
    private var products: MutableList<Product>,
    private val onProductClick: (Product, View) -> Unit
) : RecyclerView.Adapter<ProductAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById(R.id.productImage)
        val title: TextView = view.findViewById(R.id.productTitle)
        val price: TextView = view.findViewById(R.id.productPrice)
        val rating: TextView = view.findViewById(R.id.productRating)
        val sold: TextView = view.findViewById(R.id.productSold)
        val freeShipping: TextView = view.findViewById(R.id.productFreeShipping)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_product, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val product = products[position]
        val context = holder.itemView.context
        val landscape = context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        holder.image.layoutParams = holder.image.layoutParams.apply {
            height = ((if (landscape) 112 else 150) * context.resources.displayMetrics.density).toInt()
        }

        holder.title.text = product.title
        holder.price.text = product.price

        if (product.rating > 0) {
            holder.rating.text = "★ ${product.rating}"
            holder.rating.visibility = View.VISIBLE
        } else {
            holder.rating.visibility = View.GONE
        }

        if (product.sold > 0) {
            holder.sold.text = context.getString(R.string.nezzer_sold_count, product.sold)
            holder.sold.visibility = View.VISIBLE
        } else {
            holder.sold.visibility = View.GONE
        }

        holder.freeShipping.visibility = if (product.isFreeShipping) View.VISIBLE else View.GONE

        // Use the thumbnail URL supplied by AliExpress in the product response.
        // Do not force a pixel size or fall back to downloading the original image.
        Glide.with(context)
            .load(product.imageUrl)
            .downsample(DownsampleStrategy.AT_MOST)
            .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
            .placeholder(R.mipmap.nezzer_logo)
            .error(R.mipmap.nezzer_logo)
            .into(holder.image)

        holder.itemView.setOnClickListener { view ->
            onProductClick(product, view)
        }
    }

    override fun getItemCount() = products.size

    fun updateData(newProducts: List<Product>) {
        products.clear()
        products.addAll(newProducts)
        notifyDataSetChanged()
    }

    fun addMoreProducts(newProducts: List<Product>) {
        val startPosition = products.size
        products.addAll(newProducts)
        notifyItemRangeInserted(startPosition, newProducts.size)
    }
}

