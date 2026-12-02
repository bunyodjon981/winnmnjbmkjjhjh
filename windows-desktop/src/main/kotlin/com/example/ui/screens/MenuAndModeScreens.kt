package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MonetizationOn
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.UserProfileState
import com.example.network.LobbyNetworkState
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.DeepLounge
import com.example.ui.theme.EmeraldDark
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBright
import com.example.ui.theme.IvoryText
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MutedSage
import com.example.ui.theme.OutfitFamily
import com.example.ui.theme.VoidBlack
import javax.imageio.ImageIO

private fun loadHeroImageBitmap(): ImageBitmap? = runCatching {
    val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("img_menu_hero.jpg")
        ?: object {}.javaClass.classLoader.getResourceAsStream("img_menu_hero.jpg")
        ?: return null
    stream.use { ImageIO.read(it)?.toComposeImageBitmap() }
}.getOrNull()

@Composable
fun MainMenuScreen(
    userProfile: UserProfileState,
    onEditDeviceOrPromo: (String) -> Unit,
    onPlayClick: () -> Unit,
    onShopClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    var showDeviceDialog by remember { mutableStateOf(false) }
    val heroBitmap = remember { loadHeroImageBitmap() }

    Box(modifier = Modifier.fillMaxSize()) {
        if (heroBitmap != null) {
            Image(
                bitmap = heroBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to VoidBlack.copy(alpha = 0.88f),
                        0.5f to DeepLounge.copy(alpha = 0.72f),
                        1.0f to VoidBlack.copy(alpha = 0.90f)
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 14.dp)
        ) {
            // Top bar: Left = Device Name, Right = Coin Balance
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = CardSurface.copy(alpha = 0.90f),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier
                        .testTag("device_name_button")
                        .clip(RoundedCornerShape(50))
                        .clickable { showDeviceDialog = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhoneAndroid,
                            contentDescription = "Qurilma nomi",
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = userProfile.deviceName,
                            style = MaterialTheme.typography.labelLarge,
                            color = IvoryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Tahrirlash",
                            tint = MutedSage,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = CardSurface.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.6f)),
                    modifier = Modifier.testTag("coin_balance_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MonetizationOn,
                            contentDescription = "Tanga balansi",
                            tint = GoldBright,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${userProfile.coins}",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = GoldBright
                        )
                    }
                }
            }

            // Landscape 2-column content area
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1.1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        color = EmeraldDark.copy(alpha = 0.8f),
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "PROFESSIONAL 3D KLUB",
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "BILLIARD 3D",
                        fontFamily = OutfitFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 42.sp,
                        color = IvoryText,
                        letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Realistik fizika • 6 kishigacha Wi-Fi • Turnir stoli",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedSage
                    )
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        color = CardSurface.copy(alpha = 0.78f),
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, BorderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${userProfile.winsCount}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = GoldBright
                                )
                                Text("Gʻalaba", style = MaterialTheme.typography.bodyMedium, color = MutedSage)
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(28.dp)
                                    .background(BorderSubtle)
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${userProfile.gamesPlayed}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = IvoryText
                                )
                                Text("Oʻyinlar", style = MaterialTheme.typography.bodyMedium, color = MutedSage)
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onPlayClick,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = VoidBlack
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(62.dp)
                            .testTag("play_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Oʻynash",
                            fontFamily = OutfitFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MenuSecondaryCard(
                            title = "Doʻkon",
                            subtitle = "Toʻp va tayoqlar",
                            icon = Icons.Rounded.ShoppingBag,
                            accent = GoldBright,
                            onClick = onShopClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("shop_button")
                        )
                        MenuSecondaryCard(
                            title = "Sozlamalar",
                            subtitle = "Ovoz va fizika",
                            icon = Icons.Rounded.Settings,
                            accent = CyanAccent,
                            onClick = onSettingsClick,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_button")
                        )
                    }
                }
            }
        }
    }

    if (showDeviceDialog) {
        DeviceNameAndBalanceDialog(
            currentName = userProfile.deviceName,
            onDismiss = { showDeviceDialog = false },
            onConfirm = { value ->
                onEditDeviceOrPromo(value)
                showDeviceDialog = false
            }
        )
    }
}

@Composable
private fun MenuSecondaryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardSurface.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(21.dp))
            }
            Text(title, style = MaterialTheme.typography.titleLarge, color = IvoryText)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MutedSage, maxLines = 1)
        }
    }
}

