package com.cookiegames.smartcookie

import com.bumptech.glide.Glide
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.Dialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Calendar

class NezzerActivity : AppCompatActivity() {

    private lateinit var urlInput: EditText
    private lateinit var startButton: MaterialButton
    private lateinit var visibleWebView: WebView
    private lateinit var searchInterface: LinearLayout
    private lateinit var loadingOverlay: LinearLayout
    private lateinit var currencySelector: MaterialCardView
    private lateinit var currencyText: TextView
    private lateinit var sharedPrefs: SharedPreferences

    // متغيرات جديدة لنظام الموافقة الشفافة
    private lateinit var consentPrefs: SharedPreferences
    private val CONSENT_KEY = "has_affiliate_consent"
    private val TERMS_SHOWN_KEY = "terms_shown_once"

    private var selectedCurrency = "AUTO"
    private var detectedIPCurrency: String? = null

    private var captchaResolvedCount = 0
    private val MAX_AUTO_RETRIES = 5
    private var isHandlingCaptchaResolution = false
    private var isAutoRetryAfterCaptcha = false
    private var currentPage = 1
    private val MAX_PAGES = 3
    private var isLoadingMore = false
    private var hasInjected = false
    private var currentStreamId: String? = null
    private var currentSortMode = "popular"
    private var hasMoreRelevantPages = true
    private var currentSeedProductId: String? = null
    private var currentSeedImage: String? = null
    private var seedProductForPage2: Product? = null
    private var seedProductForPage3: Product? = null
    private var originalProductTitle: String = ""
    private var originalProductImage: String = ""
    private var originalProductId: String = ""
    private var loadRetryCount = 0
    private var currentProductUrl = ""
    private var isRetrying = false
    private var isSolvingCaptcha = false
    private val allLoadedProducts = mutableListOf<Product>()
    private lateinit var adapter: ProductAdapter
    private var bottomSpinner: ProgressBar? = null
    private var resultsDialog: BottomSheetDialog? = null
    private var isStartingNewSearch = false

