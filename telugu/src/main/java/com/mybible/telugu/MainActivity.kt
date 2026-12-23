package com.mybible.telugu

import android.app.Application
import android.graphics.Color.TRANSPARENT
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn

class Library(val bible: Bible, val user: UserData)

/** Starts reading the Bible as soon as the process exists; it takes a fraction of a second. */
class TeluguBibleApp : Application() {
    lateinit var library: Deferred<Library>
        private set

    override fun onCreate() {
        super.onCreate()
        library = CoroutineScope(SupervisorJob() + Dispatchers.IO).async {
            val bible = Bible.load(assets.open("bible.txt"), assets.open("xrefs.bin"))
            Library(bible, UserData(this@TeluguBibleApp, bible))
        }
    }
}

/** The query a result belongs to travels with it, so the UI never pairs old hits with new text. */
data class SearchState(val query: String, val result: SearchResult)

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MainViewModel(private val loading: Deferred<Library>) : ViewModel() {
    val library: StateFlow<Library?> = flow { emit(loading.await()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val query = MutableStateFlow("")

    val search: StateFlow<SearchState?> = query
        .debounce { if (it.isBlank()) 0L else 200L }
        .mapLatest { q -> if (q.isBlank()) null else SearchState(q, loading.await().bible.search(q)) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm = viewModel { MainViewModel((application as TeluguBibleApp).library) }
            val library by vm.library.collectAsStateWithLifecycle()
            // Until then the window shows the plain theme background.
            library?.let { lib ->
                val display by lib.user.display.collectAsStateWithLifecycle()
                val dark = isDark(display.theme)
                // The app's own theme choice can differ from the phone's.
                DisposableEffect(dark) {
                    val bars = SystemBarStyle.auto(TRANSPARENT, TRANSPARENT) { dark }
                    enableEdgeToEdge(bars, bars)
                    onDispose { }
                }
                TeluguTheme(display) { App(lib, vm) }
            }
        }
    }
}
