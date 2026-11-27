package com.example.visualsearch

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import coil.compose.AsyncImage
import com.example.visualsearch.data.Repository
import com.example.visualsearch.model.LocaleInfo
import com.example.visualsearch.model.Product
import com.example.visualsearch.ui.languageNames
import com.example.visualsearch.ui.stringsFor
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = Repository(this)
        setContent { VisualSearchScreen(repository) }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun VisualSearchScreen(repository: Repository) {
    val context = LocalContext.current
    var locale by remember { mutableStateOf(LocaleInfo()) }
    var selectedImage by remember { mutableStateOf<Uri?>(null) }
    var products by remember { mutableStateOf<List<Product>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var languageExpanded by remember { mutableStateOf(false) }
    var countryCodeInput by remember { mutableStateOf("") }
    val t = stringsFor(locale.language)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { selectedImage = it; products = emptyList(); error = null }

    val preferences = remember { context.getSharedPreferences("visual_search_settings", android.content.Context.MODE_PRIVATE) }
    LaunchedEffect(Unit) {
        val savedLanguage = preferences.getString("language", null)
        val savedCountry = preferences.getString("country", null)
        runCatching { repository.getLocale(savedLanguage, savedCountry) }
            .onSuccess { locale = it }
            .onFailure { error = it.message ?: t.error }
    }

    CompositionLocalProvider(LocalLayoutDirection provides if (locale.language in listOf("ar", "he")) LayoutDirection.Rtl else LayoutDirection.Ltr) {
    MaterialTheme {
        Scaffold { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(t.title, style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = { showSettings = true }) { Text(t.settings) }
                }
                Text("${t.country}: ${locale.countryName} (${locale.countryCode})  •  ${t.currency}: ${locale.currency}" + if (locale.currencySupported) "" else "  •  AliExpress: ${locale.apiCurrency}", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) { Text(t.choose) }
                selectedImage?.let { AsyncImage(model = it, contentDescription = null, modifier = Modifier.fillMaxWidth().height(190.dp)) }
                Button(onClick = {
                    val uri = selectedImage ?: return@Button
                    loading = true; error = null
                    (context as ComponentActivity).lifecycleScope.launch {
                        runCatching { repository.search(uri, locale) }
                            .onSuccess { products = it; if (it.isEmpty()) error = t.empty }
                            .onFailure { error = it.message ?: "Search failed" }
                        loading = false
                    }
                }, enabled = selectedImage != null && !loading, modifier = Modifier.fillMaxWidth()) {
                    Text(if (loading) t.searching else t.search)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (products.isNotEmpty()) {
                    Text(t.results, style = MaterialTheme.typography.titleLarge)
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(products) { product -> ProductCard(product, t.open) }
                    }
                } else if (!loading && error == null) {
                    Spacer(Modifier.height(12.dp))
                    Text(t.empty, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (showSettings) {
            AlertDialog(
                onDismissRequest = { showSettings = false },
                title = { Text(t.settings) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${t.country}: ${locale.countryName} (${locale.countryCode})")
                        OutlinedTextField(value = countryCodeInput, onValueChange = { countryCodeInput = it.take(2).uppercase() }, label = { Text(t.countryHint) }, singleLine = true)
                        TextButton(onClick = {
                            val code = countryCodeInput.trim()
                            if (code.matches(Regex("[A-Z]{2}"))) {
                                (context as ComponentActivity).lifecycleScope.launch {
                                    runCatching { repository.getLocale(language = locale.language, country = code) }
                                        .onSuccess { locale = it; countryCodeInput = ""; preferences.edit().putString("country", it.countryCode).apply() }
                                        .onFailure { error = it.message ?: t.error }
                                }
                            }
                        }) { Text(t.country) }
                        Text("${t.currency}: ${locale.currency}")
                        Text(t.language)
                        ExposedDropdownMenuBox(expanded = languageExpanded, onExpandedChange = { languageExpanded = it }) {
                            OutlinedTextField(value = languageNames.firstOrNull { it.second == locale.language }?.first ?: "English", onValueChange = {}, readOnly = true, modifier = Modifier.menuAnchor().fillMaxWidth())
                            ExposedDropdownMenu(expanded = languageExpanded, onDismissRequest = { languageExpanded = false }) {
                                languageNames.forEach { (name, code) ->
                                    DropdownMenuItem(text = { Text(name) }, onClick = {
                                        languageExpanded = false
                                        (context as ComponentActivity).lifecycleScope.launch {
                                            runCatching { repository.getLocale(language = code, country = locale.countryCode) }
                                                .onSuccess { locale = it; preferences.edit().putString("language", code).apply() }
                                                .onFailure { locale = locale.copy(language = code); preferences.edit().putString("language", code).apply() }
                                        }
                                    })
                                }
                            }
                        }
                        Text(t.countryHint, style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = { TextButton(onClick = { showSettings = false }) { Text(t.ok) } }
            )
        }
    }
    }
}

@Composable
private fun ProductCard(product: Product, openLabel: String) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(model = product.imageUrl, contentDescription = product.title, modifier = Modifier.size(112.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(product.title, style = MaterialTheme.typography.bodyMedium)
                (product.salePrice ?: product.price)?.let { Text(if (product.currency.isNullOrBlank()) it else "$it ${product.currency}", style = MaterialTheme.typography.titleMedium) }
                product.productUrl?.let { url -> TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }) { Text(openLabel) } }
            }
        }
    }
}
