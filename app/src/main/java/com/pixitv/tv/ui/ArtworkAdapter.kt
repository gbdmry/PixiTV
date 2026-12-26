package com.pixitv.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.pixitv.tv.data.ArtworkSummary
import com.pixitv.tv.data.ImageSourceMode
import com.pixitv.tv.databinding.ItemArtworkCardBinding
import com.pixitv.tv.image.ArtworkImageLoader
import com.pixitv.tv.image.ImageSourceResolver

/**
 * 首页横向卡片、排行榜 / 搜索 / 本地片单网格、同作者作品行共用同一张电视卡片。
 */
class ArtworkAdapter(
    private val images: ArtworkImageLoader,
    private val coverHeightDp: Int = 166,
    private val fixedWidthDp: Int? = null,
    private val badgeOverride: ((ArtworkSummary) -> String?)? = null,
    private val imageSourceMode: () -> ImageSourceMode = { ImageSourceMode.AUTO },
    private val onClick: (ArtworkSummary) -> Unit,
) : RecyclerView.Adapter<ArtworkAdapter.Holder>() {
    private val items = mutableListOf<ArtworkSummary>()

    fun submit(newItems: List<ArtworkSummary>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    fun append(more: List<ArtworkSummary>) {
        if (more.isEmpty()) return
        val start = items.size
        items.addAll(more)
        notifyItemRangeInserted(start, more.size)
    }

    fun itemAt(position: Int): ArtworkSummary? = items.getOrNull(position)

    fun snapshot(): List<ArtworkSummary> = items.toList()

    override fun getItemCount(): Int = items.size

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        recyclerView.itemAnimator = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemArtworkCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        val holder = Holder(binding)
        val card = binding.card
        card.setOnClickListener {
            val position = holder.bindingAdapterPosition
            if (position != RecyclerView.NO_POSITION) items.getOrNull(position)?.let(onClick)
        }
        card.setOnFocusChangeListener { _, focused ->
            card.animate().cancel()
            card.animate()
                .scaleX(if (focused) 1.05f else 1f)
                .scaleY(if (focused) 1.05f else 1f)
                .setDuration(if (focused) 110L else 80L)
                .start()
            card.translationZ = if (focused) 14f * card.resources.displayMetrics.density else 0f
            if (focused) binding.root.bringToFront()
        }
        return holder
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val artwork = items[position]
        val binding = holder.binding
        val context = binding.root.context
        val desiredWidth = fixedWidthDp?.let(context::dp) ?: ViewGroup.LayoutParams.MATCH_PARENT
        val params = binding.root.layoutParams
        if (params is RecyclerView.LayoutParams) {
            params.width = desiredWidth
            binding.root.layoutParams = params
        } else {
            binding.root.layoutParams = RecyclerView.LayoutParams(desiredWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        binding.card.animate().cancel()
        binding.card.scaleX = 1f
        binding.card.scaleY = 1f
        binding.card.translationZ = 0f

        val coverParams = binding.coverWrap.layoutParams
        coverParams.height = context.dp(coverHeightDp)
        binding.coverWrap.layoutParams = coverParams

        binding.cardTitle.text = artwork.title
        binding.cardAuthor.text = artwork.authorName.ifBlank { "未知作者" }

        val badge = artwork.rank?.takeIf { it > 0 }?.let { "#$it" }
            ?: badgeOverride?.invoke(artwork)?.takeIf { it.isNotBlank() }
        if (badge != null) {
            binding.rankBadge.text = badge
            binding.rankBadge.visibility = View.VISIBLE
        } else {
            binding.rankBadge.visibility = View.GONE
        }

        if (artwork.pageCount > 1) {
            binding.pageBadge.text = "${artwork.pageCount} 张"
            binding.pageBadge.visibility = View.VISIBLE
        } else {
            binding.pageBadge.visibility = View.GONE
        }

        binding.coverFallback.visibility = View.VISIBLE
        binding.coverFallback.text = artwork.title.trim().take(1).ifEmpty { "P" }
        binding.coverFallback.textSize = 34f
        binding.coverFallback.setTextColor(0x44FFFFFF)
        binding.coverImage.setImageDrawable(null)
        binding.card.contentDescription = buildString {
            append(artwork.title)
            append("，")
            append(artwork.authorName.ifBlank { "未知作者" })
            if (artwork.pageCount > 1) append("，共 ${artwork.pageCount} 页")
        }

        val coverUrls = ImageSourceResolver.coverUrls(artwork, imageSourceMode())
        images.load(
            binding.coverImage,
            coverUrls.firstOrNull().orEmpty(),
            maxDimension = 720,
            fallbackUrls = coverUrls.drop(1),
        ) { success ->
            if (success) {
                binding.coverFallback.visibility = View.GONE
            } else {
                binding.coverFallback.visibility = View.VISIBLE
                binding.coverFallback.text = "图片暂不可用"
                binding.coverFallback.textSize = 10f
                binding.coverFallback.setTextColor(0xCCD6E2F6.toInt())
            }
        }
    }

    override fun onViewRecycled(holder: Holder) {
        super.onViewRecycled(holder)
        images.cancel(holder.binding.coverImage)
        holder.binding.card.animate().cancel()
        holder.binding.card.scaleX = 1f
        holder.binding.card.scaleY = 1f
        holder.binding.card.translationZ = 0f
    }

    class Holder(val binding: ItemArtworkCardBinding) : RecyclerView.ViewHolder(binding.root)
}
