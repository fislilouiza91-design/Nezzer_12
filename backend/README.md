# Backend bridge

FastAPI bridge for the official AliExpress affiliate image-search gateway. It does not scrape AliExpress pages and does not search a local product catalog.

## Run locally

```bash
python -m venv .venv
source .venv/bin/activate  # Windows: .venv\Scripts\activate
pip install -r requirements.txt
uvicorn main:app --host 0.0.0.0 --port 8000
```

## Required official API configuration

Set all three on the server (never put secrets in the Android app or GitHub source):

```bash
export ALIEXPRESS_APP_KEY="your-issued-app-key"
export ALIEXPRESS_APP_SECRET="your-issued-app-secret"
export ALIEXPRESS_APP_SIGNATURE="your-app-signature"
```

Optional settings: `ALIEXPRESS_GATEWAY_URL` (defaults to `https://eco.taobao.com/router/rest`), `ALIEXPRESS_PRODUCT_COUNT` (defaults to 50), `DEFAULT_COUNTRY` (defaults to US), and `TRUST_PROXY_HEADERS=true` only when deployed behind a reverse proxy whose forwarded headers you control.

The API documentation labels the image-search method as not requiring end-user authorization, but the gateway still requires an application key, secret-based TOP request signature, and the image-search app_signature. This implementation uses the official TOP `sign_method=hmac` convention (HMAC-MD5), sorts request parameter names in ASCII order, concatenates key/value pairs, excludes the `sign` field and binary image part, and keeps the App Secret on the backend. It does not reuse private credentials or signatures from the AliExpress consumer app. The official affiliate image-search documentation caps the uploaded image at 100 KB; the backend resizes and JPEG-compresses uploads to fit that limit. This backend returns HTTP 503 when those server-side credentials are absent; it never fabricates results or silently searches a local catalog.

## IP country and locale

The first request attempts IP geolocation using ipwho.is. For localhost or lookup failures, `DEFAULT_COUNTRY` is used. The local currency is selected from the territory's current tender currencies using Babel. The documented AliExpress image-search currency list is limited to USD, GBP, CAD, EUR, UAH, MXN, TRY, RUB, BRL, AUD, INR, JPY, IDR, SEK and KRW. If a country uses another currency, the backend sends USD to AliExpress and exposes `currencySupported=false`; it does not invent a converted price. The API language list also omits Ukrainian, so the product search falls back to Russian for Ukrainian UI while the app interface remains Ukrainian. Language selection order: explicit supported language, browser/app `Accept-Language`, country default, then English.

For production, review the geolocation provider's current terms, rate limits and privacy policy, or replace `detect_country()` with a licensed GeoIP database. Do not enable `TRUST_PROXY_HEADERS` unless the reverse proxy strips untrusted client-supplied forwarding headers.
