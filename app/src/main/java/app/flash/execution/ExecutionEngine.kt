package app.flash.execution

import app.flash.scanner.Deal
import app.flash.scanner.ScanOpportunity

/** One execution path for Auto Flash and the manual button. */
interface ExecutionEngine {
    suspend fun execute(deal: Deal, opportunity: ScanOpportunity, ctx: ExecutionContext): ExecOutcome
}
