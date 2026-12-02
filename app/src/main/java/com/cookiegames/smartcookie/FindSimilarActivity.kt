package com.cookiegames.smartcookie

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import okhttp3.Call
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** Standalone AliExpress image-similarity screen. */
class FindSimilarActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_PRODUCT_URL = "com.cookiegames.smartcookie.EXTRA_PRODUCT_URL"
        private const val MAX_PRODUCT_IMAGES = 36
    }

    private lateinit var statusView: TextView
    private lateinit var galleryView: WebView
    private lateinit var resultsView: WebView
    private lateinit var sourceView: WebView
    private lateinit var loadingOverlay: FrameLayout
    private var resultsDialog: BottomSheetDialog? = null
    private var productId = ""
    private var skuId = ""
    private var skuStock: Int? = null
    private var pageId = "fzbibbqcaqusrdsw19535be6a08245a2f104889c2f"
    private var productImages: List<String> = emptyList()
    private var selectedImage = ""
    private var extractionAttempts = 0
    private var extractionFinished = false
    private var productPageUrl = ""
    private var currentSearchCall: Call? = null
    private var searchSequence = 0
    private val similarSearchClient = AliExpressSimilarSearchClient()

    private val pageColor = Color.rgb(247, 248, 250)
    private val muted = Color.rgb(112, 118, 128)
    private val brand = Color.rgb(230, 45, 52)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        val root = FrameLayout(this).apply {
            setBackgroundColor(pageColor)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageColor)
        }
        galleryView = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                @Suppress("DEPRECATION")
                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                    if (url.isNullOrBlank()) return true
                    val uri = Uri.parse(url)
                    if (uri.scheme == "nezzer") {
                        if (uri.host == "select") uri.getQueryParameter("image")?.let { selectImage(it) }
                        return true
                    }
                    return true
                }
            }
        }
        // The product photo replaces the title/header and extends behind the status bar.
        content.addView(galleryView, LinearLayout.LayoutParams(-1, dp(286)))

        statusView = TextView(this).apply {
            text = "جارٍ تحميل صور المنتج من AliExpress…"
            textSize = 12f
            setTextColor(muted)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        content.addView(statusView, LinearLayout.LayoutParams(-1, dp(38)))

        // Results are displayed in a modal bottom sheet after the live search completes.
        resultsView = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    statusView.text = "جارٍ تجهيز نافذة المنتجات المشابهة…"
                }
            }
        }

        // A separate page renderer reads the actual product page and its image variants.
        sourceView = WebView(this).apply {
            alpha = 0f
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (url.isNullOrBlank() || !isAliExpressHost(Uri.parse(url).host.orEmpty())) return
                    productPageUrl = url
                    view?.let { page -> page.postDelayed({ extractProductData(page) }, 900L) }
                }
            }
        }
        content.addView(sourceView, LinearLayout.LayoutParams(-1, dp(1)))
        root.addView(content, FrameLayout.LayoutParams(-1, -1))

        loadingOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(55, 255, 255, 255))
            visibility = View.VISIBLE
            isClickable = true
        }
        val spinner = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = android.content.res.ColorStateList.valueOf(brand)
        }
        loadingOverlay.addView(
            spinner,
            FrameLayout.LayoutParams(dp(54), dp(54), Gravity.CENTER)
        )
        root.addView(
            loadingOverlay,
            FrameLayout.LayoutParams(-1, -1)
        )
        setContentView(root)

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(sourceView, true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(resultsView, true)

        val productUrl = normalizeProductUrl(intent.getStringExtra(EXTRA_PRODUCT_URL).orEmpty().trim())
        if (productUrl.isBlank()) {
            statusView.text = "رابط AliExpress غير صالح"
            setLoading(false)
            showMessagePage("أدخل رابط منتج AliExpress صالحاً ثم أعد المحاولة.")
            showResultsBottomSheet()
            return
        }
        productId = Regex("/(?:item|i)/(\\d{8,})").find(productUrl)?.groupValues?.getOrNull(1).orEmpty()
        statusView.text = "جارٍ فتح صفحة المنتج واستخراج الصور…"
        setLoading(true)
        sourceView.loadUrl(productUrl)
    }

    private fun extractProductData(webView: WebView) {
        if (extractionFinished || isFinishing || isDestroyed) return
        extractionAttempts++
        val script = """
            (function() {
              var selectors = [
                '[class*="swiper"]','[class*="slider"]','[class*="carousel"]',
                '[class*="gallery"]','[class*="image-view"]','[class*="imageView"]',
                '[class*="main-image"]','[data-spm*="gallery"]'
              ];
              var candidates = [];
              function isExcluded(el) {
                var node = el;
                for (var depth = 0; node && depth < 7; depth++, node = node.parentElement) {
                  var marker = ((node.className && node.className.toString()) || '') + ' ' +
                    (node.getAttribute && (node.getAttribute('data-spm') || '') || '');
                  if (/video|play-btn|thumbnail|thumb-list|preview-list/i.test(marker)) return true;
                  if (node.tagName === 'VIDEO' || node.tagName === 'SOURCE' || node.tagName === 'IFRAME') return true;
                }
                return false;
              }
              function imageUrl(img) {
                var values = [
                  img.currentSrc, img.getAttribute('src'), img.getAttribute('data-src'),
                  img.getAttribute('data-lazy-src'), img.getAttribute('data-zoom-image'),
                  img.getAttribute('data-original')
                ];
                for (var i = 0; i < values.length; i++) {
                  var value = (values[i] || '').trim().replace(/&amp;/g, '&');
                  if (value.indexOf('//') === 0) value = location.protocol + value;
                  if (/^https?:\/\//i.test(value) && /(alicdn[.]com|aliexpress-media[.]com)/i.test(value)) {
                    return value;
                  }
                }
                return '';
              }
              selectors.forEach(function(selector) {
                try {
                  document.querySelectorAll(selector).forEach(function(container) {
                    var marker = ((container.className && container.className.toString()) || '');
                    if (/thumb|thumbnail|video/i.test(marker)) return;
                    var imgs = Array.prototype.slice.call(container.querySelectorAll('img')).filter(function(img) {
                      if (isExcluded(img)) return false;
                      var rect = img.getBoundingClientRect();
                      var style = window.getComputedStyle(img);
                      if (style.display === 'none' || style.visibility === 'hidden' || Number(style.opacity) === 0) return false;
                      if (rect.width < Math.min(120, window.innerWidth * 0.35) ||
                          rect.height < 80) return false;
                      return !!imageUrl(img);
                    });
                    var unique = [];
                    imgs.forEach(function(img) {
                      var url = imageUrl(img);
                      if (url && unique.indexOf(url) < 0) unique.push(url);
                    });
                    if (unique.length) {
                      var rect = container.getBoundingClientRect();
                      var score = Math.min(unique.length, 12) * 100 +
                        Math.min(rect.width, window.innerWidth) +
                        (rect.top < window.innerHeight ? 50 : 0);
                      candidates.push({images: unique, score: score, area: rect.width * rect.height});
                    }
                  });
                } catch (_) {}
              });
              candidates.sort(function(a, b) {
                return b.score - a.score || b.area - a.area;
              });
              var found = candidates.length ? candidates[0].images : [];
              var scripts = Array.prototype.map.call(document.scripts, function(s) { return s.textContent || ''; }).join(' ');
              var sku = new RegExp('skuId.{0,30}([0-9]{6,})', 'i').exec(scripts);
              var stock = new RegExp('skuStock.{0,20}([0-9]{1,})', 'i').exec(scripts);
              return JSON.stringify({
                images: found.slice(0,36),
                productId: (location.href.match(/item\/(\d+)/i)||[])[1]||'',
                skuId: sku ? sku[1] : '',
                stock: stock ? parseInt(stock[1],10) : null,
                pageId: (document.querySelector("a[st_page_id]") && document.querySelector("a[st_page_id]").getAttribute("st_page_id")) || "fzbibbqcaqusrdsw19535be6a08245a2f104889c2f"
              });
            })();
        """.trimIndent()
        webView.evaluateJavascript(script) { encoded ->
            if (isFinishing || isDestroyed || extractionFinished) return@evaluateJavascript
            try {
                val jsonText = JSONTokener(encoded ?: "null").nextValue() as? String
                if (jsonText == null) {
                    retryProductExtraction()
                    return@evaluateJavascript
                }
                val data = JSONObject(jsonText)
                val images = data.optJSONArray("images") ?: JSONArray()
                val urls = ArrayList<String>()
                for (i in 0 until images.length()) {
                    val candidate = images.optString(i)
                    if (candidate.startsWith("https://") && candidate !in urls) urls.add(candidate)
                }
                if (urls.isEmpty()) {
                    retryProductExtraction()
                    return@evaluateJavascript
                }
                extractionFinished = true
                productImages = urls.take(MAX_PRODUCT_IMAGES)
                data.optString("productId").takeIf { it.isNotBlank() }?.let { productId = it }
                skuId = data.optString("skuId")
                skuStock = if (data.isNull("stock")) null else data.optInt("stock")
                pageId = data.optString("pageId").ifBlank { pageId }
                renderGallery()
                statusView.text = "تم العثور على ${productImages.size} صورة في معرض المنتج. اختر صورة للبحث."
                selectImage(productImages.first())
            } catch (_: Exception) {
                retryProductExtraction()
            }
        }
    }

    private fun retryProductExtraction() {
        if (extractionAttempts < 5 && !isFinishing && !isDestroyed) {
            statusView.text = "جارٍ تحميل بيانات المنتج وصوره… (${extractionAttempts}/5)"
            sourceView.postDelayed({ extractProductData(sourceView) }, 1200L)
        } else {
            statusView.text = "لم تظهر صور المنتج في الصفحة بعد عدة محاولات."
            setLoading(false)
            showMessagePage("تعذر استخراج الصور من استجابة AliExpress. قد تكون الصفحة أعادت صفحة تحقق أو لم تُحمّل بيانات المنتج.")
            showResultsBottomSheet()
        }
    }

    private fun renderGallery() {
        if (productImages.isEmpty() || selectedImage.isBlank()) return
        val imageIndex = productImages.indexOf(selectedImage).coerceAtLeast(0)
        val imageArray = JSONArray().apply {
            productImages.forEach { put(it) }
        }
        val page = """
          <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
          <style>
          *{box-sizing:border-box}
          html,body{margin:0;width:100%;height:100%;overflow:hidden;background:#fff;touch-action:pan-y}
          .preview{width:100%;height:100%;display:flex;align-items:center;justify-content:center;background:#fff;overflow:hidden}
          .preview img{display:block;width:100%;height:100%;object-fit:contain;border:0;outline:0}
          </style></head><body>
          <div class="preview" id="preview"><img id="productImage" src="${html(selectedImage)}" draggable="false"></div>
          <script>
            (function(){
              var images=${imageArray};
              var index=$imageIndex;
              var startX=0,startY=0;
              var area=document.getElementById('preview');
              area.addEventListener('touchstart',function(e){
                if(!e.touches||!e.touches.length)return;
                startX=e.touches[0].clientX;startY=e.touches[0].clientY;
              },{passive:true});
              area.addEventListener('touchend',function(e){
                if(!e.changedTouches||!e.changedTouches.length)return;
                var dx=e.changedTouches[0].clientX-startX;
                var dy=e.changedTouches[0].clientY-startY;
                if(Math.abs(dx)<35||Math.abs(dx)<Math.abs(dy))return;
                var next=dx<0?index+1:index-1;
                if(next<0||next>=images.length)return;
                window.location.href='nezzer://select?image='+encodeURIComponent(images[next]);
              },{passive:true});
              var mouseX=null;
              area.addEventListener('mousedown',function(e){mouseX=e.clientX;});
              area.addEventListener('mouseup',function(e){
                if(mouseX===null)return;
                var dx=e.clientX-mouseX;mouseX=null;
                if(Math.abs(dx)<45)return;
                var next=dx<0?index+1:index-1;
                if(next>=0&&next<images.length)
                  window.location.href='nezzer://select?image='+encodeURIComponent(images[next]);
              });
            })();
          </script></body></html>
        """.trimIndent()
        galleryView.loadDataWithBaseURL("https://www.aliexpress.com/", page, "text/html", "UTF-8", null)
    }

    private fun selectImage(image: String) {
        if (image.isBlank()) return
        selectedImage = image
        if (productImages.isNotEmpty()) renderGallery()
        setLoading(true)
        resultsDialog?.dismiss()
        resultsDialog = null
        val osf = "detail_bigimg"
        currentSearchCall?.cancel()
        val requestNumber = ++searchSequence
        val cookies = CookieManager.getInstance().getCookie(productPageUrl).orEmpty()
        statusView.text = "جارٍ البحث عن منتجات مشابهة للصورة المحددة…"
        if (cookies.isBlank()) {
            statusView.text = "تعذر بدء البحث: جلسة AliExpress غير متاحة."
            setLoading(false)
            showMessagePage("لم يتم العثور على ملفات جلسة AliExpress اللازمة للبحث. أعد فتح صفحة المنتج ثم حاول مجدداً.")
            showResultsBottomSheet()
            return
        }
        currentSearchCall = similarSearchClient.search(
            cookieHeader = cookies,
            productPageUrl = productPageUrl,
            imageUrl = image,
            osf = osf,
            productId = productId,
            skuId = skuId,
            pageId = pageId
        ) { products, error ->
            runOnUiThread {
                if (requestNumber != searchSequence || isFinishing || isDestroyed) return@runOnUiThread
                if (products.isNotEmpty()) {
                    statusView.text = "عُثر على ${products.size} منتجاً مشابهاً"
                    setLoading(false)
                    renderProductCards(products)
                } else {
                    val reason = error ?: "لم تُرجع خدمة AliExpress نتائج لهذه الصورة."
                    statusView.text = "تعذر جلب المنتجات المشابهة"
                    setLoading(false)
                    showMessagePage("لم يتم الحصول على نتائج من خدمة البحث عن الصور.\n\nالتفاصيل: ${reason}")
                    showResultsBottomSheet()
                }
            }
        }
    }

    private fun renderProductCards(products: List<SimilarProductCard>) {
        val cards = products.joinToString("") { product ->
            val price = if (product.price.isNotBlank()) "<div class=\"price\">${html(product.price)}</div>" else ""
            val rating = if (product.rating.isNotBlank()) "<span>★ ${html(product.rating)}</span>" else ""
            val sold = if (product.sold.isNotBlank()) "<span>${html(product.sold)}</span>" else ""
            """<a class="card" href="${html(product.productUrl)}">
              <div class="photo"><img src="${html(product.imageUrl)}"></div>
              <div class="title">${html(product.title)}</div>$price
              <div class="meta">$rating $sold</div></a>"""
        }
        val page = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
          <style>*{box-sizing:border-box}body{margin:0;padding:10px;background:#f7f8fa;font-family:Arial,sans-serif}
          .grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px}
          .card{display:block;min-width:0;padding:8px;background:#fff;border:1px solid #e8eaf0;border-radius:12px;color:#24262b;text-decoration:none}
          .photo{height:158px;display:flex;align-items:center;justify-content:center;background:#fff}
          .photo img{max-width:100%;max-height:100%;object-fit:contain}
          .title{font-size:12px;line-height:1.4;height:34px;overflow:hidden;margin-top:7px}
          .price{font-size:15px;font-weight:bold;color:#e62d34;margin-top:7px}
          .meta{display:flex;justify-content:space-between;gap:5px;color:#777;font-size:10px;margin-top:6px}</style>
          </head><body><div class="grid">$cards</div></body></html>"""
        resultsView.loadDataWithBaseURL("https://www.aliexpress.com/", page, "text/html", "UTF-8", null)
        showResultsBottomSheet()
    }
    private fun setLoading(show: Boolean) {
        if (::loadingOverlay.isInitialized) {
            loadingOverlay.visibility = if (show) View.VISIBLE else View.GONE
        }
    }

    private fun showResultsBottomSheet() {
        if (isFinishing || isDestroyed) return
        resultsDialog?.dismiss()
        (resultsView.parent as? ViewGroup)?.removeView(resultsView)

        val sheetContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val heading = TextView(this).apply {
            text = "منتجات مشابهة"
            textSize = 18f
            setTextColor(Color.rgb(35, 38, 44))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(12))
        }
        sheetContent.addView(heading, LinearLayout.LayoutParams(-1, dp(54)))
        sheetContent.addView(resultsView, LinearLayout.LayoutParams(-1, dp(560)))

        val dialog = BottomSheetDialog(this)
        dialog.setContentView(sheetContent)
        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            bottomSheet?.let {
                val behavior = BottomSheetBehavior.from(it)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
            }
        }
        dialog.setOnDismissListener {
            (resultsView.parent as? ViewGroup)?.removeView(resultsView)
            if (resultsDialog === dialog) resultsDialog = null
        }
        resultsDialog = dialog
        dialog.show()
    }

    private fun showMessagePage(message: String) {
        val page = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
          <style>body{font-family:Arial;background:#f7f8fa;color:#555;display:flex;align-items:center;
          justify-content:center;text-align:center;padding:24px;min-height:70vh;box-sizing:border-box}</style>
          </head><body>${html(message)}</body></html>"""
        resultsView.loadDataWithBaseURL("https://www.aliexpress.com/", page, "text/html", "UTF-8", null)
    }

    private fun normalizeProductUrl(raw: String): String {
        if (raw.isBlank()) return ""
        if (raw.startsWith("aliexpress://", true)) {
            val deepLink = Uri.parse(raw)
            val id = deepLink.getQueryParameter("productId")
                ?: deepLink.getQueryParameter("itemId")
                ?: deepLink.getQueryParameter("shareId")
                ?: Regex("(\\d{8,})").find(raw)?.value
            if (!id.isNullOrBlank()) return "https://www.aliexpress.com/item/$id.html"
            val embedded = deepLink.getQueryParameter("url") ?: deepLink.getQueryParameter("shareUrl")
            if (!embedded.isNullOrBlank()) return normalizeProductUrl(embedded)
            return ""
        }
        val candidate = when {
            raw.startsWith("http://", true) || raw.startsWith("https://", true) -> raw
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("www.", true) || raw.startsWith("m.aliexpress.", true) ||
                raw.startsWith("aliexpress.", true) -> "https://$raw"
            else -> raw
        }
        return try {
            val uri = Uri.parse(candidate)
            if (isAliExpressHost(uri.host.orEmpty())) candidate else ""
        } catch (_: Exception) { "" }
    }

    private fun isAliExpressHost(host: String): Boolean {
        val value = host.lowercase()
        return value == "aliexpress.com" || value.endsWith(".aliexpress.com") ||
            value == "aliexpress.us" || value.endsWith(".aliexpress.us") ||
            value == "aliexpress.ru" || value.endsWith(".aliexpress.ru")
    }

    private fun html(value: String): String = value.replace("&", "&amp;")
        .replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        currentSearchCall?.cancel()
        currentSearchCall = null
        resultsDialog?.dismiss()
        resultsDialog = null
        listOf(sourceView, galleryView, resultsView).forEach {
            it.stopLoading()
            it.loadUrl("about:blank")
            it.removeAllViews()
            it.destroy()
        }
        super.onDestroy()
    }
}