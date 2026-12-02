package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MonetizationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults.SecondaryIndicator
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AimAssistLevel
import com.example.data.BallThemeItem
import com.example.data.BotDifficulty
import com.example.data.CueStickItem
import com.example.data.ShopCatalog
import com.example.data.TableThemeItem
import com.example.data.UserProfileState
import com.example.data.toComposeColor
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardSurface
import com.example.ui.theme.CardSurfaceElevated
import com.example.ui.theme.CyanAccent
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.GoldAccent
import com.example.ui.theme.GoldBright
import com.example.ui.theme.IvoryText
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.MutedSage
import com.example.ui.theme.VoidBlack

@Composable
fun ShopScreen(
    userProfile: UserProfileState,
    onBack: () -> Unit,
    onBuyOrEquipCue: (CueStickItem) -> Unit,
    onBuyOrEquipBallTheme: (BallThemeItem) -> Unit,
    onBuyOrEquipTable: (TableThemeItem) -> Unit
) {
    BackHandler(onBack = onBack)
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Tayoqchalar", "Toʻplar rangi", "Stollar")

    SubScreenScaffold(
        title = "Doʻkon",
        onBack = onBack,
        trailingAction = {
            Surface(
                shape = RoundedCornerShape(50),
                color = CardSurfaceElevated,
                border = BorderStroke(1.dp, GoldAccent.copy(0.6f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.MonetizationOn, contentDescription = null, tint = GoldBright, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        "${userProfile.coins}",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        color = GoldBright
                    )
                }
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = CardSurface,
                contentColor = IvoryText,
                indicator = { tabPositions ->
                    SecondaryIndicator(
                        Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                        color = EmeraldPrimary
                    )
                },
                modifier = Modifier.clip(RoundedCornerShape(14.dp))
            ) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selectedTab == idx) EmeraldPrimary else MutedSage
                            )
                        }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (selectedTab) {
                    0 -> items(ShopCatalog.cues) { cue ->
                        val unlocked = cue.id in userProfile.unlockedCues
                        val equipped = cue.id == userProfile.equippedCueId
                        ShopItemCard(
                            title = cue.nameUz,
                            description = cue.descriptionUz,
                            price = cue.price,
                            unlocked = unlocked,
                            equipped = equipped,
                            canAfford = userProfile.coins >= cue.price,
                            onAction = { onBuyOrEquipCue(cue) },
                            preview = { CuePreviewStrip(cue) }
                        )
                    }
                    1 -> items(ShopCatalog.ballThemes) { theme ->
                        val unlocked = theme.id in userProfile.unlockedBallThemes
                        val equipped = theme.id == userProfile.equippedBallThemeId
                        ShopItemCard(
                            title = theme.nameUz,
                            description = theme.descriptionUz,
                            price = theme.price,
                            unlocked = unlocked,
                            equipped = equipped,
                            canAfford = userProfile.coins >= theme.price,
                            onAction = { onBuyOrEquipBallTheme(theme) },
                            preview = { BallThemePreviewStrip(theme) }
                        )
                    }
                    else -> items(ShopCatalog.tableThemes) { table ->
                        val unlocked = table.id in userProfile.unlockedTables
                        val equipped = table.id == userProfile.equippedTableId
                        ShopItemCard(
                            title = table.nameUz,
                            description = table.descriptionUz,
                            price = table.price,
                            unlocked = unlocked,
                            equipped = equipped,
                            canAfford = userProfile.coins >= table.price,
                            onAction = { onBuyOrEquipTable(table) },
                            preview = { TablePreviewStrip(table) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShopItemCard(
    title: String,
    description: String,
    price: Int,
    unlocked: Boolean,
    equipped: Boolean,
    canAfford: Boolean,
    onAction: () -> Unit,
    preview: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardSurfaceElevated,
        border = BorderStroke(1.dp, if (equipped) EmeraldPrimary else BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            preview()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = IvoryText)
                    Text(description, style = MaterialTheme.typography.bodyMedium, color = MutedSage, maxLines = 2)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onAction,
                    enabled = unlocked || canAfford,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = when {
                            equipped -> EmeraldPrimary.copy(alpha = 0.22f)
                            unlocked -> CyanAccent
                            else -> GoldAccent
                        },
                        contentColor = if (equipped) EmeraldPrimary else VoidBlack
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    when {
                        equipped -> {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Tanlangan")
                        }
                        unlocked -> Text("Tanlash")
                        else -> {
                            Icon(Icons.Rounded.MonetizationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("$price")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CuePreviewStrip(cue: CueStickItem) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
    ) {
        val h = size.height
        val w = size.width
        val cy = h / 2f
        drawRoundRect(
            color = cue.buttColorHex.toComposeColor(),
            topLeft = Offset(0f, cy - 6f),
            size = Size(w * 0.36f, 12f),
            cornerRadius = CornerRadius(6f, 6f)
        )
        drawRect(
            color = cue.accentColorHex.toComposeColor(),
            topLeft = Offset(w * 0.36f, cy - 5f),
            size = Size(w * 0.04f, 10f)
        )
        drawRect(
            color = cue.shaftColorHex.toComposeColor(),
            topLeft = Offset(w * 0.40f, cy - 4f),
            size = Size(w * 0.54f, 8f)
        )
        drawRect(
            color = Color(0xFFF5F3EC),
            topLeft = Offset(w * 0.94f, cy - 3.5f),
            size = Size(w * 0.035f, 7f)
        )
        drawRect(
            color = Color(0xFF38BDF8),
            topLeft = Offset(w * 0.975f, cy - 3.5f),
            size = Size(w * 0.025f, 7f)
        )
    }
}

@Composable
private fun BallThemePreviewStrip(theme: BallThemeItem) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val previewColors = listOf(theme.cueBallHex) + theme.groupColorsHex.take(5) + listOf(theme.eightBallHex)
        previewColors.forEach { hex ->
            val base = hex.toComposeColor()
            Canvas(modifier = Modifier.size(26.dp)) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.85f), base, Color.Black.copy(alpha = 0.72f)),
                        center = Offset(size.width * 0.35f, size.height * 0.32f),
                        radius = size.width * 0.65f
                    )
                )
            }
        }
    }
}

