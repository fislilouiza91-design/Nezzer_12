package com.example.visualsearch.ui

private val translations = mapOf(
    "en" to listOf("Visual search", "Choose an image", "Search AliExpress", "Searching…", "Results", "No matching products found.", "Country", "Language", "Currency", "Change settings", "Could not load settings"),
    "ar" to listOf("البحث بالصور", "اختر صورة", "ابحث في AliExpress", "جارٍ البحث…", "النتائج", "لم يتم العثور على منتجات مطابقة.", "البلد", "اللغة", "العملة", "تغيير الإعدادات", "تعذر تحميل الإعدادات"),
    "fr" to listOf("Recherche visuelle", "Choisir une image", "Rechercher sur AliExpress", "Recherche…", "Résultats", "Aucun produit similaire trouvé.", "Pays", "Langue", "Devise", "Modifier les paramètres", "Impossible de charger les paramètres"),
    "de" to listOf("Visuelle Suche", "Bild auswählen", "Auf AliExpress suchen", "Suche…", "Ergebnisse", "Keine ähnlichen Produkte gefunden.", "Land", "Sprache", "Währung", "Einstellungen ändern", "Einstellungen konnten nicht geladen werden"),
    "es" to listOf("Búsqueda visual", "Elegir imagen", "Buscar en AliExpress", "Buscando…", "Resultados", "No se encontraron productos similares.", "País", "Idioma", "Moneda", "Cambiar ajustes", "No se pudo cargar la configuración"),
    "pt" to listOf("Pesquisa visual", "Escolher imagem", "Pesquisar no AliExpress", "Pesquisando…", "Resultados", "Nenhum produto semelhante encontrado.", "País", "Idioma", "Moeda", "Alterar configurações", "Não foi possível carregar as configurações"),
    "it" to listOf("Ricerca visiva", "Scegli un'immagine", "Cerca su AliExpress", "Ricerca…", "Risultati", "Nessun prodotto simile trovato.", "Paese", "Lingua", "Valuta", "Modifica impostazioni", "Impossibile caricare le impostazioni"),
    "nl" to listOf("Visueel zoeken", "Afbeelding kiezen", "Zoeken op AliExpress", "Zoeken…", "Resultaten", "Geen vergelijkbare producten gevonden.", "Land", "Taal", "Valuta", "Instellingen wijzigen", "Instellingen laden mislukt"),
    "ru" to listOf("Поиск по фото", "Выбрать изображение", "Искать на AliExpress", "Поиск…", "Результаты", "Похожие товары не найдены.", "Страна", "Язык", "Валюта", "Изменить настройки", "Не удалось загрузить настройки"),
    "tr" to listOf("Görsel arama", "Resim seç", "AliExpress'te ara", "Aranıyor…", "Sonuçlar", "Benzer ürün bulunamadı.", "Ülke", "Dil", "Para birimi", "Ayarları değiştir", "Ayarlar yüklenemedi"),
    "he" to listOf("חיפוש חזותי", "בחירת תמונה", "חיפוש ב-AliExpress", "מחפש…", "תוצאות", "לא נמצאו מוצרים דומים.", "מדינה", "שפה", "מטבע", "שינוי הגדרות", "טעינת ההגדרות נכשלה"),
    "pl" to listOf("Wyszukiwanie obrazem", "Wybierz obraz", "Szukaj w AliExpress", "Wyszukiwanie…", "Wyniki", "Nie znaleziono podobnych produktów.", "Kraj", "Język", "Waluta", "Zmień ustawienia", "Nie udało się wczytać ustawień"),
    "ja" to listOf("画像検索", "画像を選択", "AliExpressで検索", "検索中…", "検索結果", "類似商品が見つかりません。", "国", "言語", "通貨", "設定を変更", "設定を読み込めません"),
    "ko" to listOf("이미지 검색", "이미지 선택", "AliExpress에서 검색", "검색 중…", "결과", "비슷한 상품을 찾지 못했습니다.", "국가", "언어", "통화", "설정 변경", "설정을 불러오지 못했습니다"),
    "th" to listOf("ค้นหาด้วยภาพ", "เลือกรูปภาพ", "ค้นหาใน AliExpress", "กำลังค้นหา…", "ผลลัพธ์", "ไม่พบสินค้าที่คล้ายกัน", "ประเทศ", "ภาษา", "สกุลเงิน", "เปลี่ยนการตั้งค่า", "โหลดการตั้งค่าไม่สำเร็จ"),
    "vi" to listOf("Tìm kiếm bằng hình ảnh", "Chọn ảnh", "Tìm trên AliExpress", "Đang tìm…", "Kết quả", "Không tìm thấy sản phẩm tương tự.", "Quốc gia", "Ngôn ngữ", "Tiền tệ", "Đổi cài đặt", "Không thể tải cài đặt"),
    "id" to listOf("Pencarian visual", "Pilih gambar", "Cari di AliExpress", "Mencari…", "Hasil", "Produk serupa tidak ditemukan.", "Negara", "Bahasa", "Mata uang", "Ubah pengaturan", "Pengaturan gagal dimuat"),
    "uk" to listOf("Пошук за зображенням", "Вибрати зображення", "Шукати на AliExpress", "Пошук…", "Результати", "Схожих товарів не знайдено.", "Країна", "Мова", "Валюта", "Змінити налаштування", "Не вдалося завантажити налаштування")
)

