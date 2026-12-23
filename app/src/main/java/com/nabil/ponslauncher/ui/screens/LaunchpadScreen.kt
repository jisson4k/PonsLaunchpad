package com.nabil.ponslauncher.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nabil.ponslauncher.data.ApiKeyStatus
import com.nabil.ponslauncher.data.LaunchTemplate
import com.nabil.ponslauncher.data.PairAsset
import com.nabil.ponslauncher.data.PairCategory
import com.nabil.ponslauncher.data.PairAssetsCatalog
import com.nabil.ponslauncher.data.SocialLinks
import com.nabil.ponslauncher.ui.components.AllExhaustedBanner
import com.nabil.ponslauncher.ui.components.PairMiniBadge
import com.nabil.ponslauncher.ui.components.TokenLogo
import com.nabil.ponslauncher.ui.components.TopAppBarWalletChip
import com.nabil.ponslauncher.ui.components.WalletAvatar
import com.nabil.ponslauncher.ui.components.WalletQuickSwitcherSheet
import com.nabil.ponslauncher.ui.components.formatResetDuration
import com.nabil.ponslauncher.ui.components.formatTax
import com.nabil.ponslauncher.ui.components.formatUsd
import com.nabil.ponslauncher.ui.state.PonsUiState
import com.nabil.ponslauncher.ui.theme.LocalStatusColors
import com.nabil.ponslauncher.ui.theme.tabular
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

private val taxPresets = listOf(0.0, 1.0, 2.5, 5.0, 10.0)