@Composable
private fun DeviceNameAndBalanceDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardSurfaceElevated,
        title = {
            Text("Qurilma nomi", style = MaterialTheme.typography.headlineMedium, color = IvoryText)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Wi-Fi oʻyinda koʻrinadigan ismingizni oʻzgartiring yoki bonus kod kiriting (masalan: balans_1000).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedSage
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text("Qurilma nomi / Kod") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = BorderSubtle,
                        focusedTextColor = IvoryText,
                        unfocusedTextColor = IvoryText
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onConfirm(text) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("device_name_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = VoidBlack),
                modifier = Modifier.testTag("save_device_name_button")
            ) {
                Text("Saqlash")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Bekor qilish", color = MutedSage)
            }
        }
    )
}

@Composable
fun PlayModeSelectScreen(
    onBack: () -> Unit,
    onPlayWithBot: () -> Unit,
    onPlayWithWifi: () -> Unit
) {
    SubScreenScaffold(title = "Oʻyin rejimini tanlang", onBack = onBack) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModeOptionCard(
                title = "Bot bilan oʻynash",
                description = "Bitta qurilmada sunʼiy intellekt botiga qarshi bellashing. Gʻalaba uchun +150 tanga!",
                icon = Icons.Rounded.SmartToy,
                accent = EmeraldPrimary,
                onClick = onPlayWithBot,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(0.82f)
                    .testTag("play_bot_button")
            )
            ModeOptionCard(
                title = "Wi-Fi bilan",
                description = "Bitta Wi-Fi yoki Hotspot orqali 2 tadan 6 tagacha doʻstingiz bilan navbatma-navbat oʻynang. Gʻalaba uchun +300 tanga!",
                icon = Icons.Rounded.Wifi,
                accent = GoldBright,
                onClick = onPlayWithWifi,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(0.82f)
                    .testTag("play_wifi_button")
            )
        }
    }
}

@Composable
fun WifiRoleSelectScreen(
    onBack: () -> Unit,
    onSelectHost: () -> Unit,
    onSelectWifiClient: () -> Unit
) {
    SubScreenScaffold(title = "Wi-Fi ulanish", onBack = onBack) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModeOptionCard(
                title = "Host",
                description = "Wi-Fi yoki Hotspot yoqilgan boʻlishi kerak. Xona ochiladi va IP manzilingiz koʻrinadi.",
                icon = Icons.Rounded.Router,
                accent = GoldBright,
                onClick = onSelectHost,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(0.82f)
                    .testTag("wifi_host_button")
            )
            ModeOptionCard(
                title = "Wi-Fi",
                description = "Host bergan IP manzilni kiritib, mavjud oʻyinga qoʻshiling (6 tagacha oʻyinchi).",
                icon = Icons.Rounded.Wifi,
                accent = CyanAccent,
                onClick = onSelectWifiClient,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(0.82f)
                    .testTag("wifi_join_button")
            )
        }
    }
}

@Composable
fun WifiHostLobbyScreen(
    lobbyState: LobbyNetworkState,
    onBack: () -> Unit,
    onRefreshIp: () -> Unit,
    onStartMatch: () -> Unit
) {
    SubScreenScaffold(title = "Host Xonasi", onBack = onBack) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardSurfaceElevated),
                    border = BorderStroke(1.dp, if (lobbyState.isNetworkActive) GoldAccent.copy(0.6f) else CrimsonError),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "IP MANZIL",
                                style = MaterialTheme.typography.labelMedium,
                                color = GoldBright
                            )
                            IconButton(onClick = onRefreshIp, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Yangilash", tint = IvoryText)
                            }
                        }

                        if (lobbyState.isNetworkActive && lobbyState.hostIpAddress.isNotBlank()) {
                            Text(
                                text = lobbyState.hostIpAddress,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 26.sp,
                                color = IvoryText,
                                modifier = Modifier.testTag("host_ip_text")
                            )
                            Text(
                                text = "Boshqa telefon va kompyuterlar Wi-Fi boʻlimida shu IP ni kiritsin",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MutedSage
                            )
                        } else {
                            Text(
                                text = lobbyState.errorText ?: "Hotspot yoki Wi-Fi yoqilmagan",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CrimsonError
                            )
                            OutlinedButton(
                                onClick = onRefreshIp,
                                border = BorderStroke(1.dp, EmeraldPrimary)
                            ) {
                                Text("Qayta tekshirish", color = EmeraldPrimary)
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (lobbyState.players.size < 2) {
                        Text(
                            text = "Kamida 2 ta qurilma ulanishi kerak (2–6 kishi).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = GoldBright
                        )
                    }
                    Button(
                        onClick = onStartMatch,
                        enabled = lobbyState.isNetworkActive && lobbyState.players.size >= 2,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = VoidBlack,
                            disabledContainerColor = CardSurface,
                            disabledContentColor = MutedSage
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("host_start_button")
                    ) {
                        Text(
                            text = "Boshlash (${lobbyState.players.size} oʻyinchi)",
                            fontFamily = OutfitFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Groups, contentDescription = null, tint = EmeraldPrimary)
                    Text(
                        text = "Ulangan oʻyinchilar (${lobbyState.players.size}/6)",
                        style = MaterialTheme.typography.titleLarge,
                        color = IvoryText
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(lobbyState.players) { index, player ->
                        LobbyPlayerRow(index = index + 1, name = player.name, isHost = player.isHost)
                    }
                }
            }
        }
    }
}

