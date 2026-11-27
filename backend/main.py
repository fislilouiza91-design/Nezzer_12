from __future__ import annotations

import hashlib
import hmac
import os
from datetime import datetime, timezone, timedelta
from typing import Any
from urllib.parse import urlencode

import requests
from babel.numbers import get_territory_currencies
from PIL import Image
from fastapi import FastAPI, File, Form, HTTPException, Request, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse

APP_VERSION = "1.0.0"
MAX_IMAGE_BYTES = 12 * 1024 * 1024
ALIEXPRESS_MAX_IMAGE_BYTES = 100 * 1024
SUPPORTED_CURRENCIES = {"USD", "GBP", "CAD", "EUR", "UAH", "MXN", "TRY", "RUB", "BRL", "AUD", "INR", "JPY", "IDR", "SEK", "KRW"}
SUPPORTED_API_LANGUAGES = {"en", "ru", "pt", "es", "fr", "id", "it", "th", "ja", "ar", "vi", "tr", "de", "he", "ko", "nl", "pl", "mx", "cl", "iw", "in"}
SUPPORTED_LANGUAGES = [
    {"code": "ar", "name": "العربية"}, {"code": "en", "name": "English"},
    {"code": "fr", "name": "Français"}, {"code": "de", "name": "Deutsch"},
    {"code": "es", "name": "Español"}, {"code": "pt", "name": "Português"},
    {"code": "it", "name": "Italiano"}, {"code": "nl", "name": "Nederlands"},
    {"code": "ru", "name": "Русский"}, {"code": "tr", "name": "Türkçe"},
    {"code": "he", "name": "עברית"}, {"code": "pl", "name": "Polski"},
    {"code": "ja", "name": "日本語"}, {"code": "ko", "name": "한국어"},
    {"code": "th", "name": "ไทย"}, {"code": "vi", "name": "Tiếng Việt"},
    {"code": "id", "name": "Bahasa Indonesia"}, {"code": "uk", "name": "Українська"},
]
LANGUAGE_BY_COUNTRY = {
    "DZ": "ar", "SA": "ar", "AE": "ar", "EG": "ar", "MA": "ar", "TN": "ar", "IQ": "ar", "JO": "ar",
    "FR": "fr", "BE": "fr", "CH": "fr", "DE": "de", "AT": "de", "ES": "es", "MX": "es", "AR": "es",
    "BR": "pt", "PT": "pt", "IT": "it", "NL": "nl", "RU": "ru", "TR": "tr", "IL": "he", "PL": "pl",
    "JP": "ja", "KR": "ko", "TH": "th", "VN": "vi", "ID": "id", "UA": "uk",
}

app = FastAPI(title="AliExpress Visual Search Bridge", version=APP_VERSION)
app.add_middleware(CORSMiddleware, allow_origins=["*"], allow_methods=["GET", "POST"], allow_headers=["*"])


def client_ip(request: Request) -> str | None:
    # Trust forwarded headers only when explicitly enabled behind a trusted reverse proxy.
    if os.getenv("TRUST_PROXY_HEADERS", "false").lower() == "true":
        forwarded = request.headers.get("x-forwarded-for", "").split(",")[0].strip()
        if forwarded:
            return forwarded
    return request.client.host if request.client else None


def detect_country(ip: str | None) -> tuple[str, str]:
    if not ip or ip in {"127.0.0.1", "::1", "localhost", "testclient"}:
        code = os.getenv("DEFAULT_COUNTRY", "US").upper()
        return code, code
    try:
        response = requests.get(f"https://ipwho.is/{ip}", timeout=3)
        response.raise_for_status()
        data = response.json()
        if data.get("success") and data.get("country_code"):
            return data["country_code"].upper(), data.get("country") or data["country_code"]
    except requests.RequestException:
        pass
    fallback = os.getenv("DEFAULT_COUNTRY", "US").upper()
    return fallback, fallback


def currency_for_country(country: str) -> tuple[str, bool]:
    try:
        codes = get_territory_currencies(country.upper(), tender=True)
        if codes:
            return codes[0], True
    except Exception:
        pass
    return "USD", False


