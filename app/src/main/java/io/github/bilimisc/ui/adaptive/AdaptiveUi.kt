package io.github.bilimisc.ui.adaptive

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import io.github.bilimisc.config.MiscConfigState
import top.yukonga.miuix.kmp.basic.BasicComponent as MiuixBasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCardDefaults
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.SmallTitle as MiuixSmallTitle
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.preference.ArrowPreference as MiuixArrowPreference
import top.yukonga.miuix.kmp.preference.SliderPreference as MiuixSliderPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference as MiuixSwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference as MiuixWindowDropdownPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.window.WindowDialog as MiuixWindowDialog
import androidx.compose.material3.Icon as Md3Icon
import androidx.compose.material3.IconButton as Md3IconButton
import androidx.compose.material3.Scaffold as Md3Scaffold
import androidx.compose.material3.Slider as Md3Slider
import androidx.compose.material3.Switch as Md3Switch
import androidx.compose.material3.Text as Md3Text

enum class UiStyle {
    MIUIX,
    MATERIAL,
}

val LocalUiStyle = staticCompositionLocalOf { UiStyle.MIUIX }

private val BiliPinkSeed = Color(0xFFFB7299)

@Composable
fun AdaptiveTheme(
    state: MiscConfigState,
    content: @Composable () -> Unit,
) {
    val uiStyle = if (state.uiStyle == 1) UiStyle.MATERIAL else UiStyle.MIUIX
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()

    val colorMode = when (state.themeMode) {
        1 -> ColorSchemeMode.Light
        2 -> ColorSchemeMode.Dark
        3 -> ColorSchemeMode.MonetSystem
        4 -> ColorSchemeMode.MonetLight
        5 -> ColorSchemeMode.MonetDark
        else -> ColorSchemeMode.System
    }
    val seedColor: Color? = when (state.themeKeyColor) {
        1 -> BiliPinkSeed
        2 -> Color(0xFF38BDF8)
        3 -> Color(0xFF10B981)
        4 -> Color(0xFF8B5CF6)
        5 -> Color(0xFFF59E0B)
        else -> null
    }
    val colorSpec = when (state.themeColorSpec) {
        1 -> ThemeColorSpec.Spec2025
        else -> ThemeColorSpec.Spec2021
    }
    val paletteStyle = when (state.themePaletteStyle) {
        1 -> ThemePaletteStyle.Neutral
        2 -> ThemePaletteStyle.Vibrant
        3 -> ThemePaletteStyle.Expressive
        4 -> ThemePaletteStyle.Rainbow
        5 -> ThemePaletteStyle.FruitSalad
        6 -> ThemePaletteStyle.Monochrome
        7 -> ThemePaletteStyle.Fidelity
        8 -> ThemePaletteStyle.Content
        else -> ThemePaletteStyle.TonalSpot
    }

    val miuixController = remember(colorMode, seedColor, colorSpec, paletteStyle) {
        ThemeController(
            colorSchemeMode = colorMode,
            keyColor = seedColor,
            colorSpec = colorSpec,
            paletteStyle = paletteStyle,
        )
    }

    val isDarkForMd3 = when (state.themeMode) {
        1, 4 -> false
        2, 5 -> true
        else -> systemDark
    }
    val useDynamicWallpaper = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        (state.themeMode in 3..5 && state.themeKeyColor == 0 || state.themeMode in 0..2 && state.themeKeyColor == 0)

    val md3ColorScheme = remember(isDarkForMd3, useDynamicWallpaper, state.themeKeyColor) {
        if (useDynamicWallpaper && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (isDarkForMd3) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            buildSeedMd3ColorScheme(state.themeKeyColor, isDarkForMd3)
        }
    }

    CompositionLocalProvider(LocalUiStyle provides uiStyle) {
        MiuixTheme(controller = miuixController) {
            MaterialTheme(colorScheme = md3ColorScheme) {
                val bgColor = if (uiStyle == UiStyle.MATERIAL) {
                    MaterialTheme.colorScheme.background
                } else {
                    MiuixTheme.colorScheme.background
                }
                val isDark = bgColor.luminance() < 0.5f
                val view = LocalView.current
                SideEffect {
                    val window = (view.context as? Activity)?.window
                    if (window != null) {
                        window.decorView.setBackgroundColor(bgColor.toArgb())
                        WindowCompat.getInsetsController(window, view).apply {
                            isAppearanceLightStatusBars = !isDark
                            isAppearanceLightNavigationBars = !isDark
                        }
                    }
                }
                content()
            }
        }
    }
}

