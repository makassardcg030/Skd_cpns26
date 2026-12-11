package id.cpnshots.app.service

import id.cpnshots.app.model.GenProgress
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class GenState(
    val running: Boolean = false,
    val batchNumber: Int = 0,
    val provider: String = "",
    val done: Int = 0,
    val total: Int = 110,
    val model: String = "",
    val message: String = "",
    val error: String? = null,
    /** Naik setiap satu proses selesai (sukses/jeda/gagal) agar UI memuat ulang data. */
    val finishedTick: Int = 0
)

/** Jembatan status antara [GenerationService] (latar belakang) dan UI. */
object GenerationManager {
    private val _state = MutableStateFlow(GenState())
    val state: StateFlow<GenState> = _state.asStateFlow()

    @Volatile
    var job: Job? = null

    fun begin(batchNumber: Int, provider: String, done: Int, total: Int) {
        _state.update {
            it.copy(
                running = true, batchNumber = batchNumber, provider = provider,
                done = done, total = total, model = "", message = "Menghubungkan...", error = null
            )
        }
    }

    fun progress(p: GenProgress) {
        _state.update {
            it.copy(
                done = p.done,
                total = p.total,
                message = p.message,
                model = if (p.model.isNotEmpty()) p.model else it.model,
                provider = if (p.provider.isNotEmpty()) p.provider else it.provider
            )
        }
    }

    fun end(error: String?) {
        _state.update { it.copy(running = false, error = error, finishedTick = it.finishedTick + 1) }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun requestPause() {
        job?.cancel()
    }
}
