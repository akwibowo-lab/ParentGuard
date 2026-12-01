package id.parentguard.admin.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.parentguard.admin.BuildConfig
import id.parentguard.admin.R
import id.parentguard.admin.ui.theme.NewsreaderFamily
import id.parentguard.admin.ui.theme.PgRadius
import id.parentguard.admin.ui.theme.PgTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class BadgeTone { SUCCESS, WARNING, DANGER, NEUTRAL }

@Composable
fun PgBrandBar(
    onOpenDrawer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PgTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = c.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_parentguard_admin_logo),
                        contentDescription = "Logo ParentGuard Admin",
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = c.text, fontWeight = FontWeight.Medium)) {
                                append("ParentGuard ")
                            }
                            withStyle(SpanStyle(color = c.brandAdminText, fontWeight = FontWeight.Medium)) {
                                append("Admin")
                            }
                        },
                        fontFamily = NewsreaderFamily,
                        fontSize = 19.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                        .clip(PgRadius.iconBoxShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Buka menu navigasi",
                            onClick = onOpenDrawer,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Menu,
                        contentDescription = "Menu navigasi",
                        tint = c.text,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = c.line)
        }
    }
}

@Composable
fun PgHeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = PgTheme.colors
    Surface(
        modifier = modifier
            .size(44.dp)
            .clip(PgRadius.iconBoxShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = PgRadius.iconBoxShape,
        color = c.surface,
        border = BorderStroke(1.dp, c.line),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) c.text else c.textMuted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
fun PgPageHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val c = PgTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(c.surfaceAlt),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                PgHeaderIconButton(
                    icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = "Kembali",
                    onClick = onBack,
                )
                Spacer(Modifier.width(12.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = c.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions()
            }
        }
        HorizontalDivider(thickness = 1.dp, color = c.line)
    }
}

@Composable
fun PgDrawerContent(
    userName: String,
    currentRoute: String?,
    onSelectTab: (String) -> Unit,
    onOpenThemeSettings: () -> Unit,
    onOpenOta: () -> Unit,
    onOpenPairNew: () -> Unit,
    onOpenAbout: () -> Unit,
    onLogout: () -> Unit,
) {
    val c = PgTheme.colors
    Column(
        modifier = Modifier
            .width(300.dp)
            .fillMaxHeight()
            .background(c.surfaceAlt)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_parentguard_admin_logo),
                    contentDescription = "Logo ParentGuard Admin",
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "ParentGuard",
                        fontFamily = NewsreaderFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 20.sp,
                        color = c.text,
                    )
                    Text(
                        text = userName.ifBlank { "Orang Tua" },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            DrawerMenuItem(
                label = "Perangkat",
                selected = currentRoute == "devices",
                onClick = { onSelectTab("devices") },
            )
            DrawerMenuItem(
                label = "Permintaan",
                selected = currentRoute == "requests",
                onClick = { onSelectTab("requests") },
            )
            DrawerMenuItem(
                label = "Pengaturan",
                selected = currentRoute == "settings",
                onClick = { onSelectTab("settings") },
            )

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(thickness = 1.dp, color = c.line)
            Spacer(Modifier.height(10.dp))

            DrawerMenuItem(
                label = "Tampilan tema",
                selected = false,
                onClick = onOpenThemeSettings,
            )
            DrawerMenuItem(
                label = "Pembaruan aplikasi anak (OTA)",
                selected = false,
                onClick = onOpenOta,
            )
            DrawerMenuItem(
                label = "Hubungkan HP baru",
                selected = false,
                onClick = onOpenPairNew,
            )
            DrawerMenuItem(
                label = "Tentang · v${BuildConfig.VERSION_NAME}",
                selected = false,
                onClick = onOpenAbout,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PgRadius.buttonShape)
                .defaultMinSize(minHeight = 46.dp)
                .clickable(role = Role.Button, onClick = onLogout)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = "Keluar dari akun",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = c.dangerText,
            )
        }
    }
}