@Composable
fun LaunchpadScreen(
    state: PonsUiState,
    onNameChange: (String) -> Unit,
    onTickerChange: (String) -> Unit,
    onLogoPicked: (String?, String?, String?) -> Unit,
    onPairSelect: (String) -> Unit,
    onToggleFavoritePair: (String) -> Unit,
    onTaxChange: (Double) -> Unit,
    onBuybackChange: (Boolean) -> Unit,
    onToggleAutoRelaunch: (Boolean) -> Unit,
    onSocialsChange: ((SocialLinks) -> SocialLinks) -> Unit,
    onClearDraft: () -> Unit,
    onSaveTemplate: (String) -> Unit,
    onApplyTemplate: (LaunchTemplate) -> Unit,
    onPreviewSimulation: () -> Unit,
    onLaunchNow: () -> Unit,
    onOpenGlobalWalletSwitcher: () -> Unit,
    onSelectActiveWallet: (String) -> Unit,
    onOpenAddWallet: () -> Unit,
    onRefreshPairs: () -> Unit,
    onEmitMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val sc = LocalStatusColors.current
    val draft = state.draft
    val pairAsset = remember(draft.pairSymbol, state.pairAssets) {
        state.pairAssets.firstOrNull { it.symbol.equals(draft.pairSymbol, ignoreCase = true) }
            ?: PairAssetsCatalog.bySymbol(draft.pairSymbol)
            ?: PairAsset(
                symbol = draft.pairSymbol.ifBlank { "ETH" },
                name = if (draft.pairSymbol.equals("ETH", ignoreCase = true)) "Ether" else "Quote asset",
                address = draft.pairTokenAddress.ifBlank { PairAssetsCatalog.ZERO_ADDRESS },
                decimals = 18,
                category = PairCategory.CRYPTO,
                badgeColorHex = if (draft.pairSymbol.equals("ETH", ignoreCase = true)) 0xFF627EEA else 0xFF546E7A,
                usdPrice = if (draft.pairSymbol.equals("ETH", ignoreCase = true)) state.ethUsdPrice else null
            )
    }
    val launchWallet = state.activeWallet
    var showPairPicker by remember { mutableStateOf(false) }
    var showTemplatesSheet by remember { mutableStateOf(false) }
    var showLaunchWalletPicker by remember { mutableStateOf(false) }
    var taxInputText by remember(draft.creatorTaxPercent) {
        mutableStateOf(String.format(Locale.US, "%.2f", draft.creatorTaxPercent))
    }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val cr = context.contentResolver
            val mime = cr.getType(uri) ?: ""
            var sizeBytes = 0L
            var displayName = "logo.png"
            cr.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                }
            }
            val validType = mime in listOf("image/png", "image/jpeg", "image/webp") || mime.isBlank()
            val validSize = sizeBytes <= 5L * 1024L * 1024L
            var validDims = true
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                if (opts.outWidth > 4096 || opts.outHeight > 4096) validDims = false
            }
            when {
                !validType -> onLogoPicked(null, displayName, "Unsupported format. Pick PNG, JPEG, or WebP.")
                !validSize -> onLogoPicked(null, displayName, "Image too large (max 5 MB). Pick a smaller one.")
                !validDims -> onLogoPicked(null, displayName, "Image exceeds 4096 x 4096 px. Crop or resize first.")
                else -> onLogoPicked(uri.toString(), displayName, null)
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap: Bitmap? ->
        if (bitmap != null) {
            runCatching {
                val size = minOf(bitmap.width, bitmap.height)
                val x = (bitmap.width - size) / 2
                val y = (bitmap.height - size) / 2
                val square = Bitmap.createBitmap(bitmap, x, y, size, size)
                val outFile = File(context.cacheDir, "pons_logo_${System.currentTimeMillis()}.png")
                FileOutputStream(outFile).use { square.compress(Bitmap.CompressFormat.PNG, 95, it) }
                onLogoPicked(Uri.fromFile(outFile).toString(), "camera_square.png", null)
            }.onFailure { onEmitMessage("Could not save camera photo") }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top Header with Quick Switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Launchpad", style = MaterialTheme.typography.titleLarge)
                Text("Draft auto-saved", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TopAppBarWalletChip(
                activeWallet = state.activeWallet,
                onClick = onOpenGlobalWalletSwitcher
            )
        }

        // Pinned live preview card + Templates/Clear
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
            ) {
                TokenLogo(
                    ticker = draft.ticker.ifBlank { "TK" },
                    logoUri = draft.logoUri,
                    fallbackColorHex = pairAsset.badgeColorHex,
                    size = 44.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = draft.name.ifBlank { "Your Token Name" },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (draft.name.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = "${draft.ticker.ifBlank { "TICKER" }} / ${pairAsset.symbol} • ${formatTax(draft.creatorTaxPercent)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                TextButton(onClick = { showTemplatesSheet = true }) {
                    Icon(Icons.Outlined.BookmarkBorder, contentDescription = "Templates", modifier = Modifier.size(18.dp))
                }
                TextButton(onClick = onClearDraft) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Clear draft", modifier = Modifier.size(18.dp))
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (launchWallet?.quota?.let { it.isLoaded && it.isExhausted } == true) {
                item(key = "lp_exhausted_banner") {
                    AllExhaustedBanner(resetsInSecs = launchWallet.quota.budgetResetsInSecs)
                }
            }

            // Section A: Identity
            item(key = "section_identity") {
                SectionCard(title = "A • Identity") {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TokenLogo(
                            ticker = draft.ticker.ifBlank { "TK" },
                            logoUri = draft.logoUri,
                            fallbackColorHex = pairAsset.badgeColorHex,
                            size = 64.dp
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Gallery")
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching { cameraLauncher.launch(null) }
                                            .onFailure { onEmitMessage("Camera unavailable on this device") }
                                    },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Camera")
                                }
                            }
                            Text(
                                text = draft.logoFileName ?: "PNG, JPEG or WebP • Max 5 MB, 4096×4096",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    draft.logoError?.let { err ->
                        Surface(color = sc.failedContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(err, style = MaterialTheme.typography.bodySmall, color = sc.onFailedContainer, modifier = Modifier.padding(10.dp))
                        }
                    }

                    OutlinedTextField(
                        value = draft.name,
                        onValueChange = onNameChange,
                        label = { Text("Token name *") },
                        placeholder = { Text("e.g. Nova Pulse") },
                        singleLine = true,
                        supportingText = {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Letters, digits, single spaces")
                                Text("${draft.name.length}/32")
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("launch_name_input")
                    )

                    OutlinedTextField(
                        value = draft.ticker,
                        onValueChange = onTickerChange,
                        label = { Text("Ticker *") },
                        placeholder = { Text("e.g. NOVA") },
                        singleLine = true,
                        supportingText = {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Auto-uppercase, alphanumeric")
                                Text("${draft.ticker.length}/10")
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("launch_ticker_input")
                    )
                }
            }

            // Section B: Pair
            item(key = "section_pair") {
                SectionCard(title = "B • Pair asset") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showPairPicker = true }
                            .testTag("launch_pair_selector")
                    ) {
                        Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            PairMiniBadge(
                                symbol = pairAsset.symbol,
                                colorHex = pairAsset.badgeColorHex,
                                iconUrl = pairAsset.iconUrl,
                                size = 36.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${pairAsset.symbol} — ${pairAsset.name}", style = MaterialTheme.typography.titleSmall)
                                val priceText = pairAsset.usdPrice?.let { formatUsd(it) } ?: "No price yet"
                                val countText = when {
                                    state.isLoadingPairs -> "loading…"
                                    state.pairAssets.isEmpty() -> "tap to retry"
                                    else -> "${state.pairAssets.size} available"
                                }
                                Text(
                                    "${pairAsset.category.label} • $priceText • $countText",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(Icons.Outlined.ChevronRight, contentDescription = "Pick pair")
                        }
                    }
                }
            }

            // Section C: Economics
            item(key = "section_economics") {
                SectionCard(title = "C • Economics") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Creator tax", style = MaterialTheme.typography.titleSmall)
                            Text("0.00% to 10.00% (0.01% step)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedTextField(
                            value = taxInputText,
                            onValueChange = { raw ->
                                val cleaned = raw.filter { it.isDigit() || it == '.' }.take(5)
                                taxInputText = cleaned
                                cleaned.toDoubleOrNull()?.let { onTaxChange(it) }
                            },
                            suffix = { Text("%") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            textStyle = MaterialTheme.typography.bodyMedium.tabular(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.width(112.dp)
                        )
                    }
                    Slider(
                        value = draft.creatorTaxPercent.toFloat(),
                        onValueChange = { onTaxChange(kotlin.math.round(it * 100f) / 100.0) },
                        valueRange = 0f..10f,
                        steps = 999,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(taxPresets) { preset ->
                            FilterChip(
                                selected = kotlin.math.abs(draft.creatorTaxPercent - preset) < 0.005,
                                onClick = { onTaxChange(preset) },
                                label = { Text(if (preset % 1.0 == 0.0) "${preset.toInt()}%" else "${preset}%") }
                            )
                        }
                    }
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Trade fee 1% on every buy and sell. Pons keeps 30%, you keep 70%. Your creator tax goes 100% to you. Tax cannot be changed after launch.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable buyback", style = MaterialTheme.typography.titleSmall)
                            Text("Routes a slice of pool fees into buying and vesting your token.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = draft.buybackEnabled, onCheckedChange = onBuybackChange)
                    }
                }
            }

            // Section D: Socials
            item(key = "section_socials") {
                SectionCard(title = "D • Socials (optional)") {
                    OutlinedTextField(value = draft.socials.x, onValueChange = { v -> onSocialsChange { it.copy(x = v) } }, label = { Text("X handle or link") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = draft.socials.telegram, onValueChange = { v -> onSocialsChange { it.copy(telegram = v) } }, label = { Text("Telegram handle or t.me link") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = draft.socials.discord, onValueChange = { v -> onSocialsChange { it.copy(discord = v) } }, label = { Text("Discord invite link") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = draft.socials.website, onValueChange = { v -> onSocialsChange { it.copy(website = v) } }, label = { Text("Website") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = draft.socials.farcaster, onValueChange = { v -> onSocialsChange { it.copy(farcaster = v) } }, label = { Text("Farcaster username") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
                }
            }

            // Section E: Launch (per-launch wallet selector + blocked state)
            item(key = "section_launch") {
                SectionCard(title = "E • Launch") {
                    AnimatedVisibility(visible = state.previewResult != null) {
                        state.previewResult?.let { res ->
                            Surface(
                                color = if (res.passed) sc.confirmedContainer else sc.failedContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (res.passed) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = if (res.passed) sc.confirmed else sc.failed
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        res.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (res.passed) sc.onConfirmedContainer else sc.onFailedContainer
                                    )
                                }
                            }
                        }
                    }

                    // Per-launch wallet chip row: "Launching with <nickname> · 19/20 left"
                    if (launchWallet != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { showLaunchWalletPicker = true }
                                .testTag("launch_wallet_override_chip")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    WalletAvatar(emoji = launchWallet.avatarEmoji, colorHex = launchWallet.avatarColorHex, size = 28.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = "Launching with ${launchWallet.nickname} · ${launchWallet.shortCounter} left",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Active wallet · Tap to switch",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(Icons.Outlined.SwapHoriz, contentDescription = "Pick wallet", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }

                    if (launchWallet == null) {
                        Button(
                            onClick = onOpenAddWallet,
                            modifier = Modifier.fillMaxWidth().height(52.dp)
                        ) { Text("Add your first wallet") }
                    } else if (!launchWallet.canLaunch) {
                        val reason = when {
                            launchWallet.apiKeyStatus == ApiKeyStatus.NONE -> "${launchWallet.nickname} has no API key"
                            launchWallet.apiKeyStatus == ApiKeyStatus.REFUSED -> "${launchWallet.nickname}'s API key was refused"
                            else -> {
                                val resetLabel = launchWallet.quota.budgetResetsInSecs?.let { "resets in ${formatResetDuration(it)}" } ?: "reset time unavailable"
                                "${launchWallet.nickname} is at 0/${launchWallet.quota.dailyLimit}, $resetLabel"
                            }
                        }
                        Surface(
                            color = sc.failedContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(reason, style = MaterialTheme.typography.titleSmall, color = sc.onFailedContainer)
                                FilledTonalButton(
                                    onClick = { showLaunchWalletPicker = true },
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Icon(Icons.Outlined.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Switch wallet")
                                }
                            }
                        }
                    } else {
                        // Auto-relaunch switch moved from Settings to just above Launch button
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Auto-relaunch on expired or gas-too-high",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(12.dp))
                            Switch(
                                checked = state.settings.autoRelaunchOnExpired,
                                onCheckedChange = onToggleAutoRelaunch,
                                modifier = Modifier.testTag("launch_auto_relaunch_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onPreviewSimulation,
                                enabled = !state.isPreviewLoading,
                                modifier = Modifier.height(52.dp).testTag("launch_preview_button")
                            ) { Text(if (state.isPreviewLoading) "Checking…" else "Preview") }
                            Button(
                                onClick = onLaunchNow,
                                modifier = Modifier.weight(1f).height(54.dp).testTag("launch_now_button")
                            ) {
                                Icon(Icons.Outlined.RocketLaunch, contentDescription = null, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (launchWallet.quota.nextLaunchInSecs > 0) "Wait ${launchWallet.quota.nextLaunchInSecs}s" else "Launch",
                                    style = MaterialTheme.typography.labelLarge.tabular(),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = when {
                                    !launchWallet.quota.isLoaded -> "Quota unavailable"
                                    launchWallet.quota.nextLaunchInSecs > 0 -> "Next in ${launchWallet.quota.nextLaunchInSecs}s"
                                    else -> "Ready now"
                                },
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (launchWallet.quota.isLoaded) "${launchWallet.quota.launchesLeft}/${launchWallet.quota.dailyLimit} left" else "— left",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Budget ${launchWallet.quota.budgetRemainingUsd?.let { formatUsd(it) } ?: "Unavailable"}",
                                style = MaterialTheme.typography.labelSmall.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPairPicker) {
        PairPickerSheet(
            pairAssets = state.pairAssets,
            isLoading = state.isLoadingPairs,
            errorMessage = state.pairsError,
            selectedSymbol = draft.pairSymbol,
            favoriteSymbols = state.favoritePairs,
            onRetry = onRefreshPairs,
            onSelect = onPairSelect,
            onToggleFavorite = onToggleFavoritePair,
            onDismiss = { showPairPicker = false }
        )
    }

    if (showTemplatesSheet) {
        TemplatesSheet(
            templates = state.templates,
            onApply = onApplyTemplate,
            onSaveNew = onSaveTemplate,
            onDismiss = { showTemplatesSheet = false }
        )
    }

    if (showLaunchWalletPicker) {
        WalletQuickSwitcherSheet(
            title = "Switch active wallet",
            subtitle = "Changes the active wallet across the app",
            wallets = state.wallets,
            selectedWalletId = launchWallet?.id,
            onSelectWallet = onSelectActiveWallet,
            onAddWallet = onOpenAddWallet,
            onDismiss = { showLaunchWalletPicker = false }
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}
