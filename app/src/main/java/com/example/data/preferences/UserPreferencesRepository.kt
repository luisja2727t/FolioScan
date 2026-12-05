package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ExportQuality
import com.example.model.OcrLanguage
import com.example.model.PageSizeOption
import com.example.model.ScanFilter
import com.example.model.SortOrder
import com.example.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "folioscan_prefs")

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val autoDetectEdges: Boolean = true,
    val autoCapture: Boolean = false,
    val defaultFilter: ScanFilter = ScanFilter.DOCUMENT,
    val defaultPageSize: PageSizeOption = PageSizeOption.A4,
    val defaultQuality: ExportQuality = ExportQuality.HIGH,
    val defaultOcrLanguage: OcrLanguage = OcrLanguage.SPANISH,
    val sortOrder: SortOrder = SortOrder.DATE_DESC
)

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUTO_DETECT_EDGES = booleanPreferencesKey("auto_detect_edges")
        val AUTO_CAPTURE = booleanPreferencesKey("auto_capture")
        val DEFAULT_FILTER = stringPreferencesKey("default_filter")
        val DEFAULT_PAGE_SIZE = stringPreferencesKey("default_page_size")
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val DEFAULT_OCR_LANGUAGE = stringPreferencesKey("default_ocr_language")
        val SORT_ORDER = stringPreferencesKey("sort_order")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data.map { prefs ->
        UserPreferences(
            themeMode = ThemeMode.fromKey(prefs[Keys.THEME_MODE]),
            autoDetectEdges = prefs[Keys.AUTO_DETECT_EDGES] ?: true,
            autoCapture = prefs[Keys.AUTO_CAPTURE] ?: false,
            defaultFilter = ScanFilter.fromKey(prefs[Keys.DEFAULT_FILTER]),
            defaultPageSize = PageSizeOption.fromKey(prefs[Keys.DEFAULT_PAGE_SIZE]),
            defaultQuality = ExportQuality.fromKey(prefs[Keys.DEFAULT_QUALITY]),
            defaultOcrLanguage = OcrLanguage.fromCode(prefs[Keys.DEFAULT_OCR_LANGUAGE]),
            sortOrder = SortOrder.fromKey(prefs[Keys.SORT_ORDER])
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    suspend fun setAutoDetectEdges(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_DETECT_EDGES] = enabled }
    }

    suspend fun setAutoCapture(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_CAPTURE] = enabled }
    }

    suspend fun setDefaultFilter(filter: ScanFilter) {
        context.dataStore.edit { it[Keys.DEFAULT_FILTER] = filter.key }
    }

    suspend fun setDefaultPageSize(size: PageSizeOption) {
        context.dataStore.edit { it[Keys.DEFAULT_PAGE_SIZE] = size.key }
    }

    suspend fun setDefaultQuality(quality: ExportQuality) {
        context.dataStore.edit { it[Keys.DEFAULT_QUALITY] = quality.key }
    }

    suspend fun setDefaultOcrLanguage(language: OcrLanguage) {
        context.dataStore.edit { it[Keys.DEFAULT_OCR_LANGUAGE] = language.code }
    }

    suspend fun setSortOrder(order: SortOrder) {
        context.dataStore.edit { it[Keys.SORT_ORDER] = order.key }
    }
}