private fun buildSeedMd3ColorScheme(keyIndex: Int, dark: Boolean): ColorScheme {
    return when (keyIndex) {
        2 -> if (dark) {
            darkColorScheme(
                primary = Color(0xFF8CD0FF),
                onPrimary = Color(0xFF00344E),
                primaryContainer = Color(0xFF004B6F),
                onPrimaryContainer = Color(0xFFC8E7FF),
                secondary = Color(0xFFB7C9D8),
                onSecondary = Color(0xFF21323F),
                secondaryContainer = Color(0xFF384956),
                onSecondaryContainer = Color(0xFFD3E5F5),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF006494),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFCBE6FF),
                onPrimaryContainer = Color(0xFF001E30),
                secondary = Color(0xFF50606F),
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFD3E5F5),
                onSecondaryContainer = Color(0xFF0C1D29),
            )
        }
        3 -> if (dark) {
            darkColorScheme(
                primary = Color(0xFF6DDBB0),
                onPrimary = Color(0xFF003826),
                primaryContainer = Color(0xFF005139),
                onPrimaryContainer = Color(0xFF8AF8CB),
                secondary = Color(0xFFB3CCC0),
                onSecondary = Color(0xFF1F352C),
                secondaryContainer = Color(0xFF354B42),
                onSecondaryContainer = Color(0xFFCFE9DC),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF006C4D),
                onPrimary = Color.White,
                primaryContainer = Color(0xFF8AF8CB),
                onPrimaryContainer = Color(0xFF002115),
                secondary = Color(0xFF4C6358),
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFCFE9DC),
                onSecondaryContainer = Color(0xFF092017),
            )
        }
        4 -> if (dark) {
            darkColorScheme(
                primary = Color(0xFFCDBDFF),
                onPrimary = Color(0xFF351D75),
                primaryContainer = Color(0xFF4C358D),
                onPrimaryContainer = Color(0xFFE7DEFF),
                secondary = Color(0xFFCBC2DB),
                onSecondary = Color(0xFF332D41),
                secondaryContainer = Color(0xFF494458),
                onSecondaryContainer = Color(0xFFE7DEF8),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF644DA6),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFE7DEFF),
                onPrimaryContainer = Color(0xFF20045E),
                secondary = Color(0xFF615B71),
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFE7DEF8),
                onSecondaryContainer = Color(0xFF1D192B),
            )
        }
        5 -> if (dark) {
            darkColorScheme(
                primary = Color(0xFFFFBA4C),
                onPrimary = Color(0xFF442B00),
                primaryContainer = Color(0xFF624000),
                onPrimaryContainer = Color(0xFFFFDDB0),
                secondary = Color(0xFFDDC2A1),
                onSecondary = Color(0xFF3E2E16),
                secondaryContainer = Color(0xFF56442A),
                onSecondaryContainer = Color(0xFFFBDEBC),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF825500),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFFFDDB0),
                onPrimaryContainer = Color(0xFF291800),
                secondary = Color(0xFF6F5B40),
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFFBDEBC),
                onSecondaryContainer = Color(0xFF271904),
            )
        }
        else -> if (dark) {
            // Bili Sakura Pink MD3 Dark
            darkColorScheme(
                primary = Color(0xFFFFB0C8),
                onPrimary = Color(0xFF630A31),
                primaryContainer = Color(0xFF802247),
                onPrimaryContainer = Color(0xFFFFD9E3),
                secondary = Color(0xFFE3BDC6),
                onSecondary = Color(0xFF422931),
                secondaryContainer = Color(0xFF5B3F47),
                onSecondaryContainer = Color(0xFFFFD9E3),
            )
        } else {
            // Bili Sakura Pink MD3 Light
            lightColorScheme(
                primary = Color(0xFFB52B5C),
                onPrimary = Color.White,
                primaryContainer = Color(0xFFFFD9E3),
                onPrimaryContainer = Color(0xFF3E001C),
                secondary = Color(0xFF74565F),
                onSecondary = Color.White,
                secondaryContainer = Color(0xFFFFD9E3),
                onSecondaryContainer = Color(0xFF2B151C),
            )
        }
    }
}