@Composable
private fun DrawerMenuItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val c = PgTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(PgRadius.buttonShape)
            .background(if (selected) c.accentSoft else Color.Transparent)
            .defaultMinSize(minHeight = 46.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (selected) c.onAccentSoft else c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun PgBottomNav(
    currentTab: String,
    alertBadgeCount: Int = 0,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PgTheme.colors
    val items = listOf(
        Triple("home", "Beranda", Icons.Outlined.Home),
        Triple("apps", "Aplikasi", Icons.Outlined.GridView),
        Triple("schedule", "Jadwal", Icons.Outlined.Schedule),
        Triple("alerts", "Peringatan", Icons.Outlined.Notifications),
        Triple("account", "Akun", Icons.Outlined.PersonOutline),
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = c.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column {
            HorizontalDivider(thickness = 1.dp, color = c.line)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .height(68.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                items.forEach { (tabId, label, icon) ->
                    val selected = currentTab == tabId
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(PgRadius.buttonShape)
                            .clickable(role = Role.Tab, onClick = { onNavigate(tabId) })
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(52.dp)
                                .height(30.dp)
                                .clip(PgRadius.pillShape)
                                .background(if (selected) c.accentSoft else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = if (selected) c.accent else c.textMuted,
                                modifier = Modifier.size(22.dp),
                            )
                            if (tabId == "alerts" && alertBadgeCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = (-4).dp, y = (-2).dp)
                                        .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                                        .clip(PgRadius.pillShape)
                                        .background(Color(0xFFB42318))
                                        .padding(horizontal = 5.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (alertBadgeCount > 99) "99+" else alertBadgeCount.toString(),
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) c.accent else c.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PgSectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    val c = PgTheme.colors
    Text(
        text = text.uppercase(Locale.getDefault()),
        style = MaterialTheme.typography.labelSmall,
        color = c.textMuted,
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

@Composable
fun PgCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = PgTheme.colors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clip(PgRadius.cardShape).clickable(onClick = onClick) else it },
        shape = PgRadius.cardShape,
        color = c.surface,
        border = BorderStroke(1.dp, c.line),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun PgSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    PgCard(modifier = modifier, content = content)
}

@Composable
fun PgListGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    PgCard(modifier = modifier, content = content)
}

@Composable
fun StatusBadge(
    label: String,
    tone: BadgeTone,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val c = PgTheme.colors
    val (bg, fg, defaultIcon) = when (tone) {
        BadgeTone.SUCCESS -> Triple(c.accentSoft, c.accent, Icons.Outlined.CheckCircle)
        BadgeTone.WARNING -> Triple(c.warnBg, c.warnText, Icons.Outlined.WarningAmber)
        BadgeTone.DANGER -> Triple(c.dangerBg, c.dangerText, Icons.Outlined.ErrorOutline)
        BadgeTone.NEUTRAL -> Triple(c.keyBg, c.textMuted, Icons.Outlined.Info)
    }

    Row(
        modifier = modifier
            .clip(PgRadius.pillShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon ?: defaultIcon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun PgStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    containerColor: Color = PgTheme.colors.keyBg,
    labelColor: Color = PgTheme.colors.textMuted,
    valueColor: Color = PgTheme.colors.text,
) {
    Column(
        modifier = modifier
            .clip(PgRadius.inputShape)
            .background(containerColor)
            .padding(12.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
        )
    }
}

@Composable
fun PgInfoBanner(
    text: String,
    tone: BadgeTone = BadgeTone.WARNING,
    icon: ImageVector = Icons.Outlined.Info,
    modifier: Modifier = Modifier,
) {
    val c = PgTheme.colors
    val (bg, fg) = when (tone) {
        BadgeTone.SUCCESS -> c.accentSoft to c.accent
        BadgeTone.WARNING -> c.warnBg to c.warnText
        BadgeTone.DANGER -> c.dangerBg to c.dangerText
        BadgeTone.NEUTRAL -> c.keyBg to c.textMuted
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(20.dp),
        )
        Text(
            text = text,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = fg,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun PgRowItem(
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    leadingIcon: ImageVector? = null,
    titleColor: Color? = null,
    showDivider: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val c = PgTheme.colors
    val rowModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 56.dp)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }
        .padding(horizontal = 16.dp, vertical = 14.dp)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = rowModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leadingIcon != null) {
                    Icon(
                        imageVector = leadingIcon,
                        contentDescription = null,
                        tint = titleColor ?: c.textMuted,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = titleColor ?: c.text,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textMuted,
                        )
                    }
                }
            }

            if (trailingContent != null) {
                Spacer(Modifier.width(12.dp))
                trailingContent()
            } else if (trailingText != null || onClick != null) {
                Spacer(Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (trailingText != null) {
                        Text(
                            text = trailingText,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textMuted,
                        )
                    }
                    if (onClick != null) {
                        if (trailingText != null) Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = c.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = c.line,
            )
        }
    }
}

@Composable
fun <T> PgSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PgTheme.colors
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = PgRadius.segmentedTrackShape,
        color = c.keyBg,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(PgRadius.inputShape)
                        .clickable(role = Role.Tab, onClick = { onSelect(value) }),
                    shape = PgRadius.inputShape,
                    color = if (isSelected) c.surface else Color.Transparent,
                    shadowElevation = if (isSelected) 1.dp else 0.dp,
                    tonalElevation = 0.dp,
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = if (isSelected) c.accent else c.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PgFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PgTheme.colors
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(PgRadius.pillShape)
            .clickable(role = Role.Tab, onClick = onClick),
        shape = PgRadius.pillShape,
        color = if (selected) c.accent else c.surface,
        border = BorderStroke(1.dp, if (selected) c.accent else c.line),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (selected) c.onAccent else c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun PgSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    val c = PgTheme.colors
    val trackColor by animateColorAsState(
        targetValue = if (checked) c.accent else c.keyBg,
        label = "switchTrack",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) c.onAccent else c.textMuted,
        label = "switchThumb",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 25.dp else 3.dp,
        label = "switchThumbOffset",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = 44.dp)
            .semantics {
                if (!contentDescription.isNullOrBlank()) {
                    this.contentDescription = contentDescription
                }
            }
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(52.dp)
                .height(30.dp)
                .clip(CircleShape)
                .background(trackColor)
                .border(
                    width = 1.dp,
                    color = if (checked) c.accent else c.line,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(thumbColor),
            )
        }
    }
}

