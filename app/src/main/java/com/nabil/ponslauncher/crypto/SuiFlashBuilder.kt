package com.nabil.ponslauncher.crypto

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Verified Sui Move flash loan descriptors & BCS primitive encoders.
 * Package/object IDs and Move function signatures verified live via https://graphql.mainnet.sui.io/graphql (2026-12-28):
 * - DeepBook v3 package: 0x2c8d603bc51326b8c13cef9dd07031a408a48dddb541963357661df5d3204809
 *     pool::borrow_flashloan_base<Base, Quote>(&mut Pool<Base, Quote>, u64, &mut TxContext): (Coin<Base>, FlashLoan)
 *     pool::return_flashloan_base<Base, Quote>(&mut Pool<Base, Quote>, Coin<Base>, FlashLoan, &mut TxContext)
 * - Scallop Core:
 *     version object: 0xefe8b36d5b2e43728cc323298626b83177803521d195cfb11e15b910e892fddf
 *     market object:  0xa757975255146dc9686aa823b7838b507f315d704f428cbadad2f4ea061939d9
 *     flash_loan::borrow_flash_loan<T>(&Version, &mut Market, u64, &mut TxContext): (Coin<T>, FlashLoan<T>)
 *     flash_loan::repay_flash_loan<T>(&Version, &mut Market, Coin<T>, FlashLoan<T>, &mut TxContext)
 */
object SuiFlashBuilder {
    const val DEEPBOOK_V3_PACKAGE = "0x2c8d603bc51326b8c13cef9dd07031a408a48dddb541963357661df5d3204809"
    const val SCALLOP_CORE_PACKAGE = "0xefe8b36d5b2e43728cc323298626b83177803521d195cfb11e15b910e892fddf"
    const val SCALLOP_MARKET_OBJECT = "0xa757975255146dc9686aa823b7838b507f315d704f428cbadad2f4ea061939d9"

    data class MoveCallSpec(
        val packageId: String,
        val module: String,
        val function: String,
        val typeArgs: List<String>
    )

    fun bcsUleb128(value: Int): ByteArray {
        require(value >= 0) { "ULEB128 requires non-negative value" }
        val out = ByteArrayOutputStream()
        var rem = value
        do {
            var b = rem and 0x7F
            rem = rem ushr 7
            if (rem != 0) b = b or 0x80
            out.write(b)
        } while (rem != 0)
        return out.toByteArray()
    }

    fun bcsU64(value: Long): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array()

    fun bcsAddress(hexAddress: String): ByteArray {
        val clean = hexAddress.trim().removePrefix("0x").removePrefix("0X").padStart(64, '0')
        require(clean.length == 64) { "Invalid Sui 32-byte address" }
        return EvmCrypto.hexToBytes(clean)
    }

    fun bcsString(text: String): ByteArray {
        val bytes = text.toByteArray(Charsets.UTF_8)
        return bcsUleb128(bytes.size) + bytes
    }

    /** Encodes a Sui PTB MoveCall header prefix in BCS (package || module || function || len(typeArgs)). */
    fun encodeMoveCallHeaderBcs(spec: MoveCallSpec): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(bcsAddress(spec.packageId))
        out.write(bcsString(spec.module))
        out.write(bcsString(spec.function))
        out.write(bcsUleb128(spec.typeArgs.size))
        return out.toByteArray()
    }

    fun deepBookBorrowBaseSpec(baseCoinType: String, quoteCoinType: String) = MoveCallSpec(
        packageId = DEEPBOOK_V3_PACKAGE,
        module = "pool",
        function = "borrow_flashloan_base",
        typeArgs = listOf(baseCoinType, quoteCoinType)
    )

    fun deepBookReturnBaseSpec(baseCoinType: String, quoteCoinType: String) = MoveCallSpec(
        packageId = DEEPBOOK_V3_PACKAGE,
        module = "pool",
        function = "return_flashloan_base",
        typeArgs = listOf(baseCoinType, quoteCoinType)
    )

    fun scallopBorrowSpec(coinType: String) = MoveCallSpec(
        packageId = SCALLOP_CORE_PACKAGE,
        module = "flash_loan",
        function = "borrow_flash_loan",
        typeArgs = listOf(coinType)
    )

    fun scallopRepaySpec(coinType: String) = MoveCallSpec(
        packageId = SCALLOP_CORE_PACKAGE,
        module = "flash_loan",
        function = "repay_flash_loan",
        typeArgs = listOf(coinType)
    )

    // ---- Signer-is-beneficiary PTB plan ----
    // Every coin that leaves the flash (profit of the output coin, and every leftover coin of the
    // borrowed/strategy coin types) is transferred to the signer with sui::transfer::public_transfer.
    // The signer also owns the gas: gasOwner == signer, and no command accepts another recipient.
    sealed interface PtbCommand {
        data class MoveCall(val spec: MoveCallSpec, val summary: String) : PtbCommand
        data class TransferToSigner(val coinType: String, val recipient: String, val purpose: String) : PtbCommand
    }

    data class PtbPlan(
        val signer: String,
        val gasOwner: String,
        val commands: List<PtbCommand>
    )

    fun publicTransferSpec(coinType: String) = MoveCallSpec(
        packageId = "0x2",
        module = "transfer",
        function = "public_transfer",
        typeArgs = listOf(coinType)
    )

    fun buildSignerBeneficiaryPlan(
        signer: String,
        borrow: MoveCallSpec,
        repay: MoveCallSpec,
        outputCoinTypes: List<String>,
        leftoverCoinTypes: List<String>
    ): PtbPlan {
        require(signer.isNotBlank()) { "Signer required" }
        val commands = ArrayList<PtbCommand>()
        commands += PtbCommand.MoveCall(borrow, "borrow")
        commands += PtbCommand.MoveCall(repay, "repay")
        (outputCoinTypes + leftoverCoinTypes).distinct().forEach { coinType ->
            val purpose = if (coinType in outputCoinTypes) "profit" else "leftover"
            commands += PtbCommand.TransferToSigner(coinType, signer, purpose)
        }
        commands += PtbCommand.MoveCall(publicTransferSpec(outputCoinTypes.firstOrNull() ?: "0x2::sui::SUI"), "transfer to signer")
        return PtbPlan(signer = signer, gasOwner = signer, commands = commands)
    }
}