/* ---------- Adaptive Color Helpers ---------- */

@Composable
fun appBackgroundColor(): Color =
    if (LocalUiStyle.current == UiStyle.MATERIAL) MaterialTheme.colorScheme.background
    else MiuixTheme.colorScheme.background

@Composable
fun appOnSurfaceColor(): Color =
    if (LocalUiStyle.current == UiStyle.MATERIAL) MaterialTheme.colorScheme.onSurface
    else MiuixTheme.colorScheme.onSurface

@Composable
fun appOnSurfaceVariantColor(): Color =
    if (LocalUiStyle.current == UiStyle.MATERIAL) MaterialTheme.colorScheme.onSurfaceVariant
    else MiuixTheme.colorScheme.onSurfaceVariantSummary

@Composable
fun appPrimaryColor(): Color =
    if (LocalUiStyle.current == UiStyle.MATERIAL) MaterialTheme.colorScheme.primary
    else MiuixTheme.colorScheme.primary

@Composable
fun appSurfaceContainerColor(): Color =
    if (LocalUiStyle.current == UiStyle.MATERIAL) MaterialTheme.colorScheme.surfaceContainerLow
    else MiuixTheme.colorScheme.surfaceContainer

@Composable
fun appSurfaceContainerHighColor(): Color =
    if (LocalUiStyle.current == UiStyle.MATERIAL) MaterialTheme.colorScheme.surfaceContainerHigh
    else MiuixTheme.colorScheme.surfaceContainerHigh

/* ---------- Adaptive Scaffold & TopAppBar ---------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdaptiveScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues, Modifier) -> Unit,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
        Md3Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                LargeTopAppBar(
                    title = {
                        Md3Text(
                            text = title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        if (onBack != null) {
                            Md3IconButton(onClick = onBack) {
                                Md3Icon(
                                    imageVector = MiuixIcons.Regular.Back,
                                    contentDescription = "返回",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    },
                    actions = actions,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { innerPadding ->
            content(innerPadding, Modifier.nestedScroll(scrollBehavior.nestedScrollConnection))
        }
    } else {
        val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
        MiuixScaffold(
            topBar = {
                MiuixTopAppBar(
                    title = title,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        if (onBack != null) {
                            MiuixIconButton(
                                onClick = onBack,
                                modifier = Modifier.padding(start = 12.dp),
                            ) {
                                MiuixIcon(
                                    imageVector = MiuixIcons.Regular.Back,
                                    contentDescription = "返回",
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    },
                    actions = actions,
                )
            },
        ) { innerPadding ->
            content(innerPadding, Modifier.nestedScroll(scrollBehavior.nestedScrollConnection))
        }
    }
}

/* ---------- Card & CardDefaults ---------- */

class AdaptiveCardColors(val color: Color)

object CardDefaults {
    @Composable
    fun defaultColors(color: Color = Color.Unspecified): AdaptiveCardColors =
        AdaptiveCardColors(color)
}

@Composable
fun Card(
    modifier: Modifier = Modifier,
    colors: AdaptiveCardColors? = null,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        val bg = colors?.color?.takeIf { it != Color.Unspecified }
            ?: MaterialTheme.colorScheme.surfaceContainerLow
        val shape = RoundedCornerShape(24.dp)
        if (onClick != null) {
            Surface(
                onClick = onClick,
                modifier = modifier,
                shape = shape,
                color = bg,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(insideMargin),
                    content = content,
                )
            }
        } else {
            Surface(
                modifier = modifier,
                shape = shape,
                color = bg,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(insideMargin),
                    content = content,
                )
            }
        }
    } else {
        val miuixColors = if (colors != null && colors.color != Color.Unspecified) {
            MiuixCardDefaults.defaultColors(color = colors.color)
        } else {
            MiuixCardDefaults.defaultColors()
        }
        if (onClick != null) {
            MiuixCard(
                modifier = modifier,
                colors = miuixColors,
                insideMargin = insideMargin,
                onClick = onClick,
                content = content,
            )
        } else {
            MiuixCard(
                modifier = modifier,
                colors = miuixColors,
                insideMargin = insideMargin,
                content = content,
            )
        }
    }
}

