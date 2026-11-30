(function() {
    // ==========================================
    // 1. تزوير بصمة كروم الحقيقية (Anti-Fingerprinting)
    // ==========================================
    try {
        // إخفاء علامة WebView
        Object.defineProperty(navigator, 'webdriver', { get: () => false });
        
        // محاكاة كائن الكروم
        window.chrome = {
            runtime: {},
            loadTimes: function() {},
            csi: function() {},
            app: {}
        };

        // محاكاة اللغات والإضافات
        Object.defineProperty(navigator, 'languages', { get: () => ['en-US', 'en'] });
        Object.defineProperty(navigator, 'plugins', { get: () => [1, 2, 3, 4, 5] });

        // تزوير WebGL (بصمة كرت الشاشة)
        const getParameter = WebGLRenderingContext.prototype.getParameter;
        WebGLRenderingContext.prototype.getParameter = function(parameter) {
            // UNMASKED_VENDOR_WEBGL
            if (parameter === 37445) return 'Google Inc. (NVIDIA)';
            // UNMASKED_RENDERER_WEBGL
            if (parameter === 37446) return 'ANGLE (NVIDIA, NVIDIA GeForce GTX 1080 Direct3D11 vs_5_0 ps_5_0, D3D11)';
            return getParameter.apply(this, arguments);
        };

        // تزوير Canvas (إضافة ضوضاء بسيطة لعدم التطابق)
        const toDataURL = HTMLCanvasElement.prototype.toDataURL;
        HTMLCanvasElement.prototype.toDataURL = function() {
            const result = toDataURL.apply(this, arguments);
            return result + 'a'; // تغيير بسيط في البصمة
        };
    } catch (e) {
        console.log("Fingerprint bypass error:", e);
    }

    // ==========================================
    // 2. كود جلب المنتجات
    // ==========================================
    function md5(e) {
        function t(e, t) { return e << t | e >>> 32 - t; }
        function r(e, t) {
            var r, o, a, n, i;
            return a = 2147483648 & e, n = 2147483648 & t, i = (1073741823 & e) + (1073741823 & t),
            (r = 1073741824 & e) & (o = 1073741824 & t) ? 2147483648 ^ i ^ a ^ n : r | o ? 1073741824 & i ? 3221225472 ^ i ^ a ^ n : 1073741824 ^ i ^ a ^ n : i ^ a ^ n;
        }
        function o(e, o, a, n, i, c, s) { return e = r(e, r(r(function(e, t, r) { return e & t | ~e & r; }(o, a, n), i), s)), r(t(e, c), o); }
        function a(e, o, a, n, i, c, s) { return e = r(e, r(r(function(e, t, r) { return e & r | t & ~r; }(o, a, n), i), s)), r(t(e, c), o); }
        function n(e, o, a, n, i, c, s) { return e = r(e, r(r(function(e, t, r) { return e ^ t ^ r; }(o, a, n), i), s)), r(t(e, c), o); }
        function i(e, o, a, n, i, c, s) { return e = r(e, r(r(function(e, t, r) { return t ^ (e | ~r); }(o, a, n), i), s)), r(t(e, c), o); }
        function c(e) { var t, r = "", o = ""; for (t = 0; 3 >= t; t++) r += (o = "0" + (e >>> 8 * t & 255).toString(16)).substr(o.length - 2, 2); return r; }
        var s, p, u, d, m, l, f, g, h, y;
        for (y = function(e) {
            for (var t, r = e.length, o = r + 8, a = 16 * ((o - o % 64) / 64 + 1), n = new Array(a - 1), i = 0, c = 0; r > c;)
                i = c % 4 * 8, n[t = (c - c % 4) / 4] = n[t] | e.charCodeAt(c) << i, c++;
            return i = c % 4 * 8, n[t = (c - c % 4) / 4] = n[t] | 128 << i, n[a - 2] = r << 3, n[a - 1] = r >>> 29, n;
        }(e = function(e) {
            e = e.replace(/\r\n/g, "\n");
            for (var t = "", r = 0; r < e.length; r++) {
                var o = e.charCodeAt(r);
                128 > o ? t += String.fromCharCode(o) : o > 127 && 2048 > o ? (t += String.fromCharCode(o >> 6 | 192), t += String.fromCharCode(63 & o | 128)) : (t += String.fromCharCode(o >> 12 | 224), t += String.fromCharCode(o >> 6 & 63 | 128), t += String.fromCharCode(63 & o | 128));
            }
            return t;
        }(e)), l = 1732584193, f = 4023233417, g = 2562383102, h = 271733878, s = 0; s < y.length; s += 16)
            p = l, u = f, d = g, m = h, l = o(l, f, g, h, y[s + 0], 7, 3614090360), h = o(h, l, f, g, y[s + 1], 12, 3905402710), g = o(g, h, l, f, y[s + 2], 17, 606105819), f = o(f, g, h, l, y[s + 3], 22, 3250441966), l = o(l, f, g, h, y[s + 4], 7, 4118548399), h = o(h, l, f, g, y[s + 5], 12, 1200080426), g = o(g, h, l, f, y[s + 6], 17, 2821735955), f = o(f, g, h, l, y[s + 7], 22, 4249261313), l = o(l, f, g, h, y[s + 8], 7, 1770035416), h = o(h, l, f, g, y[s + 9], 12, 2336552879), g = o(g, h, l, f, y[s + 10], 17, 4294925233), f = o(f, g, h, l, y[s + 11], 22, 2304563134), l = o(l, f, g, h, y[s + 12], 7, 1804603682), h = o(h, l, f, g, y[s + 13], 12, 4254626195), g = o(g, h, l, f, y[s + 14], 17, 2792965006), l = a(l, f = o(f, g, h, l, y[s + 15], 22, 1236535329), g, h, y[s + 1], 5, 4129170786), h = a(h, l, f, g, y[s + 6], 9, 3225465664), g = a(g, h, l, f, y[s + 11], 14, 643717713), f = a(f, g, h, l, y[s + 0], 20, 3921069994), l = a(l, f, g, h, y[s + 5], 5, 3593408605), h = a(h, l, f, g, y[s + 10], 9, 38016083), g = a(g, h, l, f, y[s + 15], 14, 3634488961), f = a(f, g, h, l, y[s + 4], 20, 3889429448), l = a(l, f, g, h, y[s + 9], 5, 568446438), h = a(h, l, f, g, y[s + 14], 9, 3275163606), g = a(g, h, l, f, y[s + 3], 14, 4107603335), f = a(f, g, h, l, y[s + 8], 20, 1163531501), l = a(l, f, g, h, y[s + 13], 5, 2850285829), h = a(h, l, f, g, y[s + 2], 9, 4243563512), g = a(g, h, l, f, y[s + 7], 14, 1735328473), l = n(l, f = a(f, g, h, l, y[s + 12], 20, 2368359562), g, h, y[s + 5], 4, 4294588738), h = n(h, l, f, g, y[s + 8], 11, 2272392833), g = n(g, h, l, f, y[s + 11], 16, 1839030562), f = n(f, g, h, l, y[s + 14], 23, 4259657740), l = n(l, f, g, h, y[s + 1], 4, 2763975236), h = n(h, l, f, g, y[s + 4], 11, 1272893353), g = n(g, h, l, f, y[s + 7], 16, 4139469664), f = n(f, g, h, l, y[s + 10], 23, 3200236656), l = n(l, f, g, h, y[s + 13], 4, 681279174), h = n(h, l, f, g, y[s + 0], 11, 3936430074), g = n(g, h, l, f, y[s + 3], 16, 3572445317), f = n(f, g, h, l, y[s + 6], 23, 76029189), l = n(l, f, g, h, y[s + 9], 4, 3654602809), h = n(h, l, f, g, y[s + 12], 11, 3873151461), g = n(g, h, l, f, y[s + 15], 16, 530742520), l = i(l, f = n(f, g, h, l, y[s + 2], 23, 3299628645), g, h, y[s + 0], 6, 4096336452), h = i(h, l, f, g, y[s + 7], 10, 1126891415), g = i(g, h, l, f, y[s + 14], 15, 2878612391), f = i(f, g, h, l, y[s + 5], 21, 4237533241), l = i(l, f, g, h, y[s + 12], 6, 1700485571), h = i(h, l, f, g, y[s + 3], 10, 2399980690), g = i(g, h, l, f, y[s + 10], 15, 4293915773), f = i(f, g, h, l, y[s + 1], 21, 2240044497), l = i(l, f, g, h, y[s + 8], 6, 1873313359), h = i(h, l, f, g, y[s + 15], 10, 4264355552), g = i(g, h, l, f, y[s + 6], 15, 2734768916), f = i(f, g, h, l, y[s + 13], 21, 1309151649), l = i(l, f, g, h, y[s + 4], 6, 4149444226), h = i(h, l, f, g, y[s + 11], 10, 3174756917), g = i(g, h, l, f, y[s + 2], 15, 718787259), f = i(f, g, h, l, y[s + 9], 21, 3951481745), l = r(l, p), f = r(f, u), g = r(g, d), h = r(h, m);
        return (c(l) + c(f) + c(g) + c(h)).toLowerCase();
    }

    async function fetchSimilarProducts() {
        try {
            const urlMatch = window.location.href.match(/(?:item\/|i\/)(\d+)\.html?/);
            if (!urlMatch) return; 
            
            const productId = urlMatch[1];
            const domain = window.location.href.includes('aliexpress.ru') ? 'ru' : (window.location.href.includes('aliexpress.us') ? 'us' : 'com');

            const token = document.cookie?.split("_m_h5_tk=")[1]?.split("_")[0];
            if (!token) {
                if (window.AndroidBridge) window.AndroidBridge.onError("لم يتم العثور على Token. يرجى تسجيل الدخول أولاً.");
                return;
            }

            const cna = document.cookie?.split("cna=")[1]?.split(";")[0];
            const xman = decodeURIComponent(document.cookie?.split("xman_us_f=")[1]?.split(";")[0] || '');
            const acsRt = xman?.split("acs_rt=")[1];
            const locale = xman?.split("x_locale=")[1]?.split("&")[0] ?? (domain === 'ru' ? "ru_RU" : "en_US");
            const aep = document.cookie?.split("aep_usuc_f=")[1]?.split(";")[0] || '';
            const currency = aep?.split("c_tp=")[1]?.split("&")[0] ?? (domain === 'ru' ? "RUB" : "USD");
            const region = aep?.split("region=")[1]?.split("&")[0] ?? (domain === 'ru' ? "RU" : "US");
            const pageId = document.querySelector("a[st_page_id]")?.getAttribute("st_page_id") ?? "fzbibbqcaqusrdsw19535be6a08245a2f104889c2f";

            const getImage = (dom) => {
                if (dom === "ru") return document.querySelector('meta[property="og:image"]')?.content + "_";
                const img = document.querySelector('div[class^="image-view--previewWrap"] img[src^="https://ae-pic-"]');
                if (img) return img.src;
                const video = document.querySelector('div[class^="image-view--previewWrap"] video[poster^="https://ae-pic-"]');
                if (video) return video.poster;
                return document.querySelector('meta[property="og:image"]')?.content;
            };

            const y = {
                DEBUG_: false, buyerAliId: "", clientType: "pc", cookieId: cna, currency: currency,
                image: getImage(domain)?.split("_")[0], isNewImageSearch: true, lang: locale, locale: locale,
                osf: "detail_bigimg", page: 1, pageSize: 20, platform: "pc", productId: productId,
                recommendInfo: JSON.stringify({ cna: cna, foreverRandomToken: acsRt, pageId: pageId }),
                searchBizScene: "imageSearch", selectedStyleTab: 0, shipToCountry: region, shpt_co: region,
                sortOrder: "default", sortType: "default", sversion: 10000, visitorId: cna,
                "x-appKey": 24815441,
                "x-reqbiz-ext": "affi_params%3D%2Cae_u_p_s%3D2%2Cglobal_abtest%3D%257B%2522global_union_ab_exp_4%2522%253A%25220%2522%252C%2522st_SE_1736852788277%2522%253A%2522stg_4159%2522%257D",
                _city: "", _currency: currency, _state: ""
            };

            const dataString = JSON.stringify({ appId: "19587", params: JSON.stringify(y) });
            const timestamp = Date.now();
            const sign = md5(`${token}&${timestamp}&24815441&${dataString}`).toLowerCase();

            const apiDomain = domain === "ru" ? "com" : domain;
            const apiName = "mtop.relationrecommend.AliExpressRecommend.recommend";
            const apiUrl = `https://recom-acs.aliexpress.${apiDomain}/h5/${apiName.toLowerCase()}/1.0/?jsv=2.5.1&appKey=24815441&t=${timestamp}&sign=${sign}&api=${apiName}&v=1.0&timeout=10000&type=originaljson&dataType=jsonp`;

            const response = await fetch(apiUrl, {
                method: "POST",
                headers: { "Content-Type": "application/x-www-form-urlencoded" },
                body: "data=" + encodeURIComponent(dataString),
                credentials: "include"
            });

            const json = await response.json();
            const items = json?.data?.mods?.itemList?.content ?? [];

            if (items.length === 0) {
                if (window.AndroidBridge) window.AndroidBridge.onError("لم يتم العثور على منتجات مطابقة.");
                return;
            }

            const findValues = (root, aliases, depth = 0, out = []) => {
                if (!root || typeof root !== "object" || depth > 7) return out;
                Object.keys(root).forEach(key => {
                    const value = root[key];
                    const normalized = key.toLowerCase().replace(/[^a-z0-9]/g, "");
                    if (aliases.includes(normalized) && value !== null && value !== undefined && value !== "") out.push(value);
                    if (value && typeof value === "object") findValues(value, aliases, depth + 1, out);
                });
                return out;
            };
            const parseCount = value => {
                if (typeof value === "number" && Number.isFinite(value)) return Math.max(0, Math.floor(value));
                const match = String(value || "").replace(/,/g, "").match(/(\d+(?:\.\d+)?)\s*([kKmM])?/);
                if (!match) return 0;
                const amount = parseFloat(match[1]) * (match[2] ? (match[2].toLowerCase() === "m" ? 1000000 : 1000) : 1);
                return Number.isFinite(amount) ? Math.max(0, Math.floor(amount)) : 0;
            };
            const scalarValues = (value, out = [], depth = 0) => {
                if (value === null || value === undefined || depth > 6) return out;
                if (typeof value === "object") Object.keys(value).forEach(k => scalarValues(value[k], out, depth + 1));
                else if (typeof value === "string" || typeof value === "number") out.push(value);
                return out;
            };
            const parseRating = value => {
                for (const raw of scalarValues(value)) {
                    const match = String(raw).trim().replace(",", ".").match(/^([0-5](?:\.\d+)?)(?:\s*\/\s*5)?$/);
                    if (match) { const n = parseFloat(match[1]); if (n > 0 && n <= 5) return n; }
                }
                return 0;
            };
            const mapped = items.map(p => {
                const ratingCandidates = [p.evaluation, ...findValues(p, ["starrating", "averagestar", "averagerating", "productrating", "rating", "ratingvalue", "reviewrating", "avgscore"])];
                const soldCandidates = [p.trade, ...findValues(p, ["realtradecount", "tradecount", "soldcount", "orderscount", "ordercount", "tradedesc", "soldtext", "salescount", "soldnum", "salesvolume", "tradecountdisplay", "soldcountdisplay", "ordercnt", "orders"])];
                const rating = ratingCandidates.reduce((found, v) => found || parseRating(v), 0);
                const sold = soldCandidates.reduce((found, v) => {
                    if (found) return found;
                    for (const raw of scalarValues(v)) { const n = parseCount(raw); if (n > 0) return n; }
                    return 0;
                }, 0);
                const flags = findValues(p, ["isfreeshipping", "freeshipping", "isfree"]);
                const fees = findValues(p, ["shippingfee", "freight", "deliveryfee", "postagefee"]);
                let freeShipping = flags.some(v => v === true || v === 1 || String(v).toLowerCase() === "true") ||
                    fees.some(v => (typeof v === "number" && v === 0) || (typeof v === "string" && /^\s*(?:0+(?:[.,]0+)?|free|gratuit|gratis)\s*$/i.test(v)));
                if (!freeShipping) {
                    let raw = ""; try { raw = JSON.stringify(p).toLowerCase(); } catch (e) {}
                    freeShipping = ["free shipping", "free delivery", "livraison gratuite", "livraison offerte", "envío gratis", "envio gratis", "شحن مجاني", "توصيل مجاني", "免邮", "包邮"].some(t => raw.includes(t));
                }
                return {
                    id: p.productId || "",
                    title: p.title?.displayTitle || "",
                    price: p.prices?.salePrice?.formattedPrice || "",
                    image: (p.image?.imgUrl || "").replace(/^\/\//, 'https://'),
                    rating: rating,
                    sold: sold,
                    isFreeShipping: freeShipping
                };
            });

            if (window.AndroidBridge) window.AndroidBridge.onProductsFetched(JSON.stringify(mapped));

        } catch (error) {
            if (window.AndroidBridge) window.AndroidBridge.onError("خطأ برمجي: " + error.message);
        }
    }

    setTimeout(fetchSimilarProducts, 4000);
})();