private val extraTranslations = mapOf(
    "en" to listOf("Open product", "OK", "Enter 2-letter country code (e.g. DZ, FR, US)"),
    "ar" to listOf("فتح المنتج", "حسناً", "أدخل رمز البلد من حرفين (مثل DZ أو FR أو US)"),
    "fr" to listOf("Ouvrir le produit", "OK", "Saisissez le code pays à 2 lettres (ex. DZ, FR, US)"),
    "de" to listOf("Produkt öffnen", "OK", "Ländercode mit 2 Buchstaben eingeben (z. B. DZ, FR, US)"),
    "es" to listOf("Abrir producto", "Aceptar", "Introduce el código de país de 2 letras (p. ej. DZ, FR, US)"),
    "pt" to listOf("Abrir produto", "OK", "Insira o código do país com 2 letras (ex. DZ, FR, US)"),
    "it" to listOf("Apri prodotto", "OK", "Inserisci il codice paese di 2 lettere (es. DZ, FR, US)"),
    "nl" to listOf("Product openen", "OK", "Voer de landcode van 2 letters in (bijv. DZ, FR, US)"),
    "ru" to listOf("Открыть товар", "ОК", "Введите код страны из 2 букв (например, DZ, FR, US)"),
    "tr" to listOf("Ürünü aç", "Tamam", "2 harfli ülke kodunu girin (örn. DZ, FR, US)"),
    "he" to listOf("פתיחת מוצר", "אישור", "יש להזין קוד מדינה בן שתי אותיות (למשל DZ, FR, US)"),
    "pl" to listOf("Otwórz produkt", "OK", "Wpisz dwuliterowy kod kraju (np. DZ, FR, US)"),
    "ja" to listOf("商品を開く", "OK", "2文字の国コードを入力（例：DZ、FR、US）"),
    "ko" to listOf("상품 열기", "확인", "두 글자 국가 코드 입력(예: DZ, FR, US)"),
    "th" to listOf("เปิดสินค้า", "ตกลง", "ป้อนรหัสประเทศ 2 ตัวอักษร (เช่น DZ, FR, US)"),
    "vi" to listOf("Mở sản phẩm", "OK", "Nhập mã quốc gia gồm 2 chữ cái (ví dụ DZ, FR, US)"),
    "id" to listOf("Buka produk", "OK", "Masukkan kode negara 2 huruf (mis. DZ, FR, US)"),
    "uk" to listOf("Відкрити товар", "Гаразд", "Введіть дволітерний код країни (наприклад, DZ, FR, US)")
)

data class UiText(val title: String, val choose: String, val search: String, val searching: String, val results: String, val empty: String, val country: String, val language: String, val currency: String, val settings: String, val error: String, val open: String, val ok: String, val countryHint: String)
fun stringsFor(language: String): UiText {
    val v = translations[language.lowercase()] ?: translations.getValue("en")
    val e = extraTranslations[language.lowercase()] ?: extraTranslations.getValue("en")
    return UiText(v[0],v[1],v[2],v[3],v[4],v[5],v[6],v[7],v[8],v[9],v[10],e[0],e[1],e[2])
}
val languageNames = listOf("العربية" to "ar", "English" to "en", "Français" to "fr", "Deutsch" to "de", "Español" to "es", "Português" to "pt", "Italiano" to "it", "Nederlands" to "nl", "Русский" to "ru", "Türkçe" to "tr", "עברית" to "he", "Polski" to "pl", "日本語" to "ja", "한국어" to "ko", "ไทย" to "th", "Tiếng Việt" to "vi", "Bahasa Indonesia" to "id", "Українська" to "uk")