/* ---------- SmallTitle ---------- */

@Composable
fun SmallTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        Md3Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 8.dp),
        )
    } else {
        MiuixSmallTitle(text = text, modifier = modifier)
    }
}

/* ---------- ButtonDefaults & TextButton ---------- */

enum class AdaptiveButtonTone {
    DEFAULT,
    PRIMARY,
}

object ButtonDefaults {
    @Composable
    fun textButtonColorsPrimary(): AdaptiveButtonTone = AdaptiveButtonTone.PRIMARY
}

@Composable
fun TextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    colors: AdaptiveButtonTone = AdaptiveButtonTone.DEFAULT,
    enabled: Boolean = true,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        if (colors == AdaptiveButtonTone.PRIMARY) {
            Button(
                onClick = onClick,
                modifier = modifier.heightIn(min = 44.dp),
                enabled = enabled,
                shape = RoundedCornerShape(99.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Md3Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            FilledTonalButton(
                onClick = onClick,
                modifier = modifier.heightIn(min = 44.dp),
                enabled = enabled,
                shape = RoundedCornerShape(99.dp),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Md3Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        MiuixTextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = if (colors == AdaptiveButtonTone.PRIMARY) {
                MiuixButtonDefaults.textButtonColorsPrimary()
            } else {
                MiuixButtonDefaults.textButtonColors()
            },
        )
    }
}

/* ---------- TextField ---------- */

@Composable
fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    useLabelAsPlaceholder: Boolean = false,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            placeholder = if (label.isNotEmpty() && useLabelAsPlaceholder) {
                { Md3Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            } else null,
            label = if (label.isNotEmpty() && !useLabelAsPlaceholder) {
                { Md3Text(label) }
            } else null,
            singleLine = singleLine,
            maxLines = maxLines,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            shape = RoundedCornerShape(16.dp),
        )
    } else {
        MiuixTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            label = label,
            useLabelAsPlaceholder = useLabelAsPlaceholder,
            singleLine = singleLine,
            maxLines = maxLines,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
        )
    }
}

/* ---------- Switch & Slider ---------- */

@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        Md3Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            thumbContent = if (checked) {
                {
                    Md3Icon(
                        imageVector = MiuixIcons.Medium.Ok,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                }
            } else null,
        )
    } else {
        MiuixSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
    }
}

@Composable
fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        Md3Slider(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
        )
    } else {
        MiuixSlider(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
        )
    }
}

/* ---------- BasicComponent ---------- */

@Composable
fun BasicComponent(
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endActions: @Composable RowScope.() -> Unit = {},
    bottomAction: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    holdDownState: Boolean = false,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null && enabled) {
                        Modifier.clickable(onClick = onClick)
                    } else Modifier,
                )
                .alpha(if (enabled) 1f else 0.45f)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (startAction != null) {
                    startAction()
                    Spacer(modifier = Modifier.width(14.dp))
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (content != null) {
                        content()
                    } else {
                        if (!title.isNullOrEmpty()) {
                            Md3Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (!summary.isNullOrEmpty()) {
                            Md3Text(
                                text = summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.padding(start = 12.dp),
                    content = endActions,
                )
            }
            if (bottomAction != null) {
                Spacer(modifier = Modifier.height(6.dp))
                bottomAction()
            }
        }
    } else {
        if (content != null) {
            MiuixBasicComponent(
                modifier = modifier,
                startAction = startAction,
                endActions = endActions,
                bottomAction = bottomAction,
                enabled = enabled,
                onClick = onClick,
                holdDownState = holdDownState,
                content = content,
            )
        } else {
            MiuixBasicComponent(
                modifier = modifier,
                title = title,
                summary = summary,
                startAction = startAction,
                endActions = endActions,
                bottomAction = bottomAction,
                enabled = enabled,
                onClick = onClick,
                holdDownState = holdDownState,
            )
        }
    }
}

