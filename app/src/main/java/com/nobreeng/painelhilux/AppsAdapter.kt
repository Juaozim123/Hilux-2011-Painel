package com.nobreeng.painelhilux

import android.graphics.Color
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class AppsAdapter(
    private var items: List<AppEntry>,
    private val s: Float,
    private val onClick: (AppEntry) -> Unit,
    private val onLong: (AppEntry) -> Unit = {},
    private val isFav: (AppEntry) -> Boolean = { false }
) : RecyclerView.Adapter<AppsAdapter.VH>() {

    class VH(val box: LinearLayout, val icon: ImageView, val label: TextView) :
        RecyclerView.ViewHolder(box)

    fun update(list: List<AppEntry>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        val box = LinearLayout(ctx)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER
        box.layoutParams = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (130 * s).toInt()
        )
        val icon = ImageView(ctx)
        icon.layoutParams = LinearLayout.LayoutParams((78 * s).toInt(), (78 * s).toInt())
        val label = TextView(ctx)
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17 * s)
        label.setTextColor(Color.parseColor("#445266"))
        label.gravity = Gravity.CENTER
        label.maxLines = 1
        label.ellipsize = TextUtils.TruncateAt.END
        label.setPadding((6 * s).toInt(), (6 * s).toInt(), (6 * s).toInt(), 0)
        box.addView(icon)
        box.addView(label)
        return VH(box, icon, label)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val a = items[position]
        holder.icon.setImageDrawable(a.icon)
        holder.label.text = (if (isFav(a)) "★ " else "") + a.label
        holder.box.setOnClickListener { onClick(a) }
        holder.box.setOnLongClickListener { onLong(a); true }
    }

    override fun getItemCount(): Int = items.size
}
