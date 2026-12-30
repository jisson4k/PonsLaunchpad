package app.flash.scanner

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Streaming scan engine contract. [scan] emits a [Deal] as soon as each pair has live quotes,
 * with a stable deal id so the UI updates cards in place. It never completes until every chain
 * and pair in the request has finished or failed.
 */
interface ScanEngine {
    fun scan(request: ScanRequest): Flow<Deal>
    val lastCycle: StateFlow<CycleStats?>
    val sourceHealth: StateFlow<Map<String, String>>
}