@Composable
fun PgPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val c = PgTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = PgRadius.buttonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = c.accent,
            contentColor = c.onAccent,
            disabledContainerColor = c.neutralBg,
            disabledContentColor = c.textMuted,
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = c.onAccent,
            )
        } else {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun PgGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val c = PgTheme.colors
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = PgRadius.buttonShape,
        border = BorderStroke(1.dp, if (danger) c.dangerBg else c.line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = c.surface,
            contentColor = if (danger) c.dangerText else c.text,
            disabledContentColor = c.textMuted,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun PgInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingIcon: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val c = PgTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = c.textMuted,
            )
            Spacer(Modifier.height(6.dp))
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.textMuted,
                )
            },
            singleLine = singleLine,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            shape = PgRadius.inputShape,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.text),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = c.bg,
                unfocusedContainerColor = c.bg,
                focusedBorderColor = c.accent,
                unfocusedBorderColor = c.line,
                cursorColor = c.accent,
                focusedTextColor = c.text,
                unfocusedTextColor = c.text,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PgBottomSheet(
    onDismissRequest: () -> Unit,
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = PgTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = PgRadius.sheetShape,
        containerColor = c.sheet,
        contentColor = c.text,
        scrimColor = c.scrim,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(c.inputBorder),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = c.text,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.textMuted,
                )
            }
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
fun PgLoadingState(
    message: String,
    modifier: Modifier = Modifier,
) {
    val c = PgTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(
                color = c.accent,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(32.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = c.textMuted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun PgEmptyState(
    title: String,
    description: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
) {
    val c = PgTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (icon != null) {
                Surface(
                    modifier = Modifier.size(56.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = c.surface,
                    border = BorderStroke(1.dp, c.line),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = c.accent,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = c.text,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = c.textMuted,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(20.dp))
                PgPrimaryButton(
                    text = actionLabel,
                    onClick = onAction,
                    modifier = Modifier.width(168.dp),
                )
            }
        }
    }
}

@Composable
fun PgErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PgTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Gagal memuat data",
                style = MaterialTheme.typography.headlineSmall,
                color = c.dangerText,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = c.textMuted,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            PgGhostButton(
                text = "Coba Lagi",
                onClick = onRetry,
                modifier = Modifier.width(168.dp),
            )
        }
    }
}

private val readableDateFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale("id", "ID"))

fun formatReadableTimestamp(raw: String?): String {
    if (raw.isNullOrBlank()) return "-"
    return try {
        val instant = Instant.parse(raw)
        readableDateFormatter.format(instant.atZone(ZoneId.systemDefault()))
    } catch (_: Exception) {
        raw.replace("T", " ").substringBefore(".").take(16)
    }
}