def choose_language(request: Request, country: str, requested: str | None) -> str:
    valid = {item["code"] for item in SUPPORTED_LANGUAGES}
    if requested and requested.lower() in valid:
        return requested.lower()
    accept = request.headers.get("accept-language", "")
    for part in accept.split(","):
        code = part.split(";")[0].strip().replace("_", "-").split("-")[0].lower()
        if code in valid:
            return code
    return LANGUAGE_BY_COUNTRY.get(country.upper(), "en")


def make_locale(request: Request, language: str | None = None, country: str | None = None) -> dict[str, Any]:
    detected_code, detected_name = detect_country(client_ip(request))
    code = (country or detected_code).upper()
    currency, currency_supported = currency_for_country(code)
    lang = choose_language(request, code, language)
    api_currency = currency if currency in SUPPORTED_CURRENCIES else "USD"
    api_language = lang if lang in SUPPORTED_API_LANGUAGES else ("ru" if lang == "uk" else "en")
    return {
        "countryCode": code,
        "countryName": detected_name if code == detected_code else code,
        "currency": currency,
        "apiCurrency": api_currency,
        "currencySupported": currency in SUPPORTED_CURRENCIES,
        "apiLanguage": api_language,
        "language": lang,
        "supportedCurrency": currency_supported,
        "languages": SUPPORTED_LANGUAGES,
    }


def top_sign(params: dict[str, str], secret: str) -> str:
    """Generate the TOP gateway signature for sign_method=hmac (HMAC-MD5).

    The binary image_file_bytes part is deliberately excluded from the signed
    parameter map, as required by the official TOP signing specification.
    """
    canonical = "".join(f"{key}{params[key]}" for key in sorted(params) if key != "sign")
    digest = hmac.new(secret.encode("utf-8"), canonical.encode("utf-8"), hashlib.md5)
    return digest.hexdigest().upper()


def compress_for_aliexpress(raw: bytes) -> bytes:
    """AliExpress image-search docs cap image_file_bytes at 100 KB."""
    import io
    from PIL import ImageOps
    with Image.open(io.BytesIO(raw)) as source:
        image = ImageOps.exif_transpose(source).convert("RGB")
        image.thumbnail((1200, 1200))
        for dimension_scale in (1.0, 0.85, 0.7, 0.55, 0.4):
            candidate = image.copy()
            if dimension_scale != 1.0:
                size = (max(1, int(candidate.width * dimension_scale)), max(1, int(candidate.height * dimension_scale)))
                candidate = candidate.resize(size, Image.Resampling.LANCZOS)
            for quality in (85, 75, 65, 55, 45, 35):
                buffer = io.BytesIO()
                candidate.save(buffer, format="JPEG", quality=quality, optimize=True)
                value = buffer.getvalue()
                if len(value) <= ALIEXPRESS_MAX_IMAGE_BYTES:
                    return value
    raise ValueError("Image could not be compressed below AliExpress 100 KB limit")


def parse_products(payload: dict[str, Any]) -> list[dict[str, Any]]:
    # AliExpress affiliate response wrappers can vary between gateway versions.
    node: Any = payload
    for key in ("aliexpress_affiliate_image_search_response", "result", "products"):
        if isinstance(node, dict) and key in node:
            node = node[key]
    if isinstance(node, dict):
        for key in ("products", "product", "product_list", "items"):
            if key in node:
                node = node[key]
                break
    if isinstance(node, dict):
        node = [node]
    if not isinstance(node, list):
        return []
    out = []
    for item in node:
        if not isinstance(item, dict):
            continue
        out.append({
            "title": item.get("product_title") or item.get("title") or item.get("subject") or "AliExpress product",
            "imageUrl": item.get("product_main_image_url") or item.get("image_url") or item.get("img_url"),
            "productUrl": item.get("promotion_link") or item.get("product_detail_url") or item.get("product_url"),
            "price": item.get("target_sale_price") or item.get("sale_price") or item.get("app_sale_price"),
            "currency": item.get("target_sale_price_currency") or item.get("currency"),
            "salePrice": item.get("target_sale_price") or item.get("app_sale_price"),
            "originalPrice": item.get("target_original_price") or item.get("original_price"),
        })
    return [p for p in out if p.get("imageUrl") or p.get("productUrl")]