    // AliExpress image-search WebView flow. The same authenticated WebView session
    // is reused so AliExpress handles its own upload and search request.
    private var isImageSearchMode = false
    private var imageSearchUploadSelected = false
    private var imageSearchPageReady = false
    private var imageSearchUploadInjected = false
    private var imageSearchImageBase64 = ""
    private var imageSearchPollCount = 0
    private var imageSearchResultReported = false
    private var pendingCameraImageUri: Uri? = null
    private val imageSearchPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onImageSearchImageSelected(uri)
        else if (isImageSearchMode) resetImageSearchWithMessage("No image selected")
    }
    private val imageSearchCamera = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingCameraImageUri
        pendingCameraImageUri = null
        if (success && uri != null) onImageSearchImageSelected(uri)
        else if (isImageSearchMode) resetImageSearchWithMessage("The photo was not captured")
    }

    private val timeoutHandler = Handler(Looper.getMainLooper())
    private var pendingProductRetryRunnable: Runnable? = null

    private val strictFiveSecondRunnable = Runnable {
        // Never reload while the user is solving a CAPTCHA.
        if (isSolvingCaptcha || isCaptchaUrl(visibleWebView.url)) return@Runnable
        if (hasInjected) return@Runnable
        if (loadingOverlay.visibility == View.VISIBLE || isLoadingMore) {
            val currentUrl = visibleWebView.url ?: ""
            if (!currentUrl.contains("/item/") && !currentUrl.contains("/i/")) {
                retryLoadingProduct("5s Timeout")
            }
        }
    }

    private val pageLoadTimeoutRunnable = Runnable {
        if (isSolvingCaptcha || isCaptchaUrl(visibleWebView.url)) return@Runnable
        if (loadingOverlay.visibility == View.VISIBLE) {
            retryLoadingProduct(getString(R.string.nezzer_retry_timeout))
        }
    }

    private val fetchResultsTimeoutRunnable = Runnable {
        if (isSolvingCaptcha || isCaptchaUrl(visibleWebView.url)) return@Runnable
        if (loadingOverlay.visibility == View.VISIBLE) {
            retryLoadingProduct(getString(R.string.nezzer_retry_no_results))
        }
    }

    // Keep the three-second silent guard, but never reload while the product
    // search request has already been injected and is waiting for its response.
    private val silentRetryRunnable = Runnable {
        if (isSolvingCaptcha || isCaptchaUrl(visibleWebView.url)) return@Runnable
        if (hasInjected) return@Runnable
        if ((loadingOverlay.visibility == View.VISIBLE || isLoadingMore) &&
            currentProductUrl.isNotEmpty()) {
            retryLoadingProduct("Silent retry timeout")
        }
    }

    // After CAPTCHA, reload the original product URL so AliExpress can finish
    // its authenticated page initialization with the newly accepted cookies.
    // The normal page-progress pipeline then injects the product search API.
    private fun handleCaptchaResolved() {
        if (!isSolvingCaptcha || isHandlingCaptchaResolution) return
        isHandlingCaptchaResolution = true
        isSolvingCaptcha = false

        timeoutHandler.removeCallbacks(silentRetryRunnable)
        timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
        timeoutHandler.removeCallbacks(pageLoadTimeoutRunnable)
        timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
        pendingProductRetryRunnable?.let { timeoutHandler.removeCallbacks(it) }
        pendingProductRetryRunnable = null
        isRetrying = false

        if (currentProductUrl.isBlank()) {
            isHandlingCaptchaResolution = false
            return
        }

        // Reset only the request state. Do not clear cookies or caches.
        hasInjected = false
        loadingOverlay.visibility = View.VISIBLE
        visibleWebView.visibility = View.VISIBLE
        searchInterface.visibility = View.GONE

        visibleWebView.postDelayed({
            if (!isFinishing && !isDestroyed && !isSolvingCaptcha &&
                currentProductUrl.isNotBlank()) {
                timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
                timeoutHandler.postDelayed(strictFiveSecondRunnable, 5000L)
                visibleWebView.stopLoading()
                loadRequestedProductUrl(currentProductUrl)
            }
            isHandlingCaptchaResolution = false
        }, 700L)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_nezzer)

        urlInput = findViewById(R.id.urlInput)
        startButton = findViewById(R.id.startButton)
        visibleWebView = findViewById(R.id.visibleWebView)
        searchInterface = findViewById(R.id.searchInterface)
        loadingOverlay = findViewById(R.id.loadingOverlay)
        currencySelector = findViewById(R.id.currencySelector)
        currencyText = findViewById(R.id.currencyText)
        applyResponsiveLayout(resources.configuration.orientation)

        // Remove stale product data once when the app process starts.
        // This deliberately does not touch account data, cookies, or preferences.
        clearProductDataOnAppStart()

        // تهيئة SharedPreferences للموافقة
        consentPrefs = getSharedPreferences("NezzerConsentPrefs", Context.MODE_PRIVATE)

        // إضافة زر المعلومات العائم؛ نافذة الشروط لا تفتح تلقائياً.
        // تفتح فقط عندما يضغط المستخدم زر المعلومات.
        addInfoButton()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (resultsDialog != null && resultsDialog!!.isShowing) {
                    resultsDialog!!.dismiss()
                    resultsDialog = null
                    return
                }
                if (searchInterface.visibility == View.VISIBLE) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                    return
                }
                resetToSearchState()
            }
        })

        urlInput.addTextChangedListener(object : android.text.TextWatcher {
            var isFormatting = false
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (isFormatting) return
                val text = s.toString()
                if (text.contains("http") && (text.contains(" ") || text.contains("\n"))) {
                    val extractedUrl = extractUrlFromText(text)
                    if (extractedUrl != null && extractedUrl != text) {
                        isFormatting = true
                        urlInput.setText(extractedUrl)
                        urlInput.setSelection(extractedUrl.length)
                        isFormatting = false
                    }
                }
            }
        })

        sharedPrefs = getSharedPreferences("NezzerPrefs", Context.MODE_PRIVATE)
        selectedCurrency = sharedPrefs.getString("selected_currency", "AUTO") ?: "AUTO"

        if (selectedCurrency != "AUTO") {
            currencyText.text = selectedCurrency
        } else {
            detectCurrencyByIP()
        }
        setupCurrencySelector()

        val webSettings = visibleWebView.settings
        webSettings.javaScriptEnabled = true
        webSettings.domStorageEnabled = true
        webSettings.useWideViewPort = true
        webSettings.loadWithOverviewMode = true
        webSettings.blockNetworkImage = false
        webSettings.loadsImagesAutomatically = true
        webSettings.setSupportMultipleWindows(false)
        webSettings.javaScriptCanOpenWindowsAutomatically = false
        webSettings.setGeolocationEnabled(false)
        webSettings.setSaveFormData(false)
        webSettings.setSavePassword(false)
        webSettings.userAgentString = "Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(visibleWebView, true)
        visibleWebView.addJavascriptInterface(WebAppInterface(), "AndroidInterface")

        handleShareIntent(intent)

        startButton.setOnClickListener {
            if (!isAutoRetryAfterCaptcha) {
                captchaResolvedCount = 0
            }
            val productUrl = urlInput.text.toString().trim()
            if (isAliExpressUrl(productUrl)) {
                startSearchProcess(productUrl)
            } else {
                Toast.makeText(this, getString(R.string.nezzer_error_invalid_link), Toast.LENGTH_SHORT).show()
            }
        }

        findViewById<MaterialButton>(R.id.imageSearchButton).setOnClickListener {
            startAliExpressImageSearch()
        }

        visibleWebView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                val currentUrl = view?.url ?: ""
                if (currentUrl.contains("aliexpress")) {
                    installCaptchaMonitor()
                }
                if (isImageSearchMode) return
                if (isSolvingCaptcha) return
                val progressThreshold = if (loadRetryCount > 0) 10 else 50
                val delayMs = 1000L
                if (newProgress >= progressThreshold && !hasInjected && currentUrl.contains("aliexpress") &&
                    (currentUrl.contains("/item/") || currentUrl.contains("/i/"))) {
                    hasInjected = true
                    timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
                    timeoutHandler.removeCallbacks(pageLoadTimeoutRunnable)
                    timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
                    timeoutHandler.removeCallbacks(silentRetryRunnable)
                    timeoutHandler.postDelayed(fetchResultsTimeoutRunnable, 15000)
                    val silentRetryDelay = 3000L
                    timeoutHandler.postDelayed(silentRetryRunnable, silentRetryDelay)
                    if (currentPage == 1) loadingOverlay.visibility = View.VISIBLE
                    injectApiCall(currentPage, delayMs)
                }
            }
        }

        visibleWebView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (isImageSearchMode && view != null) {
                    injectCookieBypasser()
                    handleImageSearchPageFinished(view, url ?: "")
                    return
                }
                injectCookieBypasser()
                if (url != null && url.contains("aliexpress")) {
                    installCaptchaMonitor()
                }
                if (url != null && (url.contains("/item/") || url.contains("/i/"))) {
                    timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
                }
            }

            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                super.onReceivedHttpError(view, request, errorResponse)
                if (request?.isForMainFrame == true && errorResponse?.statusCode == 404) {
                    if (isImageSearchMode) resetImageSearchWithMessage("AliExpress image-search page could not be opened")
                    else retryOnlyIfPageIsNotCaptcha("HTTP 404")
                }
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    if (isImageSearchMode) resetImageSearchWithMessage("Network error while opening AliExpress image search")
                    else retryOnlyIfPageIsNotCaptcha("Network Error")
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                if (isImageSearchMode || isSolvingCaptcha || isCaptchaUrl(url)) return
                if (loadRetryCount > 0 && url != null && url.contains("aliexpress") &&
                    (url.contains("/item/") || url.contains("/i/")) && !hasInjected) {
                    hasInjected = true
                    timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
                    timeoutHandler.removeCallbacks(pageLoadTimeoutRunnable)
                    timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
                    val retryDelay = 3000L
                    injectApiCall(currentPage, retryDelay)
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                if (url != null && url.startsWith("aliexpress://")) {
                    val idMatch = "shareId=(\\d+)".toRegex().find(url)?.groupValues?.get(1)
                    if (idMatch != null) {
                        view?.loadUrl("https://www.aliexpress.com/item/$idMatch.html")
                    }
                    return true
                }
                return super.shouldOverrideUrlLoading(view, url)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyResponsiveLayout(newConfig.orientation)
        if (resultsDialog?.isShowing == true) {
            val recycler = resultsDialog?.findViewById<RecyclerView>(R.id.recyclerView)
            (recycler?.layoutManager as? GridLayoutManager)?.spanCount =
                if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) 3 else 2
            if (::adapter.isInitialized) adapter.notifyDataSetChanged()
        }
    }

    private fun applyResponsiveLayout(orientation: Int) {
        val content = findViewById<LinearLayout>(R.id.searchContent) ?: return
        val brandColumn = findViewById<LinearLayout>(R.id.searchBrandColumn) ?: return
        val formColumn = findViewById<LinearLayout>(R.id.searchFormColumn) ?: return
        val logo = findViewById<View>(R.id.nezzerLogo) ?: return
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val landscape = orientation == Configuration.ORIENTATION_LANDSCAPE

        content.orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        content.setPadding(
            if (landscape) dp(20) else 0,
            if (landscape) 0 else dp(28),
            if (landscape) dp(20) else 0,
            if (landscape) 0 else dp(20)
        )
        content.gravity = Gravity.CENTER
        brandColumn.layoutParams = if (landscape) {
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.85f)
        } else {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        formColumn.layoutParams = if (landscape) {
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.5f).apply {
                marginStart = dp(12)
            }
        } else {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        brandColumn.gravity = Gravity.CENTER
        formColumn.gravity = Gravity.CENTER
        logo.layoutParams = LinearLayout.LayoutParams(dp(if (landscape) 76 else 100), dp(if (landscape) 76 else 100))

        val currencyParams = currencySelector.layoutParams as LinearLayout.LayoutParams
        currencyParams.topMargin = dp(if (landscape) 12 else 20)
        currencySelector.layoutParams = currencyParams

        val inputCard = urlInput.parent as? View
        val inputParams = inputCard?.layoutParams as? LinearLayout.LayoutParams
        inputParams?.let {
            it.topMargin = dp(if (landscape) 0 else 24)
            it.marginStart = dp(if (landscape) 8 else 24)
            it.marginEnd = dp(if (landscape) 8 else 24)
            inputCard.layoutParams = it
        }
        val buttonParams = startButton.layoutParams as? LinearLayout.LayoutParams
        buttonParams?.let {
            it.topMargin = dp(if (landscape) 14 else 24)
            it.marginStart = dp(if (landscape) 8 else 24)
            it.marginEnd = dp(if (landscape) 8 else 24)
            startButton.layoutParams = it
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (resultsDialog != null && resultsDialog!!.isShowing) {
                resultsDialog!!.dismiss()
                resultsDialog = null
                return true
            }
            if (searchInterface.visibility == View.VISIBLE) {
                return super.onKeyDown(keyCode, event)
            }
            resetToSearchState()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (isSolvingCaptcha && ev?.action == MotionEvent.ACTION_DOWN) {
            val jsRemoveBanner = """
                (function() {
                    var banner = document.getElementById('nezzer-captcha-banner');
                    if (banner) {
                        banner.style.opacity = '0';
                        setTimeout(function() { if (banner) banner.remove(); }, 200);
                    }
                })();
            """.trimIndent()
            visibleWebView.evaluateJavascript(jsRemoveBanner, null)
        }
        return super.dispatchTouchEvent(ev)
    }

    // =====================================================================
    // Terms of Use and Disclaimer dialog
    // =====================================================================
    private fun addInfoButton() {
        val density = resources.displayMetrics.density
        val size = (40 * density).toInt()
        val btn = TextView(this).apply {
            text = "ⓘ"
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_brand_red))
            }
            elevation = 100f
            setOnClickListener { showTermsAndConditionsDialog() }
        }
        val params = FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.END)
        params.topMargin = (12 * density).toInt()
        params.marginEnd = (12 * density).toInt()
        val content = findViewById<FrameLayout>(android.R.id.content)
        content?.addView(btn, params)

        // إظهار زر المعلومات في الشاشة الرئيسية فقط، وإخفاؤه أثناء البحث/التحميل/عرض النتائج.
        content?.viewTreeObserver?.addOnGlobalLayoutListener {
            btn.visibility = if (
                searchInterface.visibility == View.VISIBLE &&
                visibleWebView.visibility != View.VISIBLE &&
                loadingOverlay.visibility != View.VISIBLE
            ) View.VISIBLE else View.GONE
        }
    }

    private fun showTermsAndConditionsDialog() {
        val density = resources.displayMetrics.density
        fun dp(v: Float) = (v * density).toInt()
        fun dp(v: Int) = (v * density).toInt()

        val root = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            setBackgroundColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_screen_background))
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }

        // رأس النافذة: الاسم + زر الإغلاق
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleNezzer = TextView(this).apply {
            text = "Nezzer"
            setTextColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_brand_red))
            textSize = 24f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { gravity = Gravity.CENTER }
        }
        val closeBtn = TextView(this).apply {
            text = "✕"
            textSize = 22f
            setTextColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_text_secondary))
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        header.addView(titleNezzer)
        header.addView(closeBtn)
        container.addView(header)

        // خط فاصل
        val divider = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { bottomMargin = dp(14) }
            setBackgroundColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_card_border))
        }
        container.addView(divider)

        // عنوان القسم
        val secTitle = TextView(this).apply {
            text = getString(R.string.nezzer_terms_title)
            setTextColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_text_primary))
            textSize = 17f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(10))
        }
        container.addView(secTitle)

        val intro = TextView(this).apply {
            text = getString(R.string.nezzer_terms_intro)
            setTextColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_text_secondary))
            textSize = 14f
            setPadding(0, 0, 0, dp(10))
        }
        container.addView(intro)

        val bullets = listOf(
            getString(R.string.nezzer_terms_product_data),
            getString(R.string.nezzer_terms_no_personal_data),
            getString(R.string.nezzer_terms_research),
            getString(R.string.nezzer_terms_purchase_responsibility),
            getString(R.string.nezzer_terms_data_changes)
        )
        for (b in bullets) {
            val tv = TextView(this).apply {
                text = b
                setTextColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_text_secondary))
                textSize = 13f
                setPadding(dp(8), 0, 0, dp(8))
            }
            container.addView(tv)
        }

        // صندوق إفصاح الأفلييت (إطار برتقالي)
        val affBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setStroke(dp(2), Color.parseColor("#FF9800"))
                cornerRadius = 12f * density
                setColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_input_background))
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(8); bottomMargin = dp(18)
            }
        }
        val affHead = TextView(this).apply {
            text = getString(R.string.nezzer_affiliate_disclosure_title)
            setTextColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_brand_red))
            textSize = 14f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(6))
        }
        val affBody = TextView(this).apply {
            text = getString(R.string.nezzer_affiliate_disclosure_body)
            setTextColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_text_secondary))
            textSize = 13f
        }
        affBox.addView(affHead)
        affBox.addView(affBody)
        container.addView(affBox)

        // رابط سياسة الخصوصية
        val privacy = TextView(this).apply {
            text = getString(R.string.nezzer_privacy_policy)
            setTextColor(Color.parseColor("#1976D2"))
            textSize = 14f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(6))
        }
        privacy.setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://nezzer.pages.dev/")))
            } catch (e: Exception) {
                Toast.makeText(this, getString(R.string.nezzer_error_privacy_policy), Toast.LENGTH_SHORT).show()
            }
        }
        container.addView(privacy)

        // حقوق النشر مع السنة الديناميكية
        val year = Calendar.getInstance().get(Calendar.YEAR)
        val copyright = TextView(this).apply {
            text = getString(R.string.nezzer_copyright, year)
            setTextColor(Color.parseColor("#999999"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(8))
        }
        container.addView(copyright)

        root.addView(container)

        val dialog = Dialog(this)
        dialog.setContentView(root)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        closeBtn.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }
    // =====================================================================
    // نهاية نافذة الشروط
    // =====================================================================

    private fun injectCookieBypasser() {
        val js = """
            (function() {
                var attempts = 0;
                var maxAttempts = 20; 
                var interval = setInterval(function() {
                    attempts++;
                    var elements = document.querySelectorAll('button, a, div[role="button"], span');
                    for (var i = 0; i < elements.length; i++) {
                        var el = elements[i];
                        var text = (el.innerText || el.textContent || '').toLowerCase().trim();
                        if (text === 'accept' || text === 'accept all' || text === 'accepter' || 
                            text === 'accepter les cookies' || text === 'accept cookies' || text === 'tout accepter' || 
                            text === 'agree' || text === 'allow all' || text === 'قبول' || text === 'موافق' || 
                            text === 'موافق على الكل' || text === 'قبول الكل' || text === '同意' || text === '接受' || 
                            text === 'aceptar' || text === 'aceptar todo' || text === 'akzeptieren' || 
                            text === 'alle akzeptieren' || text === 'accetta tutto') {
                            if (el.offsetParent !== null) {
                                el.click();
                                clearInterval(interval);
                                return;
                            }
                        }
                    }
                    if (attempts >= maxAttempts) clearInterval(interval);
                }, 500);
            })();
        """.trimIndent()
        visibleWebView.evaluateJavascript(js, null)
    }

    private fun isAliExpressUrl(url: String): Boolean {
        val value = url.trim()
        if (value.isEmpty()) return false
        return try {
            val uri = Uri.parse(value)
            val scheme = uri.scheme?.lowercase()
            if (scheme == "aliexpress") {
                // Only accept recognized share links containing a numeric product/share ID.
                return Regex("(?:^|[?&])shareId=\\d+(?:&|$)", RegexOption.IGNORE_CASE)
                    .containsMatchIn(uri.encodedQuery.orEmpty())
            }
            if (scheme != "http" && scheme != "https") return false
            val host = uri.host?.lowercase()?.trimEnd('.') ?: return false
            val allowedRoots = setOf("aliexpress.com", "aliexpress.us", "aliexpress.ru")
            allowedRoots.any { host == it || host.endsWith(".$it") }
        } catch (e: Exception) {
            false
        }
    }

    private fun extractUrlFromText(text: String): String? {
        val trimmedText = text.trim()
        if (trimmedText.startsWith("aliexpress://", ignoreCase = true)) {
            val idMatch = "shareId=(\\d+)".toRegex(RegexOption.IGNORE_CASE)
                .find(trimmedText)?.groupValues?.get(1)
            if (idMatch != null) return "https://www.aliexpress.com/item/$idMatch.html"
            return trimmedText.takeIf { isAliExpressUrl(it) }
        }
        if (isAliExpressUrl(trimmedText) && !trimmedText.contains(Regex("\\s"))) {
            return trimmedText
        }
        // When text is shared with other content, extract only an AliExpress URL.
        val aliexpressRegex =
            "https?://[a-zA-Z0-9.-]*aliexpress\\.[a-zA-Z]+(?:/[^\\s]*)?".toRegex(RegexOption.IGNORE_CASE)
        val match = aliexpressRegex.find(text) ?: return null
        val extracted = match.value.trimEnd('.', ',', ')', ']', '"', '\'', '،', '؟', '!', '؛', '。')
        return extracted.takeIf { isAliExpressUrl(it) }
    }

    // Detect CAPTCHA from the page itself, even when AliExpress keeps the product URL.
    private fun installCaptchaMonitor() {
        val js = """
            (function() {
                if (window.__nezzerCaptchaMonitorInstalled) return;
                window.__nezzerCaptchaMonitorInstalled = true;
                window.__nezzerCaptchaWasFound = false;
                window.__nezzerPageNotFoundReported = false;
                var clearChecks = 0;
                function hasCaptcha() {
                    var url = (location.href || '').toLowerCase();
                    var title = (document.title || '').toLowerCase();
                    var body = ((document.body && document.body.innerText) || '').toLowerCase();
                    return url.indexOf('punish') >= 0 || url.indexOf('captcha') >= 0 ||
                        url.indexOf('_____tmd_____') >= 0 || title.indexOf('captcha') >= 0 ||
                        title.indexOf('robot') >= 0 ||
                        !!document.querySelector('#nc_1_wrapper, .nc-container, .baxia-dialog, iframe[src*="captcha"], iframe[src*="recaptcha"]') ||
                        body.indexOf('captcha') >= 0 || body.indexOf('robot') >= 0 ||
                        body.indexOf('unusual traffic') >= 0 || body.indexOf('verify you are human') >= 0 ||
                        body.indexOf('security verification') >= 0 || body.indexOf('robot check') >= 0;
                }
                function productPageReady() {
                    return /\/(item|i)\/\d+/.test(location.pathname) &&
                        !!document.querySelector('h1, [class*="product-title"], [class*="title--"]');
                }
                function isProductNotFoundPage() {
                    var title = (document.title || '').toLowerCase();
                    var body = ((document.body && document.body.innerText) || '')
                        .toLowerCase().replace(/\s+/g, ' ').trim();

                    return body.indexOf('the page you requested can not be found') >= 0 ||
                        body.indexOf('the page you requested cannot be found') >= 0 ||
                        body.indexOf('sorry, the page you requested') >= 0 ||
                        body.indexOf('page not found') >= 0 ||
                        title.indexOf('page not found') >= 0;
                }
                setInterval(function() {
                    if (hasCaptcha()) {
                        clearChecks = 0;
                        if (!window.__nezzerCaptchaWasFound) {
                            window.__nezzerCaptchaWasFound = true;
                            try { AndroidInterface.onCaptchaFound(); } catch (e) {}
                        }
                        return;
                    }

                    // Detect AliExpress' visible "page not found" error even when
                    // the address bar still contains the original product URL.
                    if (!window.__nezzerPageNotFoundReported && isProductNotFoundPage()) {
                        window.__nezzerPageNotFoundReported = true;
                        try { AndroidInterface.onErrorPageFound(); } catch (e) {}
                        return;
                    }

                    if (window.__nezzerCaptchaWasFound && productPageReady()) {
                        clearChecks++;
                        // Require the product page to remain clear for about 1 second.
                        // Poll every 250 ms so this is a real stability window, not a single check.
                        if (clearChecks >= 4) {
                            window.__nezzerCaptchaWasFound = false;
                            clearChecks = 0;
                            try { AndroidInterface.onCaptchaResolved(); } catch (e) {}
                        }
                    } else {
                        clearChecks = 0;
                    }
                }, 250);
            })();
        """.trimIndent()
        visibleWebView.evaluateJavascript(js, null)
    }

    private fun retryOnlyIfPageIsNotCaptcha(reason: String) {
        if (isSolvingCaptcha || isCaptchaUrl(visibleWebView.url)) return
        val js = """
            (function() {
                var url = (location.href || '').toLowerCase();
                var title = (document.title || '').toLowerCase();
                var body = ((document.body && document.body.innerText) || '').toLowerCase();
                return url.indexOf('punish') >= 0 || url.indexOf('captcha') >= 0 ||
                    url.indexOf('_____tmd_____') >= 0 || title.indexOf('captcha') >= 0 ||
                    title.indexOf('robot') >= 0 ||
                    !!document.querySelector('#nc_1_wrapper, .nc-container, .baxia-dialog, iframe[src*="captcha"], iframe[src*="recaptcha"]') ||
                    body.indexOf('unusual traffic') >= 0 || body.indexOf('verify you are human') >= 0 ||
                    body.indexOf('security verification') >= 0 || body.indexOf('robot check') >= 0;
            })();
        """.trimIndent()
        visibleWebView.evaluateJavascript(js) { result ->
            if (result == "true") {
                runOnUiThread {
                    isSolvingCaptcha = true
                    isRetrying = false
                    timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
                    timeoutHandler.removeCallbacks(pageLoadTimeoutRunnable)
                    timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
                    timeoutHandler.removeCallbacks(silentRetryRunnable)
                    loadingOverlay.visibility = View.GONE
                    visibleWebView.visibility = View.VISIBLE
                }
            } else {
                runOnUiThread { retryLoadingProduct(reason) }
            }
        }
    }

    private fun isCaptchaUrl(url: String?): Boolean {
        val value = url.orEmpty().lowercase()
        return value.contains("punish") ||
            value.contains("captcha") ||
            value.contains("_____tmd_____")
    }

    private fun retryLoadingProduct(reason: String) {
        // Ignore network callbacks while a CAPTCHA is active.
        if (isSolvingCaptcha || isCaptchaUrl(visibleWebView.url)) return
        if (isRetrying) return
        isRetrying = true
        timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
        timeoutHandler.removeCallbacks(pageLoadTimeoutRunnable)
        timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
        timeoutHandler.removeCallbacks(silentRetryRunnable)
        // Limit automatic retries so a persistent failure cannot loop forever.
        if (loadRetryCount >= MAX_AUTO_RETRIES) {
            isRetrying = false
            if (currentPage == 1) loadingOverlay.visibility = View.GONE
            Toast.makeText(this, getString(R.string.nezzer_retry_no_results), Toast.LENGTH_SHORT).show()
            return
        }
        loadRetryCount++
        if (currentPage == 1) loadingOverlay.visibility = View.VISIBLE
        pendingProductRetryRunnable?.let { timeoutHandler.removeCallbacks(it) }
        pendingProductRetryRunnable = Runnable {
            if (!isSolvingCaptcha && !isCaptchaUrl(visibleWebView.url) &&
                currentProductUrl.isNotEmpty()) {
                hasInjected = false
                visibleWebView.loadUrl(currentProductUrl)
                timeoutHandler.postDelayed(strictFiveSecondRunnable, 5000L)
            }
            isRetrying = false
            pendingProductRetryRunnable = null
        }
        timeoutHandler.postDelayed(pendingProductRetryRunnable!!, 1000L)
    }

    private fun detectCurrencyByIP() {
        Thread {
            try {
                val url = URL("https://ipapi.co/json/")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.setRequestProperty("User-Agent", "Mozilla/5.0")
                if (conn.responseCode == 200) {
                    val response = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(response)
                    val detectedCurrency = json.optString("currency", "USD")
                    if (detectedCurrency.isNotEmpty()) {
                        runOnUiThread {
                            detectedIPCurrency = detectedCurrency
                            if (selectedCurrency == "AUTO") {
                                currencyText.text = detectedCurrency
                            }
                        }
                    }
                }
            } catch (e: Exception) { e.printStackTrace() }
        }.start()
    }

    private fun getCurrencyFullName(code: String?): String {
        if (code.isNullOrEmpty()) return getString(R.string.nezzer_currency_auto_detecting)
        val resourceName = "nezzer_currency_${code.lowercase()}"
        val resId = resources.getIdentifier(resourceName, "string", packageName)
        return if (resId != 0) {
            getString(resId)
        } else {
            getString(R.string.nezzer_currency_auto_format, code)
        }
    }

    private fun setupCurrencySelector() {
        currencySelector.setOnClickListener {
            val currenciesList = mutableListOf<String>()
            val currencyCodesList = mutableListOf<String>()
            val autoLabel = if (!detectedIPCurrency.isNullOrBlank()) {
                getString(R.string.nezzer_currency_auto_format, detectedIPCurrency)
            } else {
                getString(R.string.nezzer_currency_auto_detecting)
            }
            currenciesList.add(autoLabel)
            currencyCodesList.add("AUTO")
            val detectedCode = detectedIPCurrency
            if (!detectedCode.isNullOrBlank()) {
                currenciesList.add(getCurrencyFullName(detectedCode))
                currencyCodesList.add(detectedCode)
            }
            val basicCurrencies = listOf("USD", "EUR", "CNY")
            for (code in basicCurrencies) {
                if (code != detectedCode) {
                    currenciesList.add(getCurrencyFullName(code))
                    currencyCodesList.add(code)
                }
            }
            if (selectedCurrency != "AUTO" && !currencyCodesList.contains(selectedCurrency)) {
                currenciesList.add(getCurrencyFullName(selectedCurrency))
                currencyCodesList.add(selectedCurrency)
            }
            val currenciesArray = currenciesList.toTypedArray()
            val currencyCodesArray = currencyCodesList.toTypedArray()
            var checkedItem = currencyCodesArray.indexOf(selectedCurrency)
            if (checkedItem == -1) checkedItem = 0
            AlertDialog.Builder(this)
                .setTitle(R.string.nezzer_dialog_choose_currency)
                .setSingleChoiceItems(currenciesArray, checkedItem) { dialog, which ->
                    selectedCurrency = currencyCodesArray[which]
                    if (selectedCurrency == "AUTO") {
                        currencyText.text = if (!detectedIPCurrency.isNullOrBlank()) detectedIPCurrency
                        else getString(R.string.nezzer_currency_auto_short)
                    } else {
                        currencyText.text = selectedCurrency
                    }
                    sharedPrefs.edit().putString("selected_currency", selectedCurrency).apply()
                    dialog.dismiss()
                    if (visibleWebView.visibility == View.VISIBLE) {
                        Toast.makeText(this, getString(R.string.nezzer_info_restart_for_currency), Toast.LENGTH_SHORT).show()
                    }
                }
                .show()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_MAIN) return
        var sharedText: String? = null
        var isSendAction = false
        if (intent.action == Intent.ACTION_SEND) {
            isSendAction = true
            sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        } else if (intent.action == Intent.ACTION_VIEW) {
            sharedText = intent.dataString
        }
        if (!sharedText.isNullOrEmpty()) {
            processSharedText(sharedText)
        } else if (isSendAction) {
            Handler(Looper.getMainLooper()).postDelayed({
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                if (clipboard.hasPrimaryClip() && clipboard.primaryClip?.itemCount!! > 0) {
                    val clipData = clipboard.primaryClip
                    if (clipData != null) {
                        val item = clipData.getItemAt(0)
                        val clipText = item.text?.toString() ?: item.uri?.toString()
                        if (!clipText.isNullOrEmpty()) {
                            processSharedText(clipText)
                        }
                    }
                }
            }, 500)
        }
    }

    private fun processSharedText(sharedText: String) {
        captchaResolvedCount = 0
        val finalUrl = extractUrlFromText(sharedText)
        if (finalUrl == null || !isAliExpressUrl(finalUrl)) {
            Toast.makeText(this, getString(R.string.nezzer_error_invalid_link), Toast.LENGTH_SHORT).show()
            return
        }
        if (finalUrl == currentProductUrl && loadingOverlay.visibility == View.VISIBLE) return
        isStartingNewSearch = true
        pendingProductRetryRunnable?.let { timeoutHandler.removeCallbacks(it) }
        pendingProductRetryRunnable = null
        isRetrying = false
        urlInput.setText(finalUrl)
        startSearchProcess(finalUrl)
    }

    private fun startSearchProcess(url: String) {
        if (!isAliExpressUrl(url)) {
            Toast.makeText(this, getString(R.string.nezzer_error_invalid_link), Toast.LENGTH_SHORT).show()
            return
        }
        // Preserve WebView/Glide caches between searches to reduce repeat downloads.
        if (resultsDialog != null && resultsDialog!!.isShowing) {
            resultsDialog!!.dismiss()
            resultsDialog = null
        }
        currentPage = 1
        currentStreamId = null
        hasInjected = false
        hasMoreRelevantPages = true
        currentSeedProductId = null
        currentSeedImage = null
        seedProductForPage2 = null
        seedProductForPage3 = null
        originalProductTitle = ""
        originalProductImage = ""
        originalProductId = ""
        allLoadedProducts.clear()
        isSolvingCaptcha = false
        isHandlingCaptchaResolution = false
        loadRetryCount = 0
        pendingProductRetryRunnable?.let { timeoutHandler.removeCallbacks(it) }
        pendingProductRetryRunnable = null
        isRetrying = false
        currentProductUrl = url
        searchInterface.visibility = View.GONE
        visibleWebView.visibility = View.VISIBLE
        loadingOverlay.visibility = View.VISIBLE
        timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
        timeoutHandler.removeCallbacks(pageLoadTimeoutRunnable)
        timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
        timeoutHandler.removeCallbacks(silentRetryRunnable)
        // Start the requested product directly; no AliExpress homepage warm-up.
        timeoutHandler.postDelayed(strictFiveSecondRunnable, 5000L)
        visibleWebView.stopLoading()
        visibleWebView.loadUrl("about:blank")
        visibleWebView.postDelayed({
            try { visibleWebView.clearHistory() } catch (e: Exception) { }
        }, 200)
        loadRequestedProductUrl(url)
    }

    private fun loadRequestedProductUrl(url: String) {
        if (url.startsWith("aliexpress://")) {
            val idMatch = "shareId=(\\d+)".toRegex().find(url)?.groupValues?.get(1)
            if (idMatch != null) {
                visibleWebView.loadUrl("https://www.aliexpress.com/item/$idMatch.html")
                return
            }
        }
        visibleWebView.loadUrl(url)
    }

    // =====================================================================
    // منطقة التعديل: نظام الموافقة الشفافة لمرة واحدة (One-Time Consent)
    // =====================================================================
    private fun openAffiliateLink(productId: String, clickedView: View) {
        if (productId.isEmpty()) return
        // التحقق مما إذا كان المستخدم قد وافق مسبقاً
        val hasConsented = consentPrefs.getBoolean(CONSENT_KEY, false)
        if (hasConsented) {
            // إذا وافق مسبقاً، افتح الرابط مباشرة دون إزعاج
            proceedWithAffiliateLink(productId, clickedView)
        } else {
            // إذا كانت المرة الأولى، أظهر النافذة الجذابة
            showAffiliateConsentDialog(productId, clickedView)
        }
    }

    private fun showAffiliateConsentDialog(productId: String, clickedView: View) {
        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.nezzer_affiliate_consent_title))
            .setMessage(getString(R.string.nezzer_affiliate_consent_message))
            .setPositiveButton(getString(R.string.nezzer_affiliate_consent_accept)) { dialogInterface, _ ->
                // حفظ الموافقة في الذاكرة الدائمة
                consentPrefs.edit().putBoolean(CONSENT_KEY, true).apply()
                dialogInterface.dismiss()
                // فتح الرابط بعد الموافقة
                proceedWithAffiliateLink(productId, clickedView)
            }
            .setNegativeButton(getString(R.string.nezzer_affiliate_consent_cancel)) { dialogInterface, _ ->
                dialogInterface.dismiss()
            }
            .setCancelable(false) // منع الإغلاق بالضغط خارج النافذة لضمان اتخاذ قرار
            .create()
        dialog.show()
        // تحسين مظهر الأزرار لتتناسب مع ثيم التطبيق (اللون الأحمر)
        try {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_brand_red))
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_text_secondary))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun proceedWithAffiliateLink(productId: String, clickedView: View) {
        // هذا هو الكود الأصلي الخاص بك لفتح الرابط
        val originalUrl = "https://www.aliexpress.com/item/$productId.html"
        val workerApi = "https://express.nezzersupport.workers.dev/?url=${URLEncoder.encode(originalUrl, "UTF-8")}"
        clickedView.animate()
            .scaleX(0.95f)
            .scaleY(0.95f)
            .alpha(0.6f)
            .setDuration(200)
            .start()
        val popupWindow = android.widget.PopupWindow(this)
        val frameLayout = android.widget.FrameLayout(this)
        val progressBar = ProgressBar(this)
        val params = android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.gravity = android.view.Gravity.CENTER
        frameLayout.addView(progressBar, params)
        popupWindow.contentView = frameLayout
        popupWindow.width = clickedView.width
        popupWindow.height = clickedView.height
        popupWindow.isFocusable = true
        popupWindow.isOutsideTouchable = false
        popupWindow.setBackgroundDrawable(null)
        val location = IntArray(2)
        clickedView.getLocationOnScreen(location)
        val x = location[0]
        val y = location[1]
        popupWindow.showAtLocation(clickedView, android.view.Gravity.NO_GRAVITY, x, y)
        Thread {
            var finalUrl = originalUrl
            try {
                val url = URL(workerApi)
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36")
                if (conn.responseCode == 200) {
                    val response = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(response)
                    if (json.optBoolean("success", false)) {
                        val affUrl = json.optString("affiliate_url", "")
                        if (affUrl.isNotEmpty()) finalUrl = affUrl
                    }
                }
            } catch (e: Exception) { e.printStackTrace() }
            val finalLink = finalUrl
            runOnUiThread {
                if (popupWindow.isShowing) {
                    popupWindow.dismiss()
                }
                clickedView.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .alpha(1.0f)
                    .setDuration(200)
                    .start()
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(finalLink))
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(this, getString(R.string.nezzer_error_cannot_open_link), Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }
    // =====================================================================
    // نهاية منطقة التعديل
    // =====================================================================

    private fun resetToSearchState() {
        isImageSearchMode = false
        imageSearchUploadSelected = false
        imageSearchPageReady = false
        imageSearchUploadInjected = false
        imageSearchImageBase64 = ""
        imageSearchPollCount = 0
        imageSearchResultReported = false
        pendingProductRetryRunnable?.let { timeoutHandler.removeCallbacks(it) }
        pendingProductRetryRunnable = null
        isRetrying = false
        timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
        timeoutHandler.removeCallbacks(pageLoadTimeoutRunnable)
        timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
        timeoutHandler.removeCallbacks(silentRetryRunnable)
        currentPage = 1
        currentStreamId = null
        hasInjected = false
        hasMoreRelevantPages = true
        currentSeedProductId = null
        currentSeedImage = null
        seedProductForPage2 = null
        seedProductForPage3 = null
        originalProductTitle = ""
        originalProductImage = ""
        originalProductId = ""
        allLoadedProducts.clear()
        isSolvingCaptcha = false
        if (resultsDialog != null && resultsDialog!!.isShowing) {
            resultsDialog!!.dismiss()
            resultsDialog = null
        }
        searchInterface.visibility = View.VISIBLE
        visibleWebView.visibility = View.GONE
        loadingOverlay.visibility = View.GONE
        visibleWebView.stopLoading()
        visibleWebView.loadUrl("about:blank")
        visibleWebView.postDelayed({
            try { visibleWebView.clearHistory() } catch (e: Exception) { }
        }, 300)
    }

    private fun startAliExpressImageSearch() {
        if (isSolvingCaptcha) return
        isImageSearchMode = true
        imageSearchUploadSelected = false
        imageSearchPageReady = false
        imageSearchUploadInjected = false
        imageSearchImageBase64 = ""
        imageSearchPollCount = 0
        imageSearchResultReported = false
        currentPage = 1
        currentProductUrl = ""
        currentStreamId = null
        currentSeedProductId = null
        currentSeedImage = null
        originalProductId = ""
        originalProductTitle = ""
        originalProductImage = ""
        hasMoreRelevantPages = false
        hasInjected = false
        allLoadedProducts.clear()
        isStartingNewSearch = true
        if (resultsDialog != null && resultsDialog!!.isShowing) {
            resultsDialog!!.dismiss()
            resultsDialog = null
        }
        isStartingNewSearch = false
        searchInterface.visibility = View.GONE
        visibleWebView.visibility = View.INVISIBLE
        loadingOverlay.visibility = View.VISIBLE
        visibleWebView.stopLoading()
        visibleWebView.loadUrl("https://m.aliexpress.com/app/search/imageSearch.html")
        showImageSearchSourceChooser()
    }

    private fun showImageSearchSourceChooser() {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.nezzer_insert_image))
            .setItems(arrayOf("Take a photo", "Choose from gallery")) { dialog, which ->
                when (which) {
                    0 -> captureImageForSearch()
                    1 -> imageSearchPicker.launch("image/*")
                }
            }
            .setOnCancelListener { if (isImageSearchMode) resetImageSearchWithMessage("Image search cancelled") }
            .show()
    }

    private fun captureImageForSearch() {
        try {
            val imageFile = File(cacheDir, "nezzer-image-search-${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", imageFile)
            pendingCameraImageUri = uri
            imageSearchCamera.launch(uri)
        } catch (e: Exception) {
            resetImageSearchWithMessage("Unable to open the camera")
        }
    }

    private fun onImageSearchImageSelected(uri: Uri) {
        try {
            imageSearchImageBase64 = encodeImageForAliExpress(uri)
            imageSearchUploadSelected = imageSearchImageBase64.isNotEmpty()
            if (!imageSearchUploadSelected) {
                resetImageSearchWithMessage("Unable to read the selected image")
            } else if (imageSearchPageReady) {
                injectImageSearchFile()
            }
        } catch (e: Exception) {
            Log.e("NezzerImageSearch", "Failed to prepare selected image. uri=$uri", e)
            val reason = e.message?.take(90)?.let { ": $it" } ?: ""
            resetImageSearchWithMessage("Unable to prepare image$reason")
        }
    }

    private fun resetImageSearchWithMessage(message: String) {
        isImageSearchMode = false
        imageSearchUploadSelected = false
        imageSearchPageReady = false
        imageSearchUploadInjected = false
        imageSearchImageBase64 = ""
        loadingOverlay.visibility = View.GONE
        searchInterface.visibility = View.VISIBLE
        visibleWebView.stopLoading()
        visibleWebView.loadUrl("about:blank")
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun encodeImageForAliExpress(uri: Uri): String {
        // Some document providers expose a one-shot/remote content stream.
        // Copy it to our cache first so decoding does not depend on provider lifetime.
        val localFile = File(cacheDir, "nezzer-image-${System.currentTimeMillis()}.source")
        contentResolver.openInputStream(uri)?.use { input ->
            localFile.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalArgumentException("The image provider returned no data")

        if (!localFile.exists() || localFile.length() == 0L) {
            localFile.delete()
            throw IllegalArgumentException("The selected image is empty")
        }

        val bitmap = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(localFile)) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.isMutableRequired = false
                        val width = info.size.width
                        val height = info.size.height
                        if (width <= 0 || height <= 0) throw IllegalArgumentException("Invalid image dimensions")
                        val scale = minOf(1.0, 1400.0 / maxOf(width, height))
                        decoder.setTargetSize(
                            maxOf(1, (width * scale).toInt()),
                            maxOf(1, (height * scale).toInt())
                        )
                    }
                } catch (decodeError: Exception) {
                    Log.w("NezzerImageSearch", "ImageDecoder failed; trying BitmapFactory", decodeError)
                    decodeImageLegacy(localFile)
                }
            } else {
                decodeImageLegacy(localFile)
            }
        } finally {
            // The decoded bitmap is independent from the cached source file.
            localFile.delete()
        }

        val output = ByteArrayOutputStream()
        var quality = 82
        try {
            do {
                output.reset()
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)) {
                    throw IllegalStateException("JPEG compression failed")
                }
                quality -= 8
            } while (output.size() > 260 * 1024 && quality >= 42)
        } finally {
            bitmap.recycle()
        }

        if (output.size() == 0) throw IllegalStateException("Empty image data")
        return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
    }

    @Suppress("DEPRECATION")
    private fun decodeImageLegacy(file: File): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Unsupported image format (${bounds.outWidth}x${bounds.outHeight})")
        }
        var sample = 1
        while (bounds.outWidth / sample > 1400 || bounds.outHeight / sample > 1400) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, options)
            ?: throw IllegalArgumentException("Android could not decode this image format")
    }

    private fun handleImageSearchPageFinished(webView: WebView, pageUrl: String) {
        imageSearchPageReady = true
        if (!imageSearchUploadSelected || imageSearchImageBase64.isEmpty()) return
        if (!imageSearchUploadInjected) {
            injectImageSearchFile()
        } else {
            extractImageSearchCards(webView, pageUrl)
        }
    }

    private fun injectImageSearchFile() {
        if (!isImageSearchMode || !imageSearchPageReady || !imageSearchUploadSelected || imageSearchUploadInjected) return
        val encodedImage = JSONObject.quote(imageSearchImageBase64)
        val script = """
            (function() {
                var input = document.querySelector('input[type="file"]');
                if (!input) {
                    var controls = Array.from(document.querySelectorAll('button,[role="button"],a'));
                    var camera = controls.find(function(el) {
                        var label = ((el.getAttribute('aria-label') || '') + ' ' +
                            (el.getAttribute('title') || '') + ' ' + (el.innerText || '')).toLowerCase();
                        return label.includes('image') || label.includes('photo') ||
                            label.includes('upload') || label.includes('camera');
                    });
                    if (camera) camera.click();
                    input = document.querySelector('input[type="file"]');
                }
                if (!input) return false;
                try {
                    var binary = atob($encodedImage);
                    var bytes = new Uint8Array(binary.length);
                    for (var i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
                    var file = new File([bytes], 'nezzer-image.jpg', {type:'image/jpeg'});
                    var transfer = new DataTransfer();
                    transfer.items.add(file);
                    input.files = transfer.files;
                    input.dispatchEvent(new Event('input', {bubbles:true}));
                    input.dispatchEvent(new Event('change', {bubbles:true}));
                    return true;
                } catch (e) { return false; }
            })();
        """.trimIndent()
        visibleWebView.evaluateJavascript(script) { result ->
            if (!isImageSearchMode) return@evaluateJavascript
            if (result == "true") {
                imageSearchUploadInjected = true
                imageSearchPollCount = 0
                visibleWebView.postDelayed({
                    if (isImageSearchMode) extractImageSearchCards(visibleWebView, visibleWebView.url ?: "")
                }, 2500)
            } else {
                imageSearchPollCount++
                if (imageSearchPollCount >= 12) {
                    resetImageSearchWithMessage("AliExpress image upload control was not found. The mobile page may not support image upload in WebView.")
                } else {
                    visibleWebView.postDelayed({ injectImageSearchFile() }, 1000)
                }
            }
        }
    }

    private fun extractImageSearchCards(webView: WebView, pageUrl: String) {
        if (!isImageSearchMode || imageSearchResultReported) return
        val extractScript = """
            (function() {
                var seen = new Set(), out = [];
                var links = Array.from(document.querySelectorAll('a[href*="/item/"]'));
                links.forEach(function(a) {
                    var href = a.href || a.getAttribute('href') || '';
                    var m = href.match(/(?:item|i)\/(\d+)/);
                    if (!m || seen.has(m[1])) return;
                    var card = a;
                    for (var i = 0; i < 8 && card.parentElement; i++) {
                        card = card.parentElement;
                        if (card.querySelector('img') && (card.innerText || '').length > 8) break;
                    }
                    var img = card.querySelector('img');
                    var image = img ? (img.currentSrc || img.src || img.getAttribute('data-src') || '') : '';
                    var title = (a.getAttribute('title') || a.getAttribute('aria-label') ||
                        (img && img.alt) || '').trim();
                    if (!title) title = (card.innerText || '').split('\n').map(function(x){return x.trim();})
                        .filter(Boolean).find(function(x){return x.length > 8 && !/^[\d.,$€£¥\s-]+$/.test(x);}) || '';
                    var text = (card.innerText || '').replace(/\s+/g, ' ').trim();
                    var priceMatch = text.match(/(?:US\$|USD|EUR|GBP|CNY|\$|€|£|¥)\s?[\d,.]+/i);
                    seen.add(m[1]);
                    out.push({id:m[1], title:title || 'AliExpress product',
                        price:priceMatch ? priceMatch[0] : '—', image:image,
                        rating:'0', sold:'0', isFreeShipping:false});
                });
                return JSON.stringify(out);
            })();
        """.trimIndent()
        webView.evaluateJavascript(extractScript) { raw ->
            if (!isImageSearchMode || imageSearchResultReported) return@evaluateJavascript
            val jsonText = try {
                if (raw == null || raw == "null") "[]" else org.json.JSONTokener(raw).nextValue().toString()
            } catch (_: Exception) { "[]" }
            val count = try { JSONArray(jsonText).length() } catch (_: Exception) { 0 }
            if (count > 0) {
                imageSearchResultReported = true
                isImageSearchMode = false
                imageSearchImageBase64 = ""
                currentPage = 1
                hasMoreRelevantPages = false
                parseAndShowResults(jsonText)
            } else {
                imageSearchPollCount++
                if (imageSearchPollCount >= 24) {
                    resetImageSearchWithMessage("AliExpress did not expose product cards after the image search. This needs a verified results-page parser.")
                } else {
                    webView.postDelayed({ extractImageSearchCards(webView, pageUrl) }, 1800)
                }
            }
        }
    }

    @JavascriptInterface
    fun onImageSearchResults(jsonData: String) {
        runOnUiThread {
            if (!isImageSearchMode || imageSearchResultReported) return@runOnUiThread
            imageSearchResultReported = true
            isImageSearchMode = false
            currentPage = 1
            hasMoreRelevantPages = false
            parseAndShowResults(jsonData)
        }
    }

    private fun injectApiCall(pageNumber: Int, delayMs: Long) {

        injectCookieBypasser()

        val jsInvalidUrl = JSONObject.quote(getString(R.string.nezzer_error_invalid_url_js))
        val jsTokenNotFound = JSONObject.quote(getString(R.string.nezzer_error_token_not_found))
        val jsNoApiResult = JSONObject.quote(getString(R.string.nezzer_error_no_api_result))
        val jsNetworkErrorPrefix = JSONObject.quote(getString(R.string.nezzer_error_network, ""))
        val jsUnknownTitle = JSONObject.quote(getString(R.string.nezzer_unknown_title))
        val jsRedirected = JSONObject.quote(getString(R.string.nezzer_retry_redirected))

        val isSeedMode = currentSeedProductId != null

        val jsProductId = JSONObject.quote(currentSeedProductId)
        val jsStreamId = if (!isSeedMode) JSONObject.quote(currentStreamId) else JSONObject.quote("")
        val jsPageNum = if (isSeedMode) "1" else "$pageNumber"

        val effectiveImage = if (isSeedMode) (currentSeedImage ?: originalProductImage) else originalProductImage
        val jsImage = JSONObject.quote(effectiveImage)

        val jsSelectedCurrency = "\"$selectedCurrency\""

        val jsCode = """
            setTimeout(function() {
                try {
                    var retries = 0;

                    function checkAndFetch() {
                        var url = window.location.href;
                        var urlLower = url.toLowerCase();
                        var pageTitleLower = document.title.toLowerCase();
                        var bodyText = document.body.innerText.toLowerCase();

                        var hasRecaptchaIframe = document.querySelector('iframe[src*="recaptcha"]') !== null || document.querySelector('iframe[src*="captcha"]') !== null;
                        var hasAliCaptcha = document.querySelector('#nc_1_wrapper') !== null || document.querySelector('.nc-container') !== null || document.querySelector('.baxia-dialog') !== null;

                        var isCaptcha = urlLower.includes('punish') ||
                                        urlLower.includes('captcha') ||
                                        urlLower.includes('_____tmd_____') ||
                                        pageTitleLower.includes('robot') ||
                                        pageTitleLower.includes('captcha') ||
                                        bodyText.includes('robot') ||
                                        bodyText.includes('captcha') ||
                                        bodyText.includes('unusual traffic') ||
                                        hasRecaptchaIframe ||
                                        hasAliCaptcha;

                        if (isCaptcha) {
                            AndroidInterface.onCaptchaFound();
                            return;
                        }

                        var match = url.match(/\/(?:item|i)\/(\d+)(?:\.html)?/);
                        
                        var productId = $jsProductId;
                        if (productId === "" || productId === "null") {
                            if (!match) { 
                                AndroidInterface.onError("Not a product page"); 
                                return; 
                            }
                            productId = match[1];
                        }

                        var pageTitle = document.title;
                        var h1Title = document.querySelector('h1');
                        if (h1Title && h1Title.innerText.trim().length > 5) pageTitle = h1Title.innerText.trim();

                        function md5(e) {
                            function t(e, t) { return e << t | e >>> 32 - t; }
                            function r(e, t) { var r, o, a, n, i; return a = 2147483648 & e, n = 2147483648 & t, i = (1073741823 & e) + (1073741823 & t), (r = 1073741824 & e) & (o = 1073741824 & t) ? 2147483648 ^ i ^ a ^ n : r | o ? 1073741824 & i ? 3221225472 ^ i ^ a ^ n : 1073741824 ^ i ^ a ^ n : i ^ a ^ n; }
                            function o(e, o, a, n, i, c, s) { return e = r(e, r(r(function(e, t, r) { return e & t | ~e & r; }(o, a, n), i), s)), r(t(e, c), o); }
                            function a(e, o, a, n, i, c, s) { return e = r(e, r(r(function(e, t, r) { return e & r | t & ~r; }(o, a, n), i), s)), r(t(e, c), o); }
                            function n(e, o, a, n, i, c, s) { return e = r(e, r(r(function(e, t, r) { return e ^ t ^ r; }(o, a, n), i), s)), r(t(e, c), o); }
                            function i(e, o, a, n, i, c, s) { return e = r(e, r(r(function(e, t, r) { return t ^ (e | ~r); }(o, a, n), i), s)), r(t(e, c), o); }
                            function c(e) { var t, r = "", o = ""; for (t = 0; 3 >= t; t++) r += (o = "0" + (e >>> 8 * t & 255).toString(16)).substr(o.length - 2, 2); return r; }
                            var s, p, u, d, m, l, f, g, h, y;
                            for (y = function(e) { for (var t, r = e.length, o = r + 8, a = 16 * ((o - o % 64) / 64 + 1), n = new Array(a - 1), i = 0, c = 0; r > c;) i = c % 4 * 8, n[t = (c - c % 4) / 4] = n[t] | e.charCodeAt(c) << i, c++; return i = c % 4 * 8, n[t = (c - c % 4) / 4] = n[t] | 128 << i, n[a - 2] = r << 3, n[a - 1] = r >>> 29, n; }(e = function(e) { e = e.replace(/\r\n/g, "\n"); for (var t = "", r = 0; r < e.length; r++) { var o = e.charCodeAt(r); 128 > o ? t += String.fromCharCode(o) : o > 127 && 2048 > o ? (t += String.fromCharCode(o >> 6 | 192), t += String.fromCharCode(63 & o | 128)) : (t += String.fromCharCode(o >> 12 | 224), t += String.fromCharCode(o >> 6 & 63 | 128), t += String.fromCharCode(63 & o | 128)); } return t; }(e)), l = 1732584193, f = 4023233417, g = 2562383102, h = 271733878, s = 0; s < y.length; s += 16)
                                p = l, u = f, d = g, m = h, l = o(l, f, g, h, y[s + 0], 7, 3614090360), h = o(h, l, f, g, y[s + 1], 12, 3905402710), g = o(g, h, l, f, y[s + 2], 17, 606105819), f = o(f, g, h, l, y[s + 3], 22, 3250441966), l = o(l, f, g, h, y[s + 4], 7, 4118548399), h = o(h, l, f, g, y[s + 5], 12, 1200080426), g = o(g, h, l, f, y[s + 6], 17, 2821735955), f = o(f, g, h, l, y[s + 7], 22, 4249261313), l = o(l, f, g, h, y[s + 8], 7, 1770035416), h = o(h, l, f, g, y[s + 9], 12, 2336552879), g = o(g, h, l, f, y[s + 10], 17, 4294925233), f = o(f, g, h, l, y[s + 11], 22, 2304563134), l = o(l, f, g, h, y[s + 12], 7, 1804603682), h = o(h, l, f, g, y[s + 13], 12, 4254626195), g = o(g, h, l, f, y[s + 14], 17, 2792965006), l = a(l, f = o(f, g, h, l, y[s + 15], 22, 1236535329), g, h, y[s + 1], 5, 4129170786), h = a(h, l, f, g, y[s + 6], 9, 3225465664), g = a(g, h, l, f, y[s + 11], 14, 643717713), f = a(f, g, h, l, y[s + 0], 20, 3921069994), l = a(l, f, g, h, y[s + 5], 5, 3593408605), h = a(h, l, f, g, y[s + 10], 9, 38016083), g = a(g, h, l, f, y[s + 15], 14, 3634488961), f = a(f, g, h, l, y[s + 4], 20, 3889429448), l = a(l, f, g, h, y[s + 9], 5, 568446438), h = a(h, l, f, g, y[s + 14], 9, 3275163606), g = a(g, h, l, f, y[s + 3], 14, 4107603335), f = a(f, g, h, l, y[s + 8], 20, 1163531501), l = a(l, f, g, h, y[s + 13], 5, 2850285829), h = a(h, l, f, g, y[s + 2], 9, 4243563512), g = a(g, h, l, f, y[s + 7], 14, 1735328473), l = n(l, f = a(f, g, h, l, y[s + 12], 20, 2368359562), g, h, y[s + 5], 4, 4294588738), h = n(h, l, f, g, y[s + 8], 11, 2272392833), g = n(g, h, l, f, y[s + 11], 16, 1839030562), f = n(f, g, h, l, y[s + 14], 23, 4259657740), l = n(l, f, g, h, y[s + 1], 4, 2763975236), h = n(h, l, f, g, y[s + 4], 11, 1272893353), g = n(g, h, l, f, y[s + 7], 16, 4139469664), f = n(f, g, h, l, y[s + 10], 23, 3200236656), l = n(l, f, g, h, y[s + 13], 4, 681279174), h = n(h, l, f, g, y[s + 0], 11, 3936430074), g = n(g, h, l, f, y[s + 3], 16, 3572445317), f = n(f, g, h, l, y[s + 6], 23, 76029189), l = n(l, f, g, h, y[s + 9], 4, 3654602809), h = n(h, l, f, g, y[s + 12], 11, 3873151461), g = n(g, h, l, f, y[s + 15], 16, 530742520), l = i(l, f = n(f, g, h, l, y[s + 2], 23, 3299628645), g, h, y[s + 0], 6, 4096336452), h = i(h, l, f, g, y[s + 7], 10, 1126891415), g = i(g, h, l, f, y[s + 14], 15, 2878612391), f = i(f, g, h, l, y[s + 5], 21, 4237533241), l = i(l, f, g, h, y[s + 12], 6, 1700485571), h = i(h, l, f, g, y[s + 3], 10, 2399980690), g = i(g, h, l, f, y[s + 10], 15, 4293915773), f = i(f, g, h, l, y[s + 1], 21, 2240044497), l = i(l, f, g, h, y[s + 8], 6, 1873313359), h = i(h, l, f, g, y[s + 15], 10, 4264355552), g = i(g, h, l, f, y[s + 6], 15, 2734768916), f = i(f, g, h, l, y[s + 13], 21, 1309151649), l = i(l, f, g, h, y[s + 4], 6, 4149444226), h = i(h, l, f, g, y[s + 11], 10, 3174756917), g = i(g, h, l, f, y[s + 2], 15, 718787259), f = i(f, g, h, l, y[s + 9], 21, 3951481745), l = r(l, p), f = r(f, u), g = r(g, d), h = r(h, m);
                            return (c(l) + c(f) + c(g) + c(h)).toLowerCase();
                        }

                        var token = document.cookie?.split("_m_h5_tk=")[1]?.split("_")[0];

                        if (!token) {
                            if (retries < 3) {
                                var nextDelay = (retries === 0) ? 4000 : 10000;
                                retries++;
                                setTimeout(checkAndFetch, nextDelay);
                                return;
                            } else {
                                AndroidInterface.onError($jsTokenNotFound);
                                return;
                            }
                        }

                        var cna = document.cookie?.split("cna=")[1]?.split(";")[0];
                        var xman = decodeURIComponent(document.cookie?.split("xman_us_f=")[1]?.split(";")[0] || '');
                        var acsRt = xman?.split("acs_rt=")[1];
                        var locale = xman?.split("x_locale=")[1]?.split("&")[0] ?? "en_US";
                        var aep = document.cookie?.split("aep_usuc_f=")[1]?.split(";")[0] || '';

                        var selectedCurrency = $jsSelectedCurrency;
                        var currency = selectedCurrency === "AUTO" ? (aep?.split("c_tp=")[1]?.split("&")[0] ?? "USD") : selectedCurrency;

                        var region = aep?.split("region=")[1]?.split("&")[0] ?? "US";
                        var pageId = document.querySelector("a[st_page_id]")?.getAttribute("st_page_id") ?? "fzbibbqcaqusrdsw19535be6a08245a2f104889c2f";

                        var getImage = function() {
                            var isRu = window.location.href.indexOf('aliexpress.ru') !== -1;
                            if (isRu) { var og = document.querySelector('meta[property="og:image"]'); return og ? og.content + "_" : ""; }
                            var img = document.querySelector('div[class^="image-view--previewWrap"] img[src^="https://ae-pic-"]');
                            if (img) return img.src;
                            var video = document.querySelector('div[class^="image-view--previewWrap"] video[poster^="https://ae-pic-"]');
                            if (video) return video.poster;
                            var og = document.querySelector('meta[property="og:image"]');
                            return og ? og.content : "";
                        };
                        var image = getImage();
                        var savedImage = $jsImage;
                        if (savedImage !== null && savedImage !== "" && savedImage !== "null") image = savedImage;

                        var y = {
                            DEBUG_: false, buyerAliId: "", clientType: "pc", cookieId: cna, currency: currency,
                            image: image?.split("_")[0], isNewImageSearch: true, lang: locale, locale: locale,
                            osf: "detail_bigimg", page: $jsPageNum, pageSize: 20, platform: "pc", productId: productId,
                            recommendInfo: JSON.stringify({ cna: cna, foreverRandomToken: acsRt, pageId: pageId }),
                            searchBizScene: "imageSearch", selectedStyleTab: 0, shipToCountry: region, shpt_co: region,
                            sortOrder: "default", sortType: "default", sversion: 10000, visitorId: cna,
                            "x-appKey": 24815441, "x-reqbiz-ext": "affi_params%3D%2Cae_u_p_s%3D2%2Cglobal_abtest%3D%257B%2522global_union_ab_exp_4%2522%253A%25220%2522%252C%2522st_SE_1736852788277%2522%253A%2522stg_4159%2522%257D",
                            _city: "", _currency: currency, _state: ""
                        };
                        
                        var streamId = $jsStreamId;
                        if (streamId !== null && streamId !== "" && streamId !== "null") { y.streamId = streamId; y.realReffer = ""; }

                        var dataString = JSON.stringify({ appId: "19587", params: JSON.stringify(y) });
                        var timestamp = Date.now();
                        var sign = md5(token + "&" + timestamp + "&24815441&" + dataString).toLowerCase();

                        var apiDomain = "aliexpress.com";
                        if (url.indexOf("aliexpress.us") !== -1) {
                            apiDomain = "aliexpress.us";
                        } else if (url.indexOf("aliexpress.ru") !== -1) {
                            apiDomain = "aliexpress.com";
                        }

                        var apiUrl = "https://recom-acs." + apiDomain + "/h5/mtop.relationrecommend.aliexpressrecommend.recommend/1.0/?jsv=2.5.1&appKey=24815441&t=" + timestamp + "&sign=" + sign + "&api=mtop.relationrecommend.AliExpressRecommend.recommend&v=1.0&timeout=10000&type=originaljson&dataType=jsonp";

                        var fd = new FormData(); fd.append("data", dataString);
                        fetch(apiUrl, { method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" }, body: new URLSearchParams(fd), credentials: "include" })
                            .then(res => res.json())
                            .then(json => {
                                if (json && json.data && json.data.mods && json.data.mods.itemList) {
                                    var newStreamId = (json.data.pageInfo && json.data.pageInfo.streamId) ? json.data.pageInfo.streamId : "";
                                    var products = json.data.mods.itemList.content;
                                    // AliExpress changes the shape/names of listing fields between markets.
                                    // Search nested product data for known aliases without inventing values.
                                    function findAliExpressValues(root, aliases, depth, out) {
                                        out = out || [];
                                        if (!root || typeof root !== 'object' || depth > 12) return out;
                                        Object.keys(root).forEach(function(key) {
                                            var value = root[key];
                                            var normalized = key.toLowerCase().replace(/[^a-z0-9]/g, '');
                                            if (aliases.indexOf(normalized) !== -1 && value !== null && value !== undefined && value !== '') {
                                                out.push({ key: normalized, value: value });
                                            }
                                            if (value && typeof value === 'object') findAliExpressValues(value, aliases, depth + 1, out);
                                        });
                                        return out;
                                    }
                                    function parseAliExpressCount(value) {
                                        if (typeof value === 'number' && isFinite(value)) return Math.max(0, Math.floor(value));
                                        var text = String(value || '').trim()
                                            .replace(/[٠-٩]/g, function(d) { return String('٠١٢٣٤٥٦٧٨٩'.indexOf(d)); })
                                            .replace(/[۰-۹]/g, function(d) { return String('۰۱۲۳۴۵۶۷۸۹'.indexOf(d)); })
                                            .replace(/\s+/g, '');
                                        var match = text.match(/(\d+(?:[.,]\d+)?)\+?([kKmM万亿])?/);
                                        if (!match) return 0;
                                        var numberText = match[1];
                                        if (numberText.indexOf(',') >= 0 && match[2]) numberText = numberText.replace(',', '.');
                                        else numberText = numberText.replace(/,/g, '');
                                        var amount = parseFloat(numberText);
                                        var suffix = (match[2] || '').toLowerCase();
                                        if (suffix === 'k') amount *= 1000;
                                        else if (suffix === 'm') amount *= 1000000;
                                        else if (suffix === '万') amount *= 10000;
                                        else if (suffix === '亿') amount *= 100000000;
                                        return isFinite(amount) ? Math.max(0, Math.floor(amount)) : 0;
                                    }
                                    function scalarValues(value, out, depth) {
                                        out = out || [];
                                        depth = depth || 0;
                                        if (value === null || value === undefined || depth > 6) return out;
                                        if (typeof value === 'object') {
                                            Object.keys(value).forEach(function(k) {
                                                scalarValues(value[k], out, depth + 1);
                                            });
                                        } else if (typeof value === 'string' || typeof value === 'number') {
                                            out.push(value);
                                        }
                                        return out;
                                    }
                                    function parseAliExpressRating(value) {
                                        var values = scalarValues(value, [], 0);
                                        for (var i = 0; i < values.length; i++) {
                                            var text = String(values[i]).trim().replace(',', '.');
                                            var match = text.match(/(?:^|\s)([0-5](?:\.\d+)?)(?:\s*\/\s*5)?(?:$|\s)/);
                                            if (!match) match = text.match(/^([0-5](?:\.\d+)?)$/);
                                            if (match) {
                                                var n = parseFloat(match[1]);
                                                if (isFinite(n) && n > 0 && n <= 5) return n;
                                            }
                                        }
                                        return 0;
                                    }
                                    function getProductRating(p) {
                                        var candidates = [];
                                        if (p.evaluation) candidates.push(p.evaluation);
                                        candidates = candidates.concat(findAliExpressValues(p,
                                            ['starrating', 'averagestar', 'averagerating', 'productrating', 'rating', 'ratingvalue', 'reviewrating', 'avgscore', 'average_score', 'starlevel', 'score', 'evaluationstar', 'feedbackrating'], 0));
                                        for (var i = 0; i < candidates.length; i++) {
                                            var raw = candidates[i] && candidates[i].value !== undefined ? candidates[i].value : candidates[i];
                                            var rating = parseAliExpressRating(raw);
                                            if (rating > 0) return rating;
                                        }
                                        return 0;
                                    }
                                    function getProductSold(p) {
                                        var candidates = [];
                                        if (p.trade) candidates.push(p.trade);
                                        candidates = candidates.concat(findAliExpressValues(p,
                                            ['realtradecount', 'tradecount', 'soldcount', 'orderscount', 'ordercount', 'tradedesc', 'soldtext', 'salescount', 'soldnum', 'salesvolume', 'tradecountdisplay', 'soldcountdisplay', 'ordercnt', 'orders', 'totalorders', 'totaltradecount', 'quantitysold', 'itemsold', 'itemssold', 'purchasecount', 'buyeramount', 'dealcount', 'soldquantity', 'tradeamount', 'sales'], 0));
                                        for (var i = 0; i < candidates.length; i++) {
                                            var raw = candidates[i] && candidates[i].value !== undefined ? candidates[i].value : candidates[i];
                                            var values = scalarValues(raw, [], 0);
                                            for (var j = 0; j < values.length; j++) {
                                                var count = parseAliExpressCount(values[j]);
                                                if (count > 0) return count;
                                            }
                                        }
                                        return 0;
                                    }
                                    function getProductFreeShipping(p) {
                                        var flags = findAliExpressValues(p,
                                            ['isfreeshipping', 'freeshipping', 'freeshippingflag', 'isfreedelivery', 'freedelivery', 'shippingfree', 'isfree', 'freefreight', 'freedeliveryflag', 'shippingcostfree', 'isfreeship'], 0);
                                        for (var i = 0; i < flags.length; i++) {
                                            var v = flags[i].value;
                                            if (v === true || v === 1 || String(v).toLowerCase() === 'true') return true;
                                        }
                                        var fees = findAliExpressValues(p,
                                            ['shippingfee', 'freight', 'deliveryfee', 'postagefee', 'shippingamount', 'freightamount', 'logisticsfee', 'shippingcost', 'deliverycost', 'postage', 'freightcost', 'logisticsamount'], 0);
                                        for (var j = 0; j < fees.length; j++) {
                                            var fee = fees[j].value;
                                            if ((typeof fee === 'number' && fee === 0) ||
                                                (typeof fee === 'string' && /^\s*(?:0+(?:[.,]0+)?|free|gratuit|gratis)\s*$/i.test(fee))) return true;
                                        }
                                        var text = '';
                                        try { text = JSON.stringify(p).toLowerCase(); } catch (e) {}
                                        return ['free shipping', 'free delivery', 'free postage', 'livraison gratuite', 'livraison offerte',
                                            'envío gratis', 'envio gratis', 'envío gratuito', 'envio gratuito',
                                            'شحن مجاني', 'شحن مجانا', 'توصيل مجاني', 'توصيل مجانا', '免邮', '包邮', '送料無料', '무료배송'].some(function(term) {
                                                return text.indexOf(term) !== -1;
                                            });
                                    }

                                    var mapped = products.map(function(p) {
                                        var isFree = getProductFreeShipping(p);
                                        try {
                                            var str = JSON.stringify(p).toLowerCase();
                                            // Multilingual free-shipping detection. Normalize accents so both
                                            // accented and unaccented storefront text can match.
                                            var normalizeShippingText = function(value) {
                                                var normalized = String(value || '').toLowerCase();
                                                try { normalized = normalized.normalize('NFD').replace(/[\u0300-\u036f]/g, ''); } catch (e) {}
                                                return normalized.replace(/[\u00a0\u202f]/g, ' ').replace(/\s+/g, ' ');
                                            };
                                            var normalizedProductText = normalizeShippingText(str);
                                            var freeKeywords = [
                                                '"shippingfee":"0"', '"shippingfee":0', '"freight":"0"', '"freight":0', '"is_free_shipping":true', '"isfreeshipping":true',
                                                'free shipping', 'free ship', 'freeship', 'free delivery', 'free postage',
                                                'envio gratis', 'envío gratis', 'envio gratuito', 'entrega gratis',
                                                'livraison gratuite', 'livraison offerte', 'envoi gratuit',
                                                'kostenloser versand', 'kostenlose lieferung', 'gratis versand',
                                                'spedizione gratuita', 'consegna gratuita',
                                                'frete grátis', 'frete gratis', 'envio grátis', 'entrega grátis',
                                                'gratis verzending', 'gratis bezorging',
                                                'darmowa dostawa', 'darmowa wysyłka',
                                                'бесплатная доставка',
                                                'ücretsiz kargo', 'ücretsiz gönderim',
                                                'شحن مجاني', 'شحن مجانا', 'توصيل مجاني', 'توصيل مجانا', 'شحن مجانى', 'مفت شپنگ', 'ارسال رایگان',
                                                '免邮', '包邮', '免费送货', '免费配送', '免郵', '包郵', '免費送貨', '免費配送',
                                                '送料無料', '配送無料',
                                                '무료 배송', '무료배송', '무료 배달',
                                                'miễn phí vận chuyển', 'miễn phí giao hàng',
                                                'ส่งฟรี', 'จัดส่งฟรี',
                                                'gratis ongkir', 'pengiriman gratis',
                                                'משלוח חינם',
                                                'δωρεάν αποστολή',
                                                'doprava zdarma',
                                                'gratis frakt', 'fri fragt',
                                                'ingyenes szállítás',
                                                'livrare gratuită',
                                                'безкоштовна доставка', 'безплатна доставка',
                                                'besplatna dostava', 'бесплатна достава',
                                                'brezplačna dostava',
                                                'nemokamas pristatymas', 'bezmaksas piegāde', 'tasuta kohaletoimetamine',
                                                'enviament gratuït',
                                                'libreng pagpapadala',
                                                'मुफ्त शिपिंग', 'मुफ़्त डिलीवरी', 'बिनामूल्य शिपिंग', 'निःशुल्क ढुवानी', 'இலவச டெலிவரி', 'ఉచిత షిప్పింగ్', 'സൗജന്യ ഷിപ്പിംഗ്', 'विनामूल्य शिपिंग', 'મફત શિપિંગ', 'ਮੁਫ਼ਤ ਸ਼ਿਪਿੰਗ',
                                                'usafirishaji bure', 'gratis aflewering',
                                                'უფასო მიწოდება', 'անվճար առաքում', 'pulsuz çatdırılma',
                                                'тегін жеткізу', 'bepul yetkazib berish', 'үнэгүй хүргэлт',
                                                'නොමිලේ නැව්ගත කිරීම',
                                                // Additional language and regional variants (50+ languages overall).
                                                'бесплатна доставка', 'безплатна доставка', 'besplatna dostava',
                                                'besplatna isporuka', 'besplatna dostava', 'besplatna dostava',
                                                'besplatna dostava', 'besplatno slanje', 'besplatna dostava',
                                                'darmowa przesylka', 'bezplatna doprava', 'doprava zadarmo',
                                                'doprava zdarma', 'ingyenes szallitas', 'nemokamas pristatymas',
                                                'bezmaksas piegade', 'tasuta tarne', 'tasuta kohaletoimetamine',
                                                'gratis frakt', 'fri frakt', 'gratis levering', 'fri levering',
                                                'gratis forsendelse', 'ilmainen toimitus', 'maksuton toimitus',
                                                'ókeypis sending', 'ókeypis heimsending', 'livraison sans frais',
                                                'expedition gratuite', 'envio sem custos', 'entrega sem custos',
                                                'envio gratuito', 'envio gratis', 'spedizione senza costi',
                                                'consegna senza costi', 'kostenloser versand', 'versandkostenfrei',
                                                'kostenfreie lieferung', 'gratis verzending', 'verzending gratis',
                                                'envio gratuito', 'porte gratis', 'frete gratuito',
                                                'livrare fara costuri', 'transport gratuit', 'livrare gratuita',
                                                'bezplatna dostava', 'бесплатная пересылка', 'доставка бесплатно',
                                                'бесплатная отправка', 'бесплатная доставка товара',
                                                'ücretsiz teslimat', 'kargo bedava', 'bedava kargo',
                                                'ücretsiz kargo', 'ücretsiz gönderi', 'pulsuz catdirilma',
                                                'pulsuz gonderis', 'бесплатная жеткізу', 'акысыз жеткирүү',
                                                'акысыз жеткирүү', 'bepul yetkazish', 'bepul dostavka',
                                                'бепул етказиб бериш', 'arzan yetkazip bermek',
                                                'бесплатная доставка', 'бесплатная доставка по стране',
                                                'უფასო მიწოდება', 'անվճար առաքում', 'مفت ترسیل',
                                                'مفت شپنگ', 'مفت ڈیلیوری', 'وړیا لېږد', 'free delivery',
                                                'free shipping worldwide', 'no shipping fee', 'shipping fee free',
                                                'shipping is free', 'delivery at no cost', 'free standard delivery',
                                                'फ्री शिपिंग', 'मुफ्त डिलीवरी', 'निःशुल्क डिलीवरी',
                                                'বিনামূল্যে ডেলিভারি', 'বিনামূল্যে শিপিং', 'मोफत 배송',
                                                'निःशुल्क ढुवानी', 'नि:शुल्क ढुवानी', 'বিনামূল্যে পরিবহন',
                                                'இலவச கப்பல்', 'இலவச அனுப்புதல்', 'ఉచిత డెలివరీ',
                                                'ఉచిత రవాణా', 'സൗജന്യ ഡെലിവറി', 'സൗജന്യ ഷിപ്പിംഗ്',
                                                'ಉಚಿತ ವಿತರಣೆ', 'ಉಚಿತ ಸಾಗಣೆ', 'મફત ડિલિવરી',
                                                'ਮੁਫ਼ਤ ਡਿਲਿਵਰੀ', 'бесплатная доставка', 'უფასო გაგზავნა',
                                                'უფასო ტრანსპორტირება', 'უფასო გადაზიდვა',
                                                '무료 배송', '무료배송', '배송비 무료', '送料 無料',
                                                '送料無料', '配送料 無料', '免運費', '免運费',
                                                '免邮费', '包邮到家', '送料無料配送',
                                                'miễn phí ship', 'freeship', 'giao hàng miễn phí',
                                                'ส่งฟรีทั่วประเทศ', 'ค่าจัดส่งฟรี', 'penghantaran percuma',
                                                'pos percuma', 'pengiriman bebas biaya', 'ongkir gratis',
                                                'gratis ongkir', 'libreng delivery', 'libreng shipping',
                                                'libreng pagpapadala', 'libreng paghahatid',
                                                'משלוח ללא עלות', 'δωρεάν μεταφορικά', 'δωρεάν παράδοση',
                                                'doprava bez poplatku', 'dostava besplatna',
                                                'darmowa wysylka', 'besplatna dostava',
                                                'livraison gratuite a domicile', 'entrega gratuita a domicilio',
                                                'gratis levering', 'gratis verzending', 'gratis frakt',
                                                'gratuito envio', 'envio sem taxa', 'frete sem custo',
                                                'envio gratis', 'free of charge shipping'
                                            ];
                                            isFree = isFree || freeKeywords.some(function(keyword) {
                                                return normalizedProductText.includes(normalizeShippingText(keyword));
                                            });
                                            
                                        } catch(e) {}
                                        return {
                                            id: p.productId ? String(p.productId) : "", title: p.title ? p.title.displayTitle : $jsUnknownTitle,
                                            price: p.prices && p.prices.salePrice ? p.prices.salePrice.formattedPrice : "—",
                                            image: p.image && p.image.imgUrl ? (p.image.imgUrl.startsWith('//') ? 'https:' + p.image.imgUrl : p.image.imgUrl) : "",
                                            rating: getProductRating(p),
                                            sold: getProductSold(p), isFreeShipping: isFree
                                        };
                                    });
                                    // IMPORTANT: Do not open product detail pages in the background.
                                    // All enrichment is restricted to the current recommendation/listing response
                                    // to avoid triggering AliExpress CAPTCHA challenges.
                                    AndroidInterface.onProductsFetched(JSON.stringify(mapped), newStreamId, pageTitle, image, productId);
                                } else { AndroidInterface.onError($jsNoApiResult); }
                            }).catch(err => AndroidInterface.onError($jsNetworkErrorPrefix + err.message));
                    }

                    checkAndFetch();

                } catch(e) { AndroidInterface.onError(e.message); }
            }, $delayMs);
        """.trimIndent()

        visibleWebView.evaluateJavascript(jsCode, null)
    }

    inner class WebAppInterface {
        @JavascriptInterface
        fun onImageSearchResults(jsonData: String) {
            this@NezzerActivity.onImageSearchResults(jsonData)
        }

        @JavascriptInterface
        fun onProductsFetched(jsonData: String, streamId: String, pageTitle: String, pageImage: String, currentProductId: String) {
            runOnUiThread {
                timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
                timeoutHandler.removeCallbacks(pageLoadTimeoutRunnable)
                timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
                timeoutHandler.removeCallbacks(silentRetryRunnable)

                if (currentPage == 1) {
                    if (streamId.isNotEmpty()) currentStreamId = streamId
                    if (pageTitle.isNotEmpty()) originalProductTitle = pageTitle
                    if (pageImage.isNotEmpty()) originalProductImage = pageImage
                    if (currentProductId.isNotEmpty()) originalProductId = currentProductId

                }
                loadingOverlay.visibility = View.GONE
                parseAndShowResults(jsonData)
            }
        }

        @JavascriptInterface
        fun onProductMetricsUpdated(jsonData: String) {
            runOnUiThread {
                try {
                    val metrics = JSONArray(jsonData)
                    val byId = HashMap<String, JSONObject>()
                    for (i in 0 until metrics.length()) {
                        val obj = metrics.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "")
                        if (id.isNotEmpty()) byId[id] = obj
                    }

                    for (i in allLoadedProducts.indices) {
                        val current = allLoadedProducts[i]
                        val update = byId[current.id] ?: continue
                        val fetchedRating = update.optString("rating", "0").toFloatOrNull() ?: 0f
                        val fetchedSold = update.optString("sold", "0").toLongOrNull() ?: 0L
                        val fetchedFreeShipping = update.optBoolean("isFreeShipping", false)
                        allLoadedProducts[i] = current.copy(
                            rating = if (fetchedRating > 0f) fetchedRating else current.rating,
                            sold = if (fetchedSold > 0L) fetchedSold else current.sold,
                            isFreeShipping = current.isFreeShipping || fetchedFreeShipping
                        )
                    }

                    if (::adapter.isInitialized) {
                        selectSeeds()
                        adapter.updateData(sortList(allLoadedProducts, currentSortMode).toMutableList())
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        @JavascriptInterface
        fun onCaptchaFound() {
            runOnUiThread {
                if (!isSolvingCaptcha) {
                    isSolvingCaptcha = true
                    pendingProductRetryRunnable?.let { timeoutHandler.removeCallbacks(it) }
                    pendingProductRetryRunnable = null
                    isRetrying = false

                    timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
                    timeoutHandler.removeCallbacks(pageLoadTimeoutRunnable)
                    timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
                    timeoutHandler.removeCallbacks(silentRetryRunnable)

                    loadingOverlay.visibility = View.GONE
                    visibleWebView.visibility = View.VISIBLE

                    val warningText = getString(R.string.nezzer_captcha_speed_warning)
                    val jsBanner = """
                        (function() {
                            var existing = document.getElementById('nezzer-captcha-banner');
                            if (existing) existing.remove();

                            var banner = document.createElement('div');
                            banner.id = 'nezzer-captcha-banner';
                            banner.style.cssText = 'position:fixed; top:0; left:0; width:100%; background-color:#EF4444; color:#FFFFFF; text-align:center; padding:32px 12px 12px; font-size:14px; font-family:sans-serif; z-index:2147483647; box-shadow: 0 2px 4px rgba(0,0,0,0.3); transition: opacity 0.3s;';
                            banner.innerText = '$warningText';
                            
                            document.body.appendChild(banner);
                        })();
                    """.trimIndent()

                    visibleWebView.evaluateJavascript(jsBanner, null)
                }
            }
        }

        @JavascriptInterface
        fun onCaptchaResolved() {
            runOnUiThread {
                handleCaptchaResolved()
            }
        }

        @JavascriptInterface
        fun onErrorPageFound() {
            runOnUiThread {
                // A missing-product page must trigger retry even on the very first search.
                retryLoadingProduct(getString(R.string.nezzer_retry_page_not_found))
            }
        }

        @JavascriptInterface
        fun onError(errorMsg: String) {
            runOnUiThread {
                // "Not a product page" is the exact case where AliExpress shows
                // its page-not-found screen instead of a product URL. Do not
                // suppress it during the first search; retryLoadingProduct waits 1s.
                retryLoadingProduct(errorMsg)
            }
        }
    }

    private fun calculateRelevanceScore(originalTitle: String, productTitle: String): Int {
        if (originalTitle.isEmpty()) return 0
        val cleanOriginal = originalTitle.lowercase().replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
        val cleanProduct = productTitle.lowercase().replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
        val stopWords = setOf("the", "and", "for", "with", "this", "that", "from", "your", "من", "في", "على", "مع", "إلى", "عن", "هذا", "هذه", "usb", "type", "pc", "new", "hot", "sale", "high", "quality", "original", "flash", "drive", "ve", "ile", "için", "bir", "de", "da")
        val originalWords = cleanOriginal.split("\\s+".toRegex()).filter { it.length > 2 && !stopWords.contains(it) }.toSet()
        val productWords = cleanProduct.split("\\s+".toRegex()).toSet()

        var matchCount = 0
        for (word in originalWords) { 
            if (productWords.contains(word)) matchCount++ 
        }
        return matchCount
    }

    private fun selectSeeds() {
        seedProductForPage2 = null
        seedProductForPage3 = null

        if (allLoadedProducts.isEmpty()) return

        val sortedByRelevance = allLoadedProducts.sortedByDescending { product ->
            calculateRelevanceScore(originalProductTitle, product.title)
        }

        val seed1 = sortedByRelevance.firstOrNull() ?: return
        seedProductForPage2 = seed1

        var seed2 = sortedByRelevance.firstOrNull { product -> 
            product.id != seed1.id && 
            (product.rating != seed1.rating || product.sold != seed1.sold)
        }

        if (seed2 == null) {
            seed2 = sortedByRelevance.firstOrNull { it.id != seed1.id }
        }

        seedProductForPage3 = seed2
    }

    private fun parseAndShowResults(jsonData: String) {
        val newProducts = mutableListOf<Product>()
        val existingIds = allLoadedProducts.map { it.id }.toSet()

        try {
            val jsonArray = JSONArray(jsonData)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val title = obj.optString("title", getString(R.string.nezzer_default_title))
                val id = obj.optString("id", "")

                if (id == originalProductId && originalProductId.isNotEmpty()) continue
                if (id.isNotEmpty() && existingIds.contains(id)) continue 

                newProducts.add(Product(id, title, obj.optString("price", "—"), obj.optString("image", ""), obj.optString("rating", "0").toFloatOrNull() ?: 0f, obj.optString("sold", "0").toLongOrNull() ?: 0L, obj.optBoolean("isFreeShipping", false)))
            }
        } catch (e: Exception) { e.printStackTrace() }

        if (currentPage == 1) {
            allLoadedProducts.clear()
            allLoadedProducts.addAll(newProducts)
            selectSeeds()
            showResultsBottomSheet()
        } else {
            if (newProducts.isNotEmpty()) {
                allLoadedProducts.addAll(newProducts)
                adapter.addMoreProducts(newProducts)
            } else {
                hasMoreRelevantPages = false
            }
            isLoadingMore = false
            bottomSpinner?.visibility = View.GONE
        }

        if (!isSolvingCaptcha) {
            visibleWebView.visibility = View.INVISIBLE
            searchInterface.visibility = View.VISIBLE
            loadingOverlay.visibility = View.GONE
        }
    }

    private fun showResultsBottomSheet() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_results, null)
        dialog.setContentView(view)

        resultsDialog = dialog

        dialog.setOnDismissListener {
            if (!isStartingNewSearch) {
                resetToSearchState()
            }
            isStartingNewSearch = false
        }

        val parentLayout = view.parent as View
        val behavior = BottomSheetBehavior.from(parentLayout)
        behavior.state = BottomSheetBehavior.STATE_EXPANDED
        behavior.peekHeight = ViewGroup.LayoutParams.MATCH_PARENT
        behavior.isDraggable = false

        val recyclerView = view.findViewById<RecyclerView>(R.id.recyclerView)
        bottomSpinner = view.findViewById(R.id.bottomLoadingSpinner)
        recyclerView.layoutManager = GridLayoutManager(this, if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 3 else 2)

        val sortedList = sortList(allLoadedProducts, currentSortMode).toMutableList()

        adapter = ProductAdapter(sortedList) { product, clickedView ->
            openAffiliateLink(product.id, clickedView)
        }

        recyclerView.adapter = adapter

        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(rv, dx, dy)
                if (!rv.canScrollVertically(1)) {
                    if (!isLoadingMore && currentPage < MAX_PAGES && hasMoreRelevantPages) {
                        isLoadingMore = true

                        val nextPage = currentPage + 1
                        if (nextPage == 2) {
                            currentSeedProductId = seedProductForPage2?.id
                            currentSeedImage = seedProductForPage2?.imageUrl
                        } else if (nextPage == 3) {
                            currentSeedProductId = seedProductForPage3?.id
                            currentSeedImage = seedProductForPage3?.imageUrl
                        } else {
                            currentSeedProductId = null
                            currentSeedImage = null
                        }

                        currentPage = nextPage
                        bottomSpinner?.visibility = View.VISIBLE
                        hasInjected = false

                        timeoutHandler.removeCallbacks(strictFiveSecondRunnable)
                        timeoutHandler.removeCallbacks(pageLoadTimeoutRunnable)
                        timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
                        timeoutHandler.removeCallbacks(silentRetryRunnable)

                        timeoutHandler.postDelayed(strictFiveSecondRunnable, 5000)

                        visibleWebView.loadUrl(currentProductUrl)
                    }
                }
            }
        })

        val btnCheapest = view.findViewById<MaterialButton>(R.id.btnCheapest)
        val btnPopular = view.findViewById<MaterialButton>(R.id.btnPopular)
        val btnRating = view.findViewById<MaterialButton>(R.id.btnRating)

        btnCheapest.setText(R.string.nezzer_sort_cheapest)
        btnPopular.setText(R.string.nezzer_sort_popular)
        btnRating.setText(R.string.nezzer_sort_rating)

        fun setSortMode(mode: String, activeBtn: MaterialButton, inactiveBtns: List<MaterialButton>) {
            currentSortMode = mode
            activeBtn.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_brand_red))
            activeBtn.setTextColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_text_on_brand))
            inactiveBtns.forEach { btn ->
                btn.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_sort_inactive_background))
                btn.setTextColor(ContextCompat.getColor(this@NezzerActivity, R.color.nezzer_sort_inactive_text))
            }
            val resortedList = sortList(allLoadedProducts, mode).toMutableList()
            adapter.updateData(resortedList)
            recyclerView.scrollToPosition(0)
        }

        setSortMode(currentSortMode, btnPopular, listOf(btnCheapest, btnRating))
        btnCheapest.setOnClickListener { setSortMode("cheapest", btnCheapest, listOf(btnPopular, btnRating)) }
        btnPopular.setOnClickListener { setSortMode("popular", btnPopular, listOf(btnCheapest, btnRating)) }
        btnRating.setOnClickListener { setSortMode("rating", btnRating, listOf(btnCheapest, btnPopular)) }

        dialog.show()
    }

    private fun sortList(list: List<Product>, mode: String): List<Product> {
        return when (mode) {
            "cheapest" -> list.sortedBy { extractPrice(it.price) }
            "rating" -> list.sortedByDescending { it.rating }
            else -> list.sortedByDescending { it.sold }
        }
    }

    private fun extractPrice(priceStr: String): Double {
        val numeric = priceStr.trim().replace(Regex("[^0-9,.]"), "")
        if (numeric.isEmpty()) return Double.MAX_VALUE

        val lastComma = numeric.lastIndexOf(',')
        val lastDot = numeric.lastIndexOf('.')
        val decimalSeparator = when {
            lastComma >= 0 && lastDot >= 0 -> if (lastComma > lastDot) ',' else '.'
            lastComma >= 0 -> if (numeric.length - lastComma - 1 in 1..2) ',' else null
            lastDot >= 0 -> if (numeric.length - lastDot - 1 in 1..2) '.' else null
            else -> null
        }

        val normalized = buildString {
            numeric.forEachIndexed { index, char ->
                when {
                    char.isDigit() -> append(char)
                    char == decimalSeparator -> append('.')
                }
            }
        }
        return normalized.toDoubleOrNull() ?: Double.MAX_VALUE
    }

    /**
     * Clear product-related temporary data once per app process start.
     * SharedPreferences, WebView cookies, account/session data and app settings are preserved.
     */
    private fun clearProductDataOnAppStart() {
        synchronized(NezzerActivity::class.java) {
            if (productCacheClearedForProcess) return
            productCacheClearedForProcess = true
        }

        // Reset only in-memory product/search state.
        allLoadedProducts.clear()
        currentPage = 1
        currentStreamId = null
        currentSeedProductId = null
        currentSeedImage = null
        seedProductForPage2 = null
        seedProductForPage3 = null
        originalProductTitle = ""
        originalProductImage = ""
        originalProductId = ""
        currentProductUrl = ""
        hasInjected = false
        hasMoreRelevantPages = false
        isLoadingMore = false
        pendingProductRetryRunnable = null
        timeoutHandler.removeCallbacksAndMessages(null)

        // Remove the previous product URL and cached WebView page resources.
        if (::urlInput.isInitialized) {
            urlInput.text?.clear()
        }
        if (::visibleWebView.isInitialized) {
            try {
                visibleWebView.stopLoading()
                visibleWebView.loadUrl("about:blank")
                visibleWebView.clearHistory()
                visibleWebView.clearCache(true)
                visibleWebView.clearFormData()
            } catch (_: Exception) {
            }
        }

        // ProductAdapter is the only Glide user in this project.
        // Clear memory now and disk cache off the main thread before enabling search.
        try {
            Glide.get(applicationContext).clearMemory()
        } catch (_: Exception) {
        }

        if (::startButton.isInitialized) {
            startButton.isEnabled = false
        }
        Thread {
            try {
                Glide.get(applicationContext).clearDiskCache()
            } catch (_: Exception) {
            } finally {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && ::startButton.isInitialized) {
                        startButton.isEnabled = true
                    }
                }
            }
        }.start()
    }

    companion object {
        @Volatile
        private var productCacheClearedForProcess = false
    }

}
