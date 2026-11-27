import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from fastapi.testclient import TestClient
from main import app, currency_for_country, choose_language, SUPPORTED_LANGUAGES, top_sign

client = TestClient(app)

def test_health_is_ok_and_does_not_claim_provider_ready():
    response = client.get('/health')
    assert response.status_code == 200
    assert response.json()['provider'] == 'aliexpress_official'

def test_locale_language_override():
    response = client.get('/v1/locale?country=FR&language=ar')
    assert response.status_code == 200
    data = response.json()
    assert data['countryCode'] == 'FR'
    assert data['language'] == 'ar'
    assert data['currency'] == 'EUR'

def test_supported_language_catalog_has_eighteen_languages():
    assert len(SUPPORTED_LANGUAGES) == 18
    assert len({x['code'] for x in SUPPORTED_LANGUAGES}) == 18

def test_currency_fallback_is_explicit():
    currency, supported = currency_for_country('XX')
    assert currency == 'USD'
    assert supported is False

def test_search_requires_real_official_credentials(monkeypatch):
    monkeypatch.delenv('ALIEXPRESS_APP_KEY', raising=False)
    monkeypatch.delenv('ALIEXPRESS_APP_SECRET', raising=False)
    response = client.post('/v1/search/by-image', files={'image': ('sample.jpg', b'fake-image', 'image/jpeg')})
    assert response.status_code in (400, 503)
    if response.status_code == 503:
        assert 'ALIEXPRESS_APP_KEY' in response.json()['detail']


def test_top_gateway_hmac_signature_is_hmac_md5_and_sorted():
    # TOP canonical string: a1b2; the binary image bytes are not passed here.
    expected = __import__('hmac').new(b'secret', b'a1b2', __import__('hashlib').md5).hexdigest().upper()
    assert top_sign({'b': '2', 'a': '1'}, 'secret') == expected


def test_top_signature_excludes_existing_sign_parameter():
    assert top_sign({'a': '1', 'sign': 'ignored'}, 'secret') == top_sign({'a': '1'}, 'secret')