@app.get("/health")
def health():
    configured = bool(os.getenv("ALIEXPRESS_APP_KEY") and os.getenv("ALIEXPRESS_APP_SECRET") and os.getenv("ALIEXPRESS_APP_SIGNATURE"))
    return {"status": "ok", "version": APP_VERSION, "provider": "aliexpress_official", "providerConfigured": configured}


@app.get("/v1/locale")
def locale(request: Request, language: str | None = None, country: str | None = None):
    return make_locale(request, language, country)


@app.post("/v1/search/by-image")
async def search_by_image(
    request: Request,
    image: UploadFile = File(...),
    language: str | None = Form(default=None),
    country: str | None = Form(default=None),
):
    raw = await image.read(MAX_IMAGE_BYTES + 1)
    if not raw or len(raw) > MAX_IMAGE_BYTES:
        raise HTTPException(413, "Image must be between 1 byte and 12 MB")
    if not (image.content_type or "").startswith("image/"):
        raise HTTPException(415, "Upload must be an image")

    app_key = os.getenv("ALIEXPRESS_APP_KEY")
    app_secret = os.getenv("ALIEXPRESS_APP_SECRET")
    app_signature = os.getenv("ALIEXPRESS_APP_SIGNATURE")
    if not app_key or not app_secret or not app_signature:
        raise HTTPException(
            503,
            "Official AliExpress image search is not configured. Set ALIEXPRESS_APP_KEY, ALIEXPRESS_APP_SECRET and ALIEXPRESS_APP_SIGNATURE on the backend. No local catalog or fake results are used.",
        )

    loc = make_locale(request, language, country)
    try:
        raw = compress_for_aliexpress(raw)
    except Exception as exc:
        raise HTTPException(400, f"Image processing failed: {exc}") from exc

    now = datetime.now(timezone(timedelta(hours=8))).strftime("%Y-%m-%d %H:%M:%S")
    params = {
        "app_key": app_key,
        "format": "json",
        "method": "aliexpress.affiliate.image.search",
        "sign_method": "hmac",
        "timestamp": now,
        "v": "2.0",
        "fields": "product_title,product_main_image_url,product_detail_url,target_sale_price,target_sale_price_currency,target_original_price,promotion_link",
        "product_cnt": os.getenv("ALIEXPRESS_PRODUCT_COUNT", "50"),
        "shpt_to": loc["countryCode"],
        "target_currency": loc["apiCurrency"],
        "target_language": loc["apiLanguage"],
        "sort": "SALE_PRICE_ASC",
    }
    params["app_signature"] = app_signature
    params["sign"] = top_sign(params, app_secret)

    endpoint = os.getenv("ALIEXPRESS_GATEWAY_URL", "https://eco.taobao.com/router/rest")
    try:
        response = requests.post(
            endpoint,
            data=params,
            files={"image_file_bytes": ("query-image.jpg", raw, "image/jpeg")},
            timeout=90,
        )
        response.raise_for_status()
        payload = response.json()
    except requests.RequestException as exc:
        raise HTTPException(502, f"AliExpress gateway request failed: {exc.__class__.__name__}") from exc
    except ValueError as exc:
        raise HTTPException(502, "AliExpress returned a non-JSON response") from exc

    if isinstance(payload, dict) and any("error_response" in key for key in payload):
        raise HTTPException(502, {"provider": "aliexpress", "details": payload})
    products = parse_products(payload if isinstance(payload, dict) else {})
    return {"products": products, "locale": loc, "provider": "aliexpress_official", "rawCount": len(products)}


@app.exception_handler(HTTPException)
async def http_error(request: Request, exc: HTTPException):
    return JSONResponse(status_code=exc.status_code, content={"detail": exc.detail})
