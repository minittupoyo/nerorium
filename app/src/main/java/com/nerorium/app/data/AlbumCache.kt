package com.nerorium.app.data

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class AlbumPage {
    val albums = mutableStateListOf<Album>()
    val grid = LazyGridState()
    var done by mutableStateOf(false)
}

// 画面遷移でリストと表示位置が失われないよう、Composition外で保持する
class AlbumCache {
    private val pages = mutableMapOf<String, AlbumPage>()

    fun page(type: String) = pages.getOrPut(type) { AlbumPage() }
}
