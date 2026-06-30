package com.mwaslati.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.TextView

class RouteAdapter(private val context: Context) : BaseAdapter() {
    private val rows = mutableListOf<RouteLine>()

    fun submit(items: List<RouteLine>) {
        rows.clear()
        rows.addAll(items)
        notifyDataSetChanged()
    }

    override fun getCount() = rows.size
    override fun getItem(position: Int) = rows[position]
    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val holder: Holder
        val view = if (convertView == null) {
            holder = createHolder()
            holder.root.tag = holder
            holder.root
        } else {
            holder = convertView.tag as Holder
            convertView
        }
        val route = getItem(position)
        holder.title.text = "خط ${route.number}"
        holder.endpoints.text = "${route.start}  ←  ${route.end}"
        holder.path.text = route.path
        holder.meta.text = "${route.type.ifBlank { "مواصلة" }}  •  ${route.region}"
        return view
    }

    private fun createHolder(): Holder {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(16).toFloat()
                setStroke(dp(1), Color.rgb(226, 231, 229))
            }
            layoutParams = ViewGroup.MarginLayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(12), dp(5), dp(12), dp(5))
            }
        }
        val title = text(18, Color.rgb(8, 127, 115), Typeface.BOLD)
        val endpoints = text(15, Color.rgb(23, 42, 58), Typeface.BOLD)
        val path = text(13, Color.rgb(87, 102, 111), Typeface.NORMAL).apply { maxLines = 2 }
        val meta = text(12, Color.rgb(112, 124, 130), Typeface.NORMAL)
        root.addView(title)
        root.addView(endpoints)
        root.addView(path)
        root.addView(meta)
        return Holder(root, title, endpoints, path, meta)
    }

    private fun text(size: Int, color: Int, style: Int) = TextView(context).apply {
        textSize = size.toFloat()
        setTextColor(color)
        setTypeface(typeface, style)
        gravity = Gravity.END
        textDirection = View.TEXT_DIRECTION_RTL
        setPadding(0, dp(2), 0, dp(2))
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private data class Holder(
        val root: LinearLayout,
        val title: TextView,
        val endpoints: TextView,
        val path: TextView,
        val meta: TextView,
    )
}
