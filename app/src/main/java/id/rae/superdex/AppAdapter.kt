package id.rae.superdex

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView

data class AppItem(
    val label: String,
    val pkg: String,
    val icon: Drawable,
    val isGame: Boolean,
    val isFav: Boolean,
    val isLast: Boolean
)

class AppAdapter(
    private val onLaunch: (AppItem) -> Unit,
    private val onLongAction: (AppItem) -> Unit
) : RecyclerView.Adapter<AppAdapter.VH>() {

    private var items: List<AppItem> = emptyList()

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long = items[position].pkg.hashCode().toLong() and 0xFFFFFFFFL

    fun getItemAt(position: Int): AppItem? = items.getOrNull(position)

    fun submitList(newItems: List<AppItem>) {
        val oldItems = items
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldItems.size
            override fun getNewListSize(): Int = newItems.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean =
                oldItems[oldPos].pkg == newItems[newPos].pkg

            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean {
                val o = oldItems[oldPos]
                val n = newItems[newPos]
                return o.label == n.label &&
                    o.isGame == n.isGame &&
                    o.isFav == n.isFav &&
                    o.isLast == n.isLast
            }
        })
        items = newItems
        diff.dispatchUpdatesTo(this)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        fun dp(v: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics
        ).toInt()

        val card = FrameLayout(ctx).apply {
            isFocusable = true
            isFocusableInTouchMode = false
            isClickable = true
            isLongClickable = true
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(6), dp(6), dp(6), dp(6))
            }
            background = makeCardBg(false, dp(14), dp(1), dp(3))
        }

        val inner = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(10), dp(14), dp(10), dp(12))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val iconView = ImageView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(50), dp(50))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }

        val labelView = TextView(ctx).apply {
            setTextColor(Color.parseColor("#F2F2F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }

        val badgeView = TextView(ctx).apply {
            text = "GAME"
            setTextColor(Color.parseColor("#0B0B0D"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), dp(1), dp(6), dp(1))
            background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(Color.parseColor("#FF6A00"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) }
        }

        inner.addView(iconView)
        inner.addView(labelView)
        inner.addView(badgeView)
        card.addView(inner)

        val favStar = TextView(ctx).apply {
            text = "★"
            setTextColor(Color.parseColor("#FFB020"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            )
        }
        card.addView(favStar)

        card.setOnFocusChangeListener { v, hasFocus ->
            v.animate().cancel()
            v.background = makeCardBg(hasFocus, dp(14), dp(1), dp(3))
            v.animate()
                .scaleX(if (hasFocus) 1.05f else 1.0f)
                .scaleY(if (hasFocus) 1.05f else 1.0f)
                .setDuration(75)
                .start()
        }

        return VH(card, iconView, labelView, badgeView, favStar)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.icon.setImageDrawable(item.icon)
        holder.label.text = item.label
        holder.favStar.visibility = if (item.isFav) View.VISIBLE else View.GONE
        when {
            item.isLast -> {
                holder.badge.text = "LAST"
                holder.badge.setTextColor(Color.parseColor("#0B0B0D"))
                holder.badge.background = makeBadgeBg("#3CE07A", holder.itemView)
                holder.badge.visibility = View.VISIBLE
            }
            item.isGame -> {
                holder.badge.text = "GAME"
                holder.badge.setTextColor(Color.parseColor("#0B0B0D"))
                holder.badge.background = makeBadgeBg("#FF6A00", holder.itemView)
                holder.badge.visibility = View.VISIBLE
            }
            else -> {
                holder.badge.visibility = View.INVISIBLE
            }
        }
        holder.itemView.setOnClickListener { onLaunch(item) }
        holder.itemView.setOnLongClickListener {
            onLongAction(item)
            true
        }
    }

    override fun getItemCount(): Int = items.size

    private fun makeBadgeBg(hex: String, view: View): GradientDrawable {
        val r = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 6f, view.resources.displayMetrics
        )
        return GradientDrawable().apply {
            cornerRadius = r
            setColor(Color.parseColor(hex))
        }
    }

    private fun makeCardBg(focused: Boolean, radius: Int, thinStroke: Int, thickStroke: Int): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = radius.toFloat()
            setColor(Color.parseColor(if (focused) "#221710" else "#D9141418"))
            setStroke(
                if (focused) thickStroke else thinStroke,
                Color.parseColor(if (focused) "#FF6A00" else "#282832")
            )
        }
    }

    class VH(
        root: View,
        val icon: ImageView,
        val label: TextView,
        val badge: TextView,
        val favStar: TextView
    ) : RecyclerView.ViewHolder(root)
}
