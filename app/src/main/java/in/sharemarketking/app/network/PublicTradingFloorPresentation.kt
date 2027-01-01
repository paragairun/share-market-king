package sharemarketking.app.network

import android.app.Presentation
import android.content.Context
import android.view.Display
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import sharemarketking.network.PublicTradingFloorView

/**
 * Dedicated public-only Trading Floor rendered on an Android presentation display.
 * It never receives GameState or PlayerGameView, so private player data cannot leak
 * through the TV projection.
 */
class PublicTradingFloorPresentation(
    context: Context,
    display: Display
) : Presentation(context, display) {

    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(32, 24, 32, 24)
            setBackgroundColor(0xFF07182D.toInt())
        }
        val scroll = ScrollView(context).apply {
            addView(content, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        setContentView(scroll)
    }

    fun render(floor: PublicTradingFloorView) {
        if (!::content.isInitialized) return
        content.removeAllViews()
        content.addView(text("SHARE MARKET KING", 30, 0xFFFFD36A.toInt(), true))
        content.addView(text(
            "BARGAIN PERIOD ${floor.bargainPeriod}   •   ROUND ${floor.round}   •   ${floor.phase}",
            16, 0xFFFFFFFF.toInt(), true
        ))
        floor.companies.forEach { company ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(18, 14, 18, 14)
                setBackgroundColor(0xFF132B47.toInt())
            }
            val movement = company.latestMovement?.let {
                if (it >= 0) "+₹$it" else "−₹${-it}"
            } ?: "—"
            val status = if (company.isInsolvent) "INSOLVENT" else movement
            row.addView(text(
                "${company.company.displayName}     ₹${company.currentPrice}     $status",
                20, if (company.isInsolvent) 0xFFFF7777.toInt() else 0xFFFFFFFF.toInt(), true
            ))
            val holdings = company.holdings.joinToString("     ") {
                "${it.displayName}: ${it.shares}"
            }
            row.addView(text(holdings, 14, 0xFFBFD1E5.toInt(), false))
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
            content.addView(row, params)
        }
        content.addView(text("PUBLIC MARKET HISTORY", 18, 0xFFFFD36A.toInt(), true))
        floor.marketHistory.takeLast(6).asReversed().forEach { history ->
            val prices = history.companies.entries.joinToString("   ") {
                "${it.key.displayName}: ₹${it.value.price}"
            }
            content.addView(text("Period ${history.bargainPeriod}  $prices", 13, 0xFFFFFFFF.toInt(), false))
        }
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean): TextView =
        TextView(context).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(4, 8, 4, 8)
        }
}
