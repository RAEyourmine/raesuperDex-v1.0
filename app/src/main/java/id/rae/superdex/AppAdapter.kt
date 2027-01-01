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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

data class AppItem(
    val label: String,
    val pkg: String,
    val icon: Drawable,
    val isGame: Boolean
)

class AppAdapter(
    private val onLaunch: (AppItem) -> Unit
) : RecyclerView.Adapter<AppAdapter.VH>() {

    private var items: List<AppItem> = emptyList()

    fun submitList(newItems: List<AppItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        fun dp(v: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics
        ).toInt()

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(10), dp(14), dp(10), dp(12))
            isFocusable = true
            isFocusableInTouchMode = false
            isClickable = true
            layoutParams = RecyclerView.LayoutParams(
                RecyclerView.LayoutParams.MATCH_PARENT,
                RecyclerView.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(dp(6), dp(6), dp(6), dp(6))
            }
            background = makeCardBg(false, dp(14), dp(1), dp(3))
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

        card.addView(iconView)
        card.addView(labelView)
        card.addView(badgeView)

        card.setOnFocusChangeListener { v, hasFocus ->
            v.background = makeCardBg(hasFocus, dp(14), dp(1), dp(3))
            v.animate()
                .scaleX(if (hasFocus) 1.06f else 1.0f)
                .scaleY(if (hasFocus) 1.06f else 1.0f)
                .setDuration(90)
                .start()
        }

        return VH(card, iconView, labelView, badgeView)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.icon.setImageDrawable(item.icon)
        holder.label.text = item.label
        holder.badge.visibility = if (item.isGame) View.VISIBLE else View.INVISIBLE
        holder.itemView.setOnClickListener { onLaunch(item) }
    }

    override fun getItemCount(): Int = items.size

    private fun makeCardBg(focused: Boolean, radius: Int, thinStroke: Int, thickStroke: Int): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = radius.toFloat()
            setColor(Color.parseColor(if (focused) "#1F1610" else "#D9141418"))
            setStroke(
                if (focused) thickStroke else thinStroke,
                Color.parseColor(if (focused) "#FF6A00" else "#26262E")
            )
        }
    }

    class VH(
        root: View,
        val icon: ImageView,
        val label: TextView,
        val badge: TextView
    ) : RecyclerView.ViewHolder(root)
}