@Composable
private fun TablePreviewStrip(table: TableThemeItem) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(table.woodFrameHex.toComposeColor())
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(5.dp))
                .background(table.feltMainHex.toComposeColor())
        )
    }
}

@Composable
fun SettingsScreen(
    userProfile: UserProfileState,
    onBack: () -> Unit,
    onToggleSound: (Boolean) -> Unit,
    onToggleVibration: (Boolean) -> Unit,
    onSelectBotDifficulty: (BotDifficulty) -> Unit,
    onSelectAimAssist: (AimAssistLevel) -> Unit
) {
    BackHandler(onBack = onBack)
    SubScreenScaffold(title = "Sozlamalar", onBack = onBack) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SettingsToggleCard(
                    title = "Ovoz effektlari",
                    subtitle = "Toʻplar toʻqnashuvi, tayoq zarbasi va luza ovozlari",
                    checked = userProfile.soundEnabled,
                    onCheckedChange = onToggleSound,
                    modifier = Modifier.testTag("sound_toggle")
                )

                SettingsToggleCard(
                    title = "Vibratsiya",
                    subtitle = "Kuchli zarba va toʻp kiritilganda tebranish",
                    checked = userProfile.vibrationEnabled,
                    onCheckedChange = onToggleVibration,
                    modifier = Modifier.testTag("vibration_toggle")
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CardSurfaceElevated,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Bot darajasi", style = MaterialTheme.typography.titleMedium, color = IvoryText)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BotDifficulty.entries.forEach { diff ->
                                FilterChip(
                                    selected = userProfile.botDifficulty == diff,
                                    onClick = { onSelectBotDifficulty(diff) },
                                    label = { Text(diff.labelUz) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = EmeraldPrimary,
                                        selectedLabelColor = VoidBlack,
                                        labelColor = IvoryText
                                    )
                                )
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = CardSurfaceElevated,
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Nishonga olish chizigʻi", style = MaterialTheme.typography.titleMedium, color = IvoryText)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AimAssistLevel.entries.forEach { level ->
                                FilterChip(
                                    selected = userProfile.aimAssistLevel == level,
                                    onClick = { onSelectAimAssist(level) },
                                    label = { Text(level.labelUz) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CyanAccent,
                                        selectedLabelColor = VoidBlack,
                                        labelColor = IvoryText
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = CardSurfaceElevated,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = IvoryText)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MutedSage)
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = VoidBlack,
                    checkedTrackColor = EmeraldPrimary
                )
            )
        }
    }
}