@Composable
fun WifiClientLobbyScreen(
    lobbyState: LobbyNetworkState,
    onBack: () -> Unit,
    onConnect: (String) -> Unit
) {
    var ipInput by remember { mutableStateOf("") }

    SubScreenScaffold(title = "Wi-Fi orqali ulanish", onBack = onBack) {
        if (!lobbyState.isConnected) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = CardSurfaceElevated),
                    border = BorderStroke(1.dp, BorderSubtle),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(0.68f)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "IP manzilni kiriting",
                            style = MaterialTheme.typography.titleLarge,
                            color = IvoryText
                        )
                        Text(
                            text = "Host ekranidagi IP manzilni yozing (masalan: 192.168.43.1)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedSage
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = ipInput,
                                onValueChange = { ipInput = it },
                                singleLine = true,
                                placeholder = { Text("192.168.43.1") },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = CyanAccent,
                                    unfocusedBorderColor = BorderSubtle,
                                    focusedTextColor = IvoryText,
                                    unfocusedTextColor = IvoryText
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { onConnect(ipInput) }),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("client_ip_input")
                            )
                            Button(
                                onClick = { onConnect(ipInput) },
                                enabled = !lobbyState.isConnecting && ipInput.isNotBlank(),
                                colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = VoidBlack),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("client_connect_button")
                            ) {
                                if (lobbyState.isConnecting) {
                                    CircularProgressIndicator(
                                        color = VoidBlack,
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.5.dp
                                    )
                                } else {
                                    Text(
                                        "Ulanish",
                                        fontFamily = OutfitFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                }
                            }
                        }

                        lobbyState.errorText?.let { err ->
                            Text(text = err, style = MaterialTheme.typography.bodyMedium, color = CrimsonError)
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = EmeraldDark.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, EmeraldPrimary),
                    modifier = Modifier.weight(0.9f)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Kirildi",
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                text = "Kirildi!",
                                style = MaterialTheme.typography.headlineMedium,
                                color = IvoryText,
                                modifier = Modifier.testTag("client_connected_badge")
                            )
                        }
                        Text(
                            text = "Host (${lobbyState.hostIpAddress}) oʻyinni boshlashini kuting...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MutedSage
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Groups, contentDescription = null, tint = CyanAccent)
                        Text(
                            text = "Xonadagi oʻyinchilar (${lobbyState.players.size}/6)",
                            style = MaterialTheme.typography.titleLarge,
                            color = IvoryText
                        )
                    }
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(lobbyState.players) { index, player ->
                            LobbyPlayerRow(index = index + 1, name = player.name, isHost = player.isHost)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LobbyPlayerRow(index: Int, name: String, isHost: Boolean) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardSurface,
        border = BorderStroke(1.dp, if (isHost) GoldAccent.copy(alpha = 0.5f) else BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(if (isHost) GoldAccent.copy(0.2f) else EmeraldPrimary.copy(0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$index",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        color = if (isHost) GoldBright else EmeraldPrimary
                    )
                }
                Text(text = name, style = MaterialTheme.typography.titleMedium, color = IvoryText)
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = if (isHost) GoldAccent.copy(0.2f) else CyanAccent.copy(0.15f)
            ) {
                Text(
                    text = if (isHost) "HOST" else "WI-FI",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isHost) GoldBright else CyanAccent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ModeOptionCard(
    title: String,
    description: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = CardSurfaceElevated,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.Start
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(12.dp))
            Text(title, style = MaterialTheme.typography.headlineMedium, color = IvoryText)
            Spacer(Modifier.height(6.dp))
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MutedSage)
        }
    }
}

@Composable
fun SubScreenScaffold(
    title: String,
    onBack: () -> Unit,
    trailingAction: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(DeepLounge, VoidBlack))
            )
            .safeDrawingPadding()
            .padding(horizontal = 22.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = onBack,
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = CardSurfaceElevated,
                        contentColor = IvoryText
                    ),
                    modifier = Modifier.size(44.dp),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Orqaga")
                }
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.headlineMedium, color = IvoryText)
            }
            trailingAction?.invoke()
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}
