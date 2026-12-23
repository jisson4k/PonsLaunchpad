package com.nabil.ponslauncher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nabil.ponslauncher.data.ApiKeyStatus
import com.nabil.ponslauncher.data.Bip39Helper
import com.nabil.ponslauncher.data.QuotaHealth
import com.nabil.ponslauncher.data.WalletAccount
import com.nabil.ponslauncher.data.WalletImportType
import com.nabil.ponslauncher.ui.theme.LocalStatusColors
import com.nabil.ponslauncher.ui.theme.MonoSmallStyle

@Composable
fun WalletAvatar(
    emoji: String,
    colorHex: Long,
    size: Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(colorHex).copy(alpha = 0.22f))
            .border(1.dp, Color(colorHex).copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = emoji.ifBlank { "●" },
            fontSize = (size.value * 0.48f).sp
        )
    }
}

@Composable
fun quotaAccentColor(health: QuotaHealth): Color {
    val sc = LocalStatusColors.current
    return when (health) {
        QuotaHealth.GOOD -> sc.confirmed
        QuotaHealth.LOW -> sc.pending
        QuotaHealth.EXHAUSTED -> sc.failed
        QuotaHealth.UNAVAILABLE -> sc.expired
    }
}

/**
 * Top app bar quick switcher chip shown on ALL 4 tabs:
 * avatar + active nickname + counter (e.g. "Main · 19/20") + colored dot.
 */
@Composable
fun TopAppBarWalletChip(
    activeWallet: WalletAccount?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (activeWallet == null) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(999.dp),
            modifier = modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onClick)
                .testTag("topbar_add_wallet_chip")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add wallet", style = MaterialTheme.typography.labelMedium)
            }
        }
        return
    }

    val dotColor = quotaAccentColor(activeWallet.health)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .testTag("topbar_wallet_switcher")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 5.dp, end = 10.dp, top = 5.dp, bottom = 5.dp)
        ) {
            WalletAvatar(
                emoji = activeWallet.avatarEmoji,
                colorHex = activeWallet.avatarColorHex,
                size = 24.dp
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "${activeWallet.nickname} · ${activeWallet.shortCounter}",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
    }
}

