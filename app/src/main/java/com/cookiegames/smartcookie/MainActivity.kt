package com.cookiegames.smartcookie

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private lateinit var visibleWebView: WebView
    private lateinit var urlInput: EditText
    private lateinit var startButton: MaterialButton
    private lateinit var searchInterface: LinearLayout
    private lateinit var loadingOverlay: LinearLayout
    private lateinit var currencySelector: MaterialCardView
    private lateinit var currencyText: TextView
    
    private lateinit var sharedPrefs: SharedPreferences
    private var selectedCurrency = "AUTO"
    private var detectedIPCurrency: String? = null 

    private var currentPage = 1
    private var currentSortMode = "popular"
    private val allLoadedProducts = mutableListOf<Product>()
    private lateinit var adapter: ProductAdapter
    private var bottomSpinner: ProgressBar? = null 
    private var resultsDialog: BottomSheetDialog? = null 

    private var hasInjected = false
    private var targetUrl: String = ""

    private val timeoutHandler = Handler(Looper.getMainLooper())
    
    private val fetchResultsTimeoutRunnable = Runnable {
        if (loadingOverlay.visibility == View.VISIBLE) {
            loadingOverlay.visibility = View.GONE
            Toast.makeText(this, "انتهت المهلة (30 ثانية). قد تحتاج لتسجيل الدخول أو أن الرابط غير مدعوم.", Toast.LENGTH_LONG).show()
            resetToSearchState()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        visibleWebView = findViewById(R.id.visibleWebView)
        urlInput = findViewById(R.id.urlInput)
        startButton = findViewById(R.id.startButton)
        searchInterface = findViewById(R.id.searchInterface)
        loadingOverlay = findViewById(R.id.loadingOverlay)
        currencySelector = findViewById(R.id.currencySelector)
        currencyText = findViewById(R.id.currencyText)

        setupWebView()
        setupUI()
        handleShareIntent(intent)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val settings = visibleWebView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.setSupportMultipleWindows(false)
        settings.setGeolocationEnabled(false)
        
        settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; SM-S918B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(visibleWebView, true)

        visibleWebView.addJavascriptInterface(WebAppInterface(this), "AndroidBridge")

        visibleWebView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                super.onPageStarted(view, url, favicon)
                hasInjected = false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (!hasInjected && url != null && url.contains("/item/")) {
                    injectFetchScript()
                }
            }
        }

        visibleWebView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                if (newProgress >= 50 && !hasInjected && view?.url?.contains("/item/") == true) {
                    injectFetchScript()
                }
            }
        }
    }

    private fun injectFetchScript() {
        if (hasInjected) return
        hasInjected = true
        
        try {
            val script = assets.open("fetch_script.js").bufferedReader().use { it.readText() }
            visibleWebView.evaluateJavascript(script, null)
        } catch (e: Exception) {
            Log.e("SenkoBrowser", "Error reading script", e)
        }
    }

    inner class WebAppInterface(private val mContext: Context) {
        @JavascriptInterface
        fun onProductsFetched(jsonData: String) {
            runOnUiThread {
                timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
                visibleWebView.visibility = View.GONE
                loadingOverlay.visibility = View.GONE
                parseAndShowResults(jsonData)
            }
        }

        @JavascriptInterface
        fun onError(errorMsg: String) {
            runOnUiThread {
                timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
                loadingOverlay.visibility = View.GONE
                Toast.makeText(mContext, "خطأ: $errorMsg", Toast.LENGTH_LONG).show()
                resetToSearchState()
            }
        }
    }

    private fun setupUI() {
        sharedPrefs = getSharedPreferences("NezzerPrefs", Context.MODE_PRIVATE)
        selectedCurrency = sharedPrefs.getString("selected_currency", "AUTO") ?: "AUTO"

        if (selectedCurrency != "AUTO") {
            currencyText.text = selectedCurrency
        } else {
            detectCurrencyByIP()
        }

        setupCurrencySelector()

        startButton.setOnClickListener {
            val productUrl = urlInput.text.toString().trim()
            if (productUrl.isNotEmpty() && productUrl.startsWith("http")) {
                startSearchProcess(productUrl)
            } else {
                Toast.makeText(this, "Veuillez entrer un lien valide", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun detectCurrencyByIP() {
        Thread {
            try {
                val url = URL("https://ipapi.co/json/")
                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 5000
                if (conn.responseCode == 200) {
                    val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                    val detectedCurrency = json.optString("currency", "USD")
                    runOnUiThread {
                        detectedIPCurrency = detectedCurrency
                        if (selectedCurrency == "AUTO") currencyText.text = detectedCurrency
                    }
                }
            } catch (e: Exception) { e.printStackTrace() }
        }.start()
    }

    private fun setupCurrencySelector() {
        currencySelector.setOnClickListener {
            val currenciesList = mutableListOf<String>()
            val currencyCodesList = mutableListOf<String>()

            if (selectedCurrency == "AUTO") {
                val localName = if (detectedIPCurrency != null) "Devise locale ($detectedIPCurrency)" else "Automatique (Selon le pays)"
                currenciesList.add(localName); currencyCodesList.add("AUTO")
            } else {
                currenciesList.add("Devise sélectionnée ($selectedCurrency)"); currencyCodesList.add(selectedCurrency)
                currenciesList.add("Automatique (Selon le pays)"); currencyCodesList.add("AUTO")
            }
            currenciesList.add("Dollar Américain (USD)"); currencyCodesList.add("USD")
            currenciesList.add("Euro (EUR)"); currencyCodesList.add("EUR")
            currenciesList.add("Yuan Chinois (CNY)"); currencyCodesList.add("CNY")

            var checkedItem = currencyCodesList.indexOf(selectedCurrency)
            if (checkedItem == -1) checkedItem = 0

            AlertDialog.Builder(this)
                .setTitle("Choisir la devise")
                .setSingleChoiceItems(currenciesList.toTypedArray(), checkedItem) { dialog, which ->
                    selectedCurrency = currencyCodesList[which]
                    currencyText.text = if (selectedCurrency == "AUTO") (detectedIPCurrency ?: "Auto") else selectedCurrency
                    sharedPrefs.edit().putString("selected_currency", selectedCurrency).apply()
                    dialog.dismiss()
                }.show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent) 
        handleShareIntent(intent) 
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (sharedText != null) {
                val webLink = "(https?://[^\\s]+)".toRegex().find(sharedText)?.value
                if (webLink != null) {
                    urlInput.setText(webLink)
                    startSearchProcess(webLink)
                }
            }
        }
    }

    private fun startSearchProcess(url: String) {
        if (resultsDialog != null && resultsDialog!!.isShowing) {
            resultsDialog!!.dismiss(); resultsDialog = null
        }

        currentPage = 1
        allLoadedProducts.clear()
        hasInjected = false
        targetUrl = url

        searchInterface.visibility = View.GONE
        visibleWebView.visibility = View.VISIBLE 
        loadingOverlay.visibility = View.VISIBLE 

        timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
        timeoutHandler.postDelayed(fetchResultsTimeoutRunnable, 30000)

        visibleWebView.loadUrl(url)
    }

    private fun resetToSearchState() {
        timeoutHandler.removeCallbacks(fetchResultsTimeoutRunnable)
        currentPage = 1
        allLoadedProducts.clear()
        hasInjected = false
        
        searchInterface.visibility = View.VISIBLE
        visibleWebView.visibility = View.GONE
        loadingOverlay.visibility = View.GONE
        visibleWebView.loadUrl("about:blank") 
    }

    override fun onBackPressed() {
        if (searchInterface.visibility == View.VISIBLE) {
            super.onBackPressed()
        } else {
            if (resultsDialog != null && resultsDialog!!.isShowing) {
                resultsDialog!!.dismiss()
            }
            resetToSearchState()
        }
    }

    private fun parseAndShowResults(jsonData: String) {
        val newProducts = mutableListOf<Product>()
        try {
            val jsonArray = JSONArray(jsonData)
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                newProducts.add(Product(
                    obj.optString("id"),
                    obj.optString("title"),
                    obj.optString("price"),
                    obj.optString("image"),
                    obj.optString("rating").toFloatOrNull() ?: 0f,
                    obj.optString("sold").toLongOrNull() ?: 0L,
                    obj.optBoolean("isFreeShipping", false)
                ))
            }
        } catch (e: Exception) { e.printStackTrace() }

        if (newProducts.isEmpty()) {
            Toast.makeText(this, "لم يتم العثور على منتجات مطابقة.", Toast.LENGTH_LONG).show()
            resetToSearchState()
            return
        }

        allLoadedProducts.clear()
        allLoadedProducts.addAll(newProducts)
        showResultsBottomSheet()
    }

    private fun showResultsBottomSheet() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.bottom_sheet_results, null)
        dialog.setContentView(view)

        resultsDialog = dialog 
        dialog.setOnDismissListener { resetToSearchState() }

        dialog.setOnShowListener {
            val bottomSheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (bottomSheet != null) {
                bottomSheet.layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
                val behavior = BottomSheetBehavior.from(bottomSheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
                behavior.isDraggable = false 
            }
        }

        val recyclerView = view.findViewById<RecyclerView>(R.id.recyclerView)
        bottomSpinner = view.findViewById(R.id.bottomLoadingSpinner)
        recyclerView.layoutManager = GridLayoutManager(this, 2)

        val sortedList = sortList(allLoadedProducts, currentSortMode).toMutableList()
        
        adapter = ProductAdapter(sortedList) { product, clickedView -> 
            openAffiliateLink(product.id, clickedView) 
        }
        recyclerView.adapter = adapter

        val btnCheapest = view.findViewById<MaterialButton>(R.id.btnCheapest)
        val btnPopular = view.findViewById<MaterialButton>(R.id.btnPopular)
        val btnRating = view.findViewById<MaterialButton>(R.id.btnRating)

        fun setSortMode(mode: String, activeBtn: MaterialButton, inactiveBtns: List<MaterialButton>) {
            currentSortMode = mode
            activeBtn.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#EF4444"))
            activeBtn.setTextColor(Color.parseColor("#FFFFFF"))
            inactiveBtns.forEach { btn ->
                btn.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#E0E0E0"))
                btn.setTextColor(Color.parseColor("#333333"))
            }
            adapter.updateData(sortList(allLoadedProducts, mode).toMutableList())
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

    private fun openAffiliateLink(productId: String, clickedView: View) {
        if (productId.isEmpty()) return
        val originalUrl = "https://www.aliexpress.com/item/$productId.html"
        val workerApi = "https://smart-shopper-proxy.fislilouiza91.workers.dev/?url=${URLEncoder.encode(originalUrl, "UTF-8")}"

        val popupWindow = android.widget.PopupWindow(this)
        val frameLayout = android.widget.FrameLayout(this)
        
        val progressBar = ProgressBar(this)
        val params = android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.gravity = android.view.Gravity.CENTER
        frameLayout.addView(progressBar, params)
        
        frameLayout.setBackgroundColor(android.graphics.Color.parseColor("#80000000")) 

        popupWindow.contentView = frameLayout
        popupWindow.width = clickedView.width
        popupWindow.height = clickedView.height
        popupWindow.isFocusable = true
        popupWindow.isOutsideTouchable = false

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
                conn.setRequestProperty("User-Agent", "Mozilla/5.0")
                
                if (conn.responseCode == 200) {
                    val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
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
                
                try {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(finalLink))
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
                } catch (e: Exception) {
                    Toast.makeText(this, "Impossible d'ouvrir le lien", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }
}
