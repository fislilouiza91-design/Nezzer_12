package com.cookiegames.smartcookie

import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class SimilarProductCard(
    val productId: String,
    val title: String,
    val imageUrl: String,
    val price: String,
    val rating: String,
    val sold: String,
    val productUrl: String
)

/**
 * Dedicated ImageSearch V3 client. It sends the image-search parameters used
 * by AliExpress' similar-image flow, independently of Nezzer's legacy product
 * recommendation flow.
 */
class AliExpressSimilarSearchClient {

    companion object {
        private const val APP_ID = "19587"
        private const val APP_KEY = "24815441"
        private const val APP_VERSION = "8.180.1"
        private const val API_PATH = "/h5/mtop.relationrecommend.aliexpressrecommend.recommend/1.0/"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    fun search(
        cookieHeader: String,
        productPageUrl: String,
        imageUrl: String,
        osf: String,
        productId: String,
        skuId: String,
        pageId: String,
        page: Int = 1,
        streamId: String? = null,
        callback: (List<SimilarProductCard>, String?) -> Unit
    ): Call? {
        val tokenCookie = cookieValue(cookieHeader, "_m_h5_tk")
        val token = tokenCookie.substringBefore("_")
        if (token.isBlank()) {
            callback(emptyList(), "لم يتم العثور على رمز جلسة AliExpress في ملفات الارتباط.")
            return null
        }

        val aep = cookieValue(cookieHeader, "aep_usuc_f")
        val xman = decode(cookieValue(cookieHeader, "xman_us_f"))
        val cna = cookieValue(cookieHeader, "cna")
        val acsRt = xmanValue(xman, "acs_rt")
        val locale = xmanValue(xman, "x_locale")
            .ifBlank { aepValue(aep, "b_locale") }
            .ifBlank { "en_US" }
        val currency = aepValue(aep, "c_tp").ifBlank { "USD" }
        val region = aepValue(aep, "region").ifBlank { "US" }

        // Match the previously working Nezzer MTOP payload. The selected gallery
        // image is the image signed into this request, not the original page image.
        val params = JSONObject().apply {
            put("DEBUG_", false)
            put("buyerAliId", "")
            put("clientType", "pc")
            put("cookieId", cna)
            put("currency", currency)
            put("image", imageUrl.substringBefore("_"))
            put("isNewImageSearch", true)
            put("lang", locale)
            put("locale", locale)
            put("osf", osf)
            put("page", page)
            put("pageSize", 20)
            put("platform", "pc")
            put("productId", productId)
            put("recommendInfo", JSONObject().apply {
                put("cna", cna)
                put("foreverRandomToken", acsRt)
                put("pageId", pageId)
            }.toString())
            put("searchBizScene", "imageSearch")
            put("selectedStyleTab", 0)
            put("shipToCountry", region)
            put("shpt_co", region)
            put("sortOrder", "default")
            put("sortType", "default")
            put("sversion", 10000)
            put("visitorId", cna)
            put("x-appKey", APP_KEY.toLong())
            put("x-reqbiz-ext", "affi_params%3D%2Cae_u_p_s%3D2%2Cglobal_abtest%3D%257B%2522global_union_ab_exp_4%2522%253A%25220%2522%252C%2522st_SE_1736852788277%2522%253A%2522stg_4159%2522%257D")
            put("_city", "")
            put("_currency", currency)
            put("_state", "")
            if (!streamId.isNullOrBlank()) {
                put("streamId", streamId)
                put("realReffer", "")
            }
        }

        val data = JSONObject()
            .put("appId", APP_ID)
            .put("params", params.toString())
            .toString()
        val timestamp = System.currentTimeMillis().toString()
        val sign = md5("$token&$timestamp&$APP_KEY&$data").lowercase()
        val apiHost = if (productPageUrl.contains("aliexpress.us", true)) {
            "recom-acs.aliexpress.us"
        } else {
            "recom-acs.aliexpress.com"
        }
        val apiUrl = "https://$apiHost$API_PATH" +
            "?jsv=2.5.1&appKey=$APP_KEY&t=$timestamp&sign=$sign" +
            "&api=mtop.relationrecommend.AliExpressRecommend.recommend" +
            "&v=1.0&timeout=10000&type=originaljson&dataType=jsonp"

        val request = Request.Builder()
            .url(apiUrl)
            .post(FormBody.Builder().add("data", data).build())
            .header("Accept", "application/json, text/plain, */*")
            .header("Origin", "https://m.aliexpress.com")
            .header("Referer", productPageUrl)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36")
            .header("Cookie", cookieHeader)
            .build()

        val call = client.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                callback(emptyList(), e.message ?: "تعذر الاتصال بخدمة البحث عن الصور.")
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val body = it.body()?.string().orEmpty()
                    if (!it.isSuccessful) {
                        callback(emptyList(), "HTTP ${it.code()}: تعذر جلب نتائج البحث.")
                        return
                    }
                    try {
                        val root = AliExpressMtopResponseParser.unwrap(body)
                        val products = parseProducts(root)
                        if (products.isNotEmpty()) {
                            callback(products, null)
                        } else {
                            val ret = root.optJSONArray("ret")?.optString(0).orEmpty()
                            callback(
                                emptyList(),
                                ret.ifBlank { "وصل رد AliExpress لكن لم يمكن استخراج بطاقات منتجات منه." }
                            )
                        }
                    } catch (e: Exception) {
                        callback(emptyList(), "تعذر تحليل استجابة AliExpress: ${e.message.orEmpty()}")
                    }
                }
            }
        })
        return call
    }

    private fun parseProducts(root: JSONObject): List<SimilarProductCard> {
        val data = root.optJSONObject("data") ?: root
        val mods = data.optJSONObject("mods") ?: return emptyList()
        val itemList = mods.optJSONObject("itemList") ?: return emptyList()
        val content = itemList.optJSONArray("content") ?: return emptyList()
        val result = ArrayList<SimilarProductCard>()
        for (index in 0 until content.length()) {
            val item = content.optJSONObject(index) ?: continue
            val id = item.optString("productId").ifBlank {
                findValue(item, setOf("productid", "itemid"))
            }
            val image = nestedValue(item, "image", "imgUrl", "imageUrl")
                .ifBlank { findValue(item, setOf("imgurl", "imageurl", "productimage", "mainimage")) }
            if (id.isBlank() || !image.startsWith("http")) continue
            val title = nestedValue(item, "title", "displayTitle", "value")
                .ifBlank { findValue(item, setOf("displaytitle", "producttitle", "subject", "title")) }
                .ifBlank { "AliExpress product $id" }
            val price = nestedValue(item, "prices", "salePrice", "formattedPrice")
                .ifBlank { findValue(item, setOf("formattedprice", "saleprice", "minprice", "displayprice", "price")) }
            val rating = nestedValue(item, "evaluation", "starRating", "value")
                .ifBlank { findValue(item, setOf("starrating", "averagestar", "averagerating", "rating")) }
            val sold = nestedValue(item, "trade", "tradeDesc", "value")
                .ifBlank { findValue(item, setOf("tradedesc", "tradecount", "soldcount", "realtradecount")) }
            val url = findValue(item, setOf("productdetailurl", "producturl", "detailurl", "itemurl"))
                .ifBlank { "https://www.aliexpress.com/item/$id.html" }
            result.add(SimilarProductCard(id, title, image, price, rating, sold, url))
        }
        return result
    }

    private fun nestedValue(root: JSONObject, parent: String, child: String, alternate: String): String {
        val nested = root.optJSONObject(parent)
            ?: return root.optString(parent).takeIf { it.startsWith("http") }.orEmpty()
        return nested.optString(child).ifBlank { nested.optString(alternate) }
    }

    private fun findValue(value: Any?, aliases: Set<String>, depth: Int = 0): String {
        if (value == null || depth > 8) return ""
        if (value is JSONObject) {
            val keys = value.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val child = value.opt(key)
                val normalized = key.lowercase().replace(Regex("[^a-z0-9]"), "")
                if (normalized in aliases && child != null &&
                    child !is JSONObject && child !is JSONArray) {
                    val text = child.toString().trim()
                    if (text.isNotBlank() && text != "null") return text
                }
            }
            val keysAgain = value.keys()
            while (keysAgain.hasNext()) {
                val found = findValue(value.opt(keysAgain.next()), aliases, depth + 1)
                if (found.isNotBlank()) return found
            }
        } else if (value is JSONArray) {
            for (i in 0 until value.length()) {
                val found = findValue(value.opt(i), aliases, depth + 1)
                if (found.isNotBlank()) return found
            }
        }
        return ""
    }

    private fun cookieValue(cookies: String, name: String): String {
        val pattern = Regex("(?:^|;\\s*)" + Regex.escape(name) + "=([^;]*)")
        return pattern.find(cookies)?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun aepValue(value: String, name: String): String {
        val pattern = Regex("(?:^|&)" + Regex.escape(name) + "=([^&]*)")
        return pattern.find(value)?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun xmanValue(value: String, name: String): String {
        val pattern = Regex("(?:^|&)" + Regex.escape(name) + "=([^&]*)")
        return pattern.find(value)?.groupValues?.getOrNull(1).orEmpty()
    }

    private fun decode(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: Exception) {
        value
    }

    private fun md5(value: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}