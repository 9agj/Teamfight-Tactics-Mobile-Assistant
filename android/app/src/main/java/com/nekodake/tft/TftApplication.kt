package com.nekodake.tft

import android.app.Application
import androidx.work.Configuration
import androidx.work.WorkManager
import com.nekodake.tft.capture.ScanBridge
import com.nekodake.tft.data.Catalog
import com.nekodake.tft.data.CatalogAssetDecoder
import com.nekodake.tft.data.CatalogRepository
import com.nekodake.tft.data.CatalogUpdates
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TftApplication : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration = Configuration.Builder().build()

    lateinit var store: MatchStore
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val catalogState = MutableStateFlow<Catalog?>(null)
    val catalog = catalogState.asStateFlow()
    private val repository by lazy { CatalogRepository.create(this) }
    private val catalogLock = Mutex()

    suspend fun refreshCatalog(): Result<Catalog> = withContext(Dispatchers.IO) {
        catalogLock.withLock {
            repository.refresh().onSuccess { catalogState.value = it }
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (!WorkManager.isInitialized()) WorkManager.initialize(this, workManagerConfiguration)
        store = MatchStore(this)
        ScanBridge.install(this, store) { catalogState.value }
        scope.launch {
            catalogLock.withLock {
                if (catalogState.value == null) {
                    catalogState.value = repository.current() ?: runCatching {
                        CatalogAssetDecoder(this@TftApplication).readBundled()
                    }.getOrNull()
                }
            }
        }
        CatalogUpdates.schedule(this, getSharedPreferences("updates", MODE_PRIVATE).getBoolean("daily", true))
    }
}
