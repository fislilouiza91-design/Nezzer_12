package com.cookiegames.smartcookie

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** Standalone presentation screen; live AliExpress results will be connected next. */
class FindSimilarActivity : AppCompatActivity() {
    companion object { const val EXTRA_PRODUCT_URL = "com.cookiegames.smartcookie.EXTRA_PRODUCT_URL" }
    private val pageColor = Color.rgb(247, 248, 250)
    private val ink = Color.rgb(28, 30, 35)
    private val muted = Color.rgb(115, 120, 130)
    private val brand = Color.rgb(255, 59, 48)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = pageColor
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageColor)
        }
        root.addView(buildHeader())
        val scroll = ScrollView(this).apply { fillViewport = true; isVerticalScrollBarEnabled = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(28))
        }
        content.addView(sectionTitle("صور المنتج", "اختر صورة لمقارنة المنتجات"))
        content.addView(buildImageRail())
        content.addView(buildProductLinkCard())
        val resultsHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(25), 0, dp(13))
        }
        resultsHeader.addView(TextView(this).apply {
            text = "منتجات مشابهة"; textSize = 19f; setTextColor(ink); typeface = Typeface.DEFAULT_BOLD
        }, LinearLayout.LayoutParams(0, -2, 1f))
        resultsHeader.addView(TextView(this).apply {
            text = "حسب الصورة المحددة"; textSize = 11f; setTextColor(brand)
            setPadding(dp(10), dp(6), dp(10), dp(6)); background = rounded(Color.rgb(255, 235, 233), dp(18))
        })
        content.addView(resultsHeader)
        content.addView(buildEmptyResults())
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun buildHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(18), dp(14))
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.rgb(220, 35, 43), brand))
        }
        header.addView(TextView(this).apply {
            text = "‹"; textSize = 34f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(42), dp(48)))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this).apply {
            text = "Find Similar"; textSize = 21f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        })
        titles.addView(TextView(this).apply {
            text = "اكتشف منتجات تشبه اختيارك"; textSize = 12f; setTextColor(Color.rgb(255, 230, 230))
            setPadding(0, dp(2), 0, 0)
        })
        header.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(TextView(this).apply { text = "✦"; textSize = 24f; setTextColor(Color.WHITE) })
        return header
    }

    private fun sectionTitle(title: String, subtitle: String): View {
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(TextView(this).apply {
            text = title; textSize = 19f; setTextColor(ink); typeface = Typeface.DEFAULT_BOLD
        })
        column.addView(TextView(this).apply {
            text = subtitle; textSize = 12f; setTextColor(muted); setPadding(0, dp(4), 0, dp(12))
        })
        return column
    }

    private fun buildImageRail(): View {
        val rail = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        repeat(4) { index ->
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = rounded(Color.WHITE, dp(14), Color.rgb(229, 232, 237))
                setPadding(dp(8), dp(8), dp(8), dp(8))
            }
            tile.addView(TextView(this).apply {
                text = if (index == 0) "＋" else "◇"; textSize = 28f; gravity = Gravity.CENTER
                setTextColor(Color.rgb(190, 195, 203)); background = rounded(pageColor, dp(10))
            }, LinearLayout.LayoutParams(dp(76), dp(76)))
            tile.addView(TextView(this).apply {
                text = if (index == 0) "الصورة الأساسية" else "صورة ${index + 1}"
                textSize = 10f; setTextColor(muted); gravity = Gravity.CENTER; maxLines = 1
                setPadding(0, dp(7), 0, 0)
            })
            val params = LinearLayout.LayoutParams(dp(100), dp(126))
            if (index > 0) params.marginStart = dp(10)
            row.addView(tile, params)
        }
        rail.addView(row)
        return rail
    }

    private fun buildProductLinkCard(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, dp(14), Color.rgb(232, 234, 238))
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        card.addView(TextView(this).apply { text = "رابط المنتج"; textSize = 12f; setTextColor(muted) })
        val url = intent.getStringExtra(EXTRA_PRODUCT_URL).orEmpty()
        card.addView(TextView(this).apply {
            text = url.ifBlank { "لم يتم تمرير رابط المنتج" }; textSize = 12f; setTextColor(ink)
            maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, dp(5), 0, 0)
        })
        val params = LinearLayout.LayoutParams(-1, -2); params.topMargin = dp(16); card.layoutParams = params
        return card
    }

    private fun buildEmptyResults(): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = rounded(Color.WHITE, dp(18), Color.rgb(232, 234, 238))
            setPadding(dp(22), dp(30), dp(22), dp(30))
        }
        card.addView(TextView(this).apply {
            text = "⌕"; textSize = 48f; setTextColor(Color.rgb(210, 215, 222)); gravity = Gravity.CENTER
        })
        card.addView(TextView(this).apply {
            text = "ستظهر المنتجات المشابهة هنا"; textSize = 16f; setTextColor(ink)
            typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(7))
        })
        card.addView(TextView(this).apply {
            text = "واجهة البحث جاهزة. يجري استكمال ربط بيانات الصور والخيارات بنتائج AliExpress."
            textSize = 12f; setTextColor(muted); gravity = Gravity.CENTER; setLineSpacing(dp(3).toFloat(), 1f)
        })
        val params = LinearLayout.LayoutParams(-1, -2); params.bottomMargin = dp(20); card.layoutParams = params
        return card
    }

    private fun rounded(color: Int, radius: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color); cornerRadius = radius.toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