@Composable
fun WalletMiniTag(
    wallet: WalletAccount?,
    modifier: Modifier = Modifier
) {
    if (wallet == null) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 4.dp, end = 7.dp, top = 2.dp, bottom = 2.dp)
        ) {
            WalletAvatar(
                emoji = wallet.avatarEmoji,
                colorHex = wallet.avatarColorHex,
                size = 16.dp
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = wallet.nickname,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
fun AllExhaustedBanner(
    resetsInSecs: Int?,
    modifier: Modifier = Modifier
) {
    val sc = LocalStatusColors.current
    Surface(
        color = sc.expiredContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = null,
                tint = sc.onExpiredContainer,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "All keys used for today, resets at 01:00",
                    style = MaterialTheme.typography.labelLarge,
                    color = sc.onExpiredContainer
                )
                Text(
                    text = resetsInSecs?.let { "Next reset in ${formatResetDuration(it)}" } ?: "Resets at 00:00 UTC",
                    style = MaterialTheme.typography.bodySmall,
                    color = sc.onExpiredContainer.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletQuickSwitcherSheet(
    title: String = "Switch wallet",
    subtitle: String? = null,
    wallets: List<WalletAccount>,
    selectedWalletId: String?,
    onSelectWallet: (String) -> Unit,
    onAddWallet: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.75f)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                items(wallets, key = { it.id }) { wallet ->
                    val isSelected = wallet.id == selectedWalletId
                    val accent = quotaAccentColor(wallet.health)
                    Surface(
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                onSelectWallet(wallet.id)
                                onDismiss()
                            }
                            .alpha(if (wallet.quota.isExhausted && wallet.apiKeyStatus == ApiKeyStatus.LINKED) 0.68f else 1f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            RadioButton(selected = isSelected, onClick = {
                                onSelectWallet(wallet.id)
                                onDismiss()
                            })
                            WalletAvatar(emoji = wallet.avatarEmoji, colorHex = wallet.avatarColorHex, size = 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(wallet.nickname, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = middleEllipsis(wallet.address, 6, 4),
                                    style = MonoSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = wallet.shortCounter,
                                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.Bold,
                                    color = accent
                                )
                                Text(
                                    text = when {
                                        wallet.apiKeyStatus != ApiKeyStatus.LINKED -> wallet.apiKeyStatus.label
                                        wallet.quota.isExhausted -> wallet.quota.budgetResetsInSecs?.let { "Resets ${formatResetDuration(it)}" } ?: "Exhausted"
                                        !wallet.quota.isLoaded -> "Quota unavailable"
                                        else -> "left"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = {
                    onDismiss()
                    onAddWallet()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp, top = 8.dp)
                    .height(50.dp)
                    .testTag("switcher_add_wallet_button")
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add wallet")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkApiKeySheet(
    wallet: WalletAccount,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var apiKey by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WalletAvatar(emoji = wallet.avatarEmoji, colorHex = wallet.avatarColorHex, size = 34.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = if (wallet.apiKeyStatus == ApiKeyStatus.REFUSED) "Replace API key" else "Link Pons API key",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "${wallet.nickname} · ${middleEllipsis(wallet.address, 6, 4)}",
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = "Create the key on ponsfamily.com by signing in with this wallet. It is shown only once there.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("Paste Pons API key") },
                placeholder = { Text("pons_live_…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { onSave(apiKey) },
                enabled = apiKey.trim().length >= 8,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Link key & check limits")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddWalletSheet(
    defaultNickname: String,
    existingAddresses: Set<String>,
    onAddWallet: (
        nickname: String,
        address: String,
        importType: WalletImportType,
        wordCount: Int,
        avatarEmoji: String,
        avatarColorHex: Long,
        secretPreview: String,
        rawSecretForVault: String,
        derivedPrivateKeyHex: String,
        optionalApiKey: String
    ) -> Unit,
    onOpenExisting: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val sc = LocalStatusColors.current

    var mode by remember { mutableIntStateOf(0) } // 0 = Seed phrase, 1 = Private key
    var wordCount by remember { mutableIntStateOf(12) }
    var words by remember(wordCount) { mutableStateOf(List(wordCount) { "" }) }
    var focusedWordIdx by remember { mutableIntStateOf(0) }
    var privateKeyInput by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf(defaultNickname) }
    var selectedEmoji by remember { mutableStateOf(Bip39Helper.walletAvatarEmojis.first()) }
    var selectedColor by remember { mutableStateOf(Bip39Helper.walletAvatarColors.first()) }
    var apiKey by remember { mutableStateOf("") }

    val seedValidation = remember(words, wordCount) {
        if (words.all { it.isBlank() }) null else Bip39Helper.validateSeed(words, wordCount)
    }
    val pkValidation = remember(privateKeyInput) {
        if (privateKeyInput.isBlank()) null else Bip39Helper.validatePrivateKey(privateKeyInput)
    }

    val derivedAddress = if (mode == 0) seedValidation?.derivedAddress else pkValidation?.derivedAddress
    val derivedPrivateKeyHex = if (mode == 0) seedValidation?.derivedPrivateKeyHex else pkValidation?.normalizedPrivateKeyHex
    val isDuplicate = derivedAddress != null && existingAddresses.any { it.equals(derivedAddress, ignoreCase = true) }
    val canSave = derivedAddress != null && derivedPrivateKeyHex != null && !isDuplicate

    val currentWordPrefix = words.getOrNull(focusedWordIdx).orEmpty()
    val suggestions = remember(currentWordPrefix, mode) {
        if (mode == 0 && currentWordPrefix.length >= 2) Bip39Helper.suggest(currentWordPrefix, 4) else emptyList()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Add wallet", style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            // Mode toggle
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == 0,
                    onClick = { mode = 0 },
                    label = { Text("Seed phrase") },
                    modifier = Modifier.testTag("import_mode_seed")
                )
                FilterChip(
                    selected = mode == 1,
                    onClick = { mode = 1 },
                    label = { Text("Private key") },
                    modifier = Modifier.testTag("import_mode_pk")
                )
            }

            if (mode == 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = wordCount == 12, onClick = { wordCount = 12 }, label = { Text("12 words") })
                        FilterChip(selected = wordCount == 24, onClick = { wordCount = 24 }, label = { Text("24 words") })
                    }
                    TextButton(
                        onClick = {
                            val pasted = clipboard.getText()?.text.orEmpty()
                            val tokens = pasted.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                            if (tokens.size == 24 && wordCount != 24) {
                                wordCount = 24
                            }
                            if (tokens.isNotEmpty()) {
                                val nextLen = if (tokens.size >= 24) 24 else wordCount
                                words = List(nextLen) { idx -> tokens.getOrNull(idx)?.lowercase().orEmpty() }
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Paste whole phrase")
                    }
                }

                // Autocomplete suggestion strip for active word
                if (suggestions.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(suggestions) { sugg ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    words = words.toMutableList().apply { set(focusedWordIdx, sugg) }
                                    if (focusedWordIdx < words.lastIndex) focusedWordIdx += 1
                                },
                                label = { Text(sugg) }
                            )
                        }
                    }
                }

                // Numbered word grid
                val gridHeight = if (wordCount == 12) 230.dp else 300.dp
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(gridHeight)
                ) {
                    itemsIndexed(words) { idx, word ->
                        val isInvalid = seedValidation?.invalidIndices?.contains(idx) == true
                        OutlinedTextField(
                            value = word,
                            onValueChange = { raw ->
                                focusedWordIdx = idx
                                val clean = raw.lowercase().filter { it.isLetter() }
                                words = words.toMutableList().apply { set(idx, clean) }
                            },
                            label = { Text("${idx + 1}", style = MaterialTheme.typography.labelSmall) },
                            isError = isInvalid,
                            singleLine = true,
                            textStyle = MonoSmallStyle,
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                }

                // Read-only MetaMask derivation path
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Path m/44'/60'/0'/0/0 (MetaMask default, account 1)",
                        style = MonoSmallStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                seedValidation?.errorMessage?.let { err ->
                    Surface(
                        color = sc.failedContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = sc.failed, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(err, style = MaterialTheme.typography.bodySmall, color = sc.onFailedContainer)
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = privateKeyInput,
                    onValueChange = { privateKeyInput = it },
                    label = { Text("Private key (64 hex chars, with or without 0x)") },
                    placeholder = { Text("0x…") },
                    isError = pkValidation?.isValid == false && pkValidation.errorMessage != null,
                    supportingText = {
                        pkValidation?.errorMessage?.let { Text(it) }
                    },
                    minLines = 2,
                    textStyle = MonoSmallStyle,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Derived address preview / Duplicate alert
            if (derivedAddress != null) {
                Surface(
                    color = if (isDuplicate) sc.pendingContainer else sc.confirmedContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (isDuplicate) Icons.Outlined.ErrorOutline else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (isDuplicate) sc.pending else sc.confirmed,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (isDuplicate) "This wallet is already added" else "Derived address",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isDuplicate) sc.onPendingContainer else sc.onConfirmedContainer
                                )
                                Text(
                                    text = middleEllipsis(derivedAddress, 10, 8),
                                    style = MonoSmallStyle,
                                    color = if (isDuplicate) sc.onPendingContainer else sc.onConfirmedContainer
                                )
                            }
                        }
                        if (isDuplicate) {
                            TextButton(onClick = { onOpenExisting(derivedAddress) }) {
                                Text("Open")
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // Nickname + Avatar
            OutlinedTextField(
                value = nickname,
                onValueChange = { nickname = it.take(24) },
                label = { Text("Nickname") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Text("Avatar", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Bip39Helper.walletAvatarEmojis) { emoji ->
                    val picked = emoji == selectedEmoji
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(if (picked) Color(selectedColor).copy(alpha = 0.28f) else MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                width = if (picked) 2.dp else 0.dp,
                                color = if (picked) Color(selectedColor) else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { selectedEmoji = emoji },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(emoji, fontSize = 19.sp)
                    }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(Bip39Helper.walletAvatarColors) { hex ->
                    val picked = hex == selectedColor
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(hex))
                            .border(
                                width = if (picked) 2.5.dp else 0.dp,
                                color = if (picked) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { selectedColor = hex }
                    )
                }
            }

            // Optional Pons API key
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("Pons API key (optional — can add later)") },
                placeholder = { Text("pons_live_…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    val addr = derivedAddress ?: return@Button
                    val pkHex = derivedPrivateKeyHex ?: return@Button
                    val preview = if (mode == 0) {
                        "•••• •••• •••• •••• ($wordCount words)"
                    } else {
                        "0x•••• •••• •••• •••• ${pkHex.takeLast(4)}"
                    }
                    val rawSecret = if (mode == 0) {
                        words.joinToString(" ") { it.trim().lowercase() }
                    } else {
                        "0x$pkHex"
                    }
                    onAddWallet(
                        nickname,
                        addr,
                        if (mode == 0) WalletImportType.SEED else WalletImportType.PRIVATE_KEY,
                        wordCount,
                        selectedEmoji,
                        selectedColor,
                        preview,
                        rawSecret,
                        pkHex,
                        apiKey
                    )
                },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_new_wallet_button")
            ) {
                Text("Save wallet", fontWeight = FontWeight.Bold)
            }
        }
    }
}
