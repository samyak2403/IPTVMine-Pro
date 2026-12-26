package com.samyak.iptvminepro.ui.screens.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.MutableStateFlow

enum class CategoryViewMode { GRID, LIST }

enum class CategoryCardStyle { COLOR, BANNER }

object GridLayoutPreferenceManager {
    private const val PREFS_NAME = "app_settings"
    private const val KEY_TV_COLUMNS = "tv_grid_columns"
    private const val KEY_MOVIE_COLUMNS = "movie_grid_columns"
    private const val KEY_CATEGORY_VIEW_MODE = "category_view_mode"
    private const val KEY_CATEGORY_CARD_STYLE = "category_card_style"

    const val DEFAULT_TV_COLUMNS = 4
    const val DEFAULT_MOVIE_COLUMNS = 3
    val DEFAULT_CATEGORY_CARD_STYLE = CategoryCardStyle.COLOR

    private var _tvColumnsFlow: MutableStateFlow<Int>? = null
    private var _movieColumnsFlow: MutableStateFlow<Int>? = null
    private var _categoryViewModeFlow: MutableStateFlow<CategoryViewMode>? = null
    private var _categoryCardStyleFlow: MutableStateFlow<CategoryCardStyle>? = null

    private fun getPrefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun getOrCreateTvFlow(context: Context): MutableStateFlow<Int> {
        val current = _tvColumnsFlow
        if (current != null) return current
        return MutableStateFlow(getTvColumns(context)).also { _tvColumnsFlow = it }
    }

    private fun getOrCreateMovieFlow(context: Context): MutableStateFlow<Int> {
        val current = _movieColumnsFlow
        if (current != null) return current
        return MutableStateFlow(getMovieColumns(context)).also { _movieColumnsFlow = it }
    }

    private fun getOrCreateCategoryViewModeFlow(context: Context): MutableStateFlow<CategoryViewMode> {
        val current = _categoryViewModeFlow
        if (current != null) return current
        return MutableStateFlow(getCategoryViewMode(context)).also { _categoryViewModeFlow = it }
    }

    private fun getOrCreateCategoryCardStyleFlow(context: Context): MutableStateFlow<CategoryCardStyle> {
        val current = _categoryCardStyleFlow
        if (current != null) return current
        return MutableStateFlow(getCategoryCardStyle(context)).also { _categoryCardStyleFlow = it }
    }

    internal fun parseCategoryCardStyle(stored: String?): CategoryCardStyle {
        if (stored.isNullOrBlank()) return DEFAULT_CATEGORY_CARD_STYLE
        return runCatching { CategoryCardStyle.valueOf(stored) }
            .getOrDefault(DEFAULT_CATEGORY_CARD_STYLE)
    }

    fun getTvColumns(context: Context): Int {
        return getPrefs(context).getInt(KEY_TV_COLUMNS, DEFAULT_TV_COLUMNS).coerceIn(1, 4)
    }

    fun setTvColumns(context: Context, columns: Int) {
        val clamped = columns.coerceIn(1, 4)
        getPrefs(context).edit().putInt(KEY_TV_COLUMNS, clamped).apply()
        getOrCreateTvFlow(context).value = clamped
    }

    fun getMovieColumns(context: Context): Int {
        return getPrefs(context).getInt(KEY_MOVIE_COLUMNS, DEFAULT_MOVIE_COLUMNS).coerceIn(1, 3)
    }

    fun setMovieColumns(context: Context, columns: Int) {
        val clamped = columns.coerceIn(1, 3)
        getPrefs(context).edit().putInt(KEY_MOVIE_COLUMNS, clamped).apply()
        getOrCreateMovieFlow(context).value = clamped
    }

    fun getCategoryViewMode(context: Context): CategoryViewMode {
        val stored = getPrefs(context).getString(KEY_CATEGORY_VIEW_MODE, CategoryViewMode.GRID.name)
        return runCatching {
            CategoryViewMode.valueOf(stored ?: CategoryViewMode.GRID.name)
        }.getOrDefault(CategoryViewMode.GRID)
    }

    fun setCategoryViewMode(context: Context, mode: CategoryViewMode) {
        getPrefs(context).edit().putString(KEY_CATEGORY_VIEW_MODE, mode.name).apply()
        getOrCreateCategoryViewModeFlow(context).value = mode
    }

    fun getCategoryCardStyle(context: Context): CategoryCardStyle {
        val stored = getPrefs(context).getString(KEY_CATEGORY_CARD_STYLE, DEFAULT_CATEGORY_CARD_STYLE.name)
        return parseCategoryCardStyle(stored)
    }

    fun setCategoryCardStyle(context: Context, style: CategoryCardStyle) {
        getPrefs(context).edit().putString(KEY_CATEGORY_CARD_STYLE, style.name).apply()
        getOrCreateCategoryCardStyleFlow(context).value = style
    }

    @Composable
    fun observeTvColumns(context: Context): State<Int> {
        val flow = remember(context) { getOrCreateTvFlow(context) }
        return flow.collectAsState()
    }

    @Composable
    fun observeMovieColumns(context: Context): State<Int> {
        val flow = remember(context) { getOrCreateMovieFlow(context) }
        return flow.collectAsState()
    }

    @Composable
    fun observeCategoryViewMode(context: Context): State<CategoryViewMode> {
        val flow = remember(context) { getOrCreateCategoryViewModeFlow(context) }
        return flow.collectAsState()
    }

    @Composable
    fun observeCategoryCardStyle(context: Context): State<CategoryCardStyle> {
        val flow = remember(context) { getOrCreateCategoryCardStyleFlow(context) }
        return flow.collectAsState()
    }
}