/* ---------- Preferences ---------- */

@Composable
fun SwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        BasicComponent(
            modifier = modifier,
            title = title,
            summary = summary,
            enabled = enabled,
            onClick = { onCheckedChange(!checked) },
            endActions = {
                Switch(
                    checked = checked,
                    onCheckedChange = onCheckedChange,
                    enabled = enabled,
                )
            },
        )
    } else {
        MiuixSwitchPreference(
            title = title,
            summary = summary,
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
        )
    }
}

@Composable
fun ArrowPreference(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endActions: @Composable RowScope.() -> Unit = {},
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    if (loading || LocalUiStyle.current == UiStyle.MATERIAL) {
        BasicComponent(
            modifier = modifier,
            title = title,
            summary = summary,
            startAction = startAction,
            enabled = enabled,
            onClick = if (loading) null else onClick,
            endActions = {
                endActions()
                Spacer(modifier = Modifier.width(6.dp))
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = appPrimaryColor(),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Md3Icon(
                        imageVector = MiuixIcons.Basic.ArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            },
        )
    } else {
        MiuixArrowPreference(
            title = title,
            summary = summary,
            startAction = startAction,
            endActions = endActions,
            enabled = enabled,
            onClick = onClick,
            modifier = modifier,
        )
    }
}

@Composable
fun SliderPreference(
    title: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    steps: Int = 0,
    valueText: String = "",
    enabled: Boolean = true,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        BasicComponent(
            modifier = modifier,
            title = title,
            summary = summary,
            enabled = enabled,
            endActions = {
                if (valueText.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Md3Text(
                            text = valueText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            },
            bottomAction = {
                Slider(
                    value = value,
                    onValueChange = onValueChange,
                    valueRange = valueRange,
                    steps = steps,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        )
    } else {
        MiuixSliderPreference(
            title = title,
            summary = summary,
            value = value,
            valueRange = valueRange,
            steps = steps,
            valueText = valueText,
            enabled = enabled,
            onValueChange = onValueChange,
            modifier = modifier,
        )
    }
}

@Composable
fun WindowDropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        var showPicker by remember { mutableStateOf(false) }
        val selectedLabel = items.getOrElse(selectedIndex) { "" }
        BasicComponent(
            modifier = modifier,
            title = title,
            summary = summary,
            enabled = enabled,
            onClick = { showPicker = true },
            endActions = {
                if (selectedLabel.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Md3Text(
                            text = selectedLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            },
        )
        MaterialSingleChoiceDialog(
            show = showPicker,
            title = title,
            items = items,
            selectedIndex = selectedIndex,
            onSelect = { idx ->
                showPicker = false
                onSelectedIndexChange(idx)
            },
            onDismissRequest = { showPicker = false },
        )
    } else {
        MiuixWindowDropdownPreference(
            title = title,
            summary = summary,
            items = items,
            selectedIndex = selectedIndex,
            enabled = enabled,
            onSelectedIndexChange = onSelectedIndexChange,
            modifier = modifier,
        )
    }
}

@Composable
fun MaterialSingleChoiceDialog(
    show: Boolean,
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismissRequest: () -> Unit,
) {
    if (!show) return
    WindowDialog(
        show = true,
        title = title,
        onDismissRequest = onDismissRequest,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                            else Color.Transparent,
                        )
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = null,
                    )
                    Md3Text(
                        text = label,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
    }
}

/* ---------- WindowDialog ---------- */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WindowDialog(
    show: Boolean,
    title: String? = null,
    summary: String? = null,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit,
) {
    if (LocalUiStyle.current == UiStyle.MATERIAL) {
        if (!show) return
        BasicAlertDialog(onDismissRequest = onDismissRequest) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                ) {
                    if (!title.isNullOrEmpty()) {
                        Md3Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (!summary.isNullOrEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Md3Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!title.isNullOrEmpty() || !summary.isNullOrEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                    content()
                }
            }
        }
    } else {
        MiuixWindowDialog(
            show = show,
            title = title,
            summary = summary,
            onDismissRequest = onDismissRequest,
            content = content,
        )
    }
}
