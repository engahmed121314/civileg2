// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import com.civileg.app.ui.responsive.dimens
import com.civileg.app.ui.components.AppButton
import com.civileg.app.ui.components.AppButtonStyle
import com.civileg.app.ui.components.AppText
import com.civileg.app.ui.components.AppTextRole
import com.civileg.app.ui.theme.onColorFor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import android.content.Intent
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.theme.ThemeMode
import com.civileg.app.utils.LocaleHelper
import com.civileg.app.viewmodel.SettingsViewModel
import com.civileg.app.support.openSponsorsPage
import com.civileg.app.R
import androidx.compose.ui.res.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val context = LocalContext.current
    val errorMessage by viewModel.errorMessage.observeAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.settings_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = MaterialTheme.dimens.formMaxWidth)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = MaterialTheme.dimens.screenHorizontalPadding),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.dimens.sectionSpacing)
        ) {
            // ─── الكود الافتراضي ───
            SettingsSectionCard(
                title = stringResource(R.string.settings_design_code),
                icon = Icons.Default.Gavel,
                iconColor = Color(0xFF1565C0)
            ) {
                DesignCode.entries.forEach { code ->
                    val codeName = when (code) {
                        DesignCode.ECP -> stringResource(R.string.code_ecp)
                        DesignCode.ACI -> stringResource(R.string.code_aci)
                        DesignCode.SBC -> stringResource(R.string.code_sbc)
                    }
                    SettingsRadioRow(
                        label = codeName,
                        selected = settings.defaultCode == code,
                        onClick = { viewModel.setDefaultCode(code) }
                    )
                }
            }

            // ─── لغة التطبيق ───
            SettingsSectionCard(
                title = stringResource(R.string.settings_language),
                icon = Icons.Default.Language,
                iconColor = Color(0xFF2E7D32)
            ) {
                SettingsRadioRow(
                    label = stringResource(R.string.language_arabic),
                    subtitle = "Arabic",
                    selected = LocaleHelper.getLocale(context) == "ar",
                    onClick = {
                        viewModel.setReportLanguage("ar")
                        LocaleHelper.setLocale(context, "ar")
                        restartActivity(context)
                    }
                )
                SettingsRadioRow(
                    label = stringResource(R.string.language_english),
                    subtitle = "English",
                    selected = LocaleHelper.getLocale(context) == "en",
                    onClick = {
                        viewModel.setReportLanguage("en")
                        LocaleHelper.setLocale(context, "en")
                        restartActivity(context)
                    }
                )
            }

            // ─── المظهر ───
            SettingsSectionCard(
                title = stringResource(R.string.settings_theme),
                icon = Icons.Default.DarkMode,
                iconColor = MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                listOf(
                    ThemeMode.LIGHT to stringResource(R.string.theme_light),
                    ThemeMode.DARK to stringResource(R.string.theme_dark),
                    ThemeMode.SYSTEM to stringResource(R.string.theme_system)
                ).forEach { (mode, label) ->
                    SettingsRadioRow(
                        label = label,
                        selected = settings.themeMode == mode,
                        onClick = { viewModel.setThemeMode(mode) }
                    )
                }
            }

            // ─── نظام الوحدات ───
            SettingsSectionCard(
                title = stringResource(R.string.settings_unit_system),
                icon = Icons.Default.Straighten,
                iconColor = Color(0xFF7B1FA2)
            ) {
                SettingsRadioRow(
                    label = stringResource(R.string.settings_unit_si),
                    selected = settings.unitSystem == "SI",
                    onClick = { viewModel.setUnitSystem("SI") }
                )
                SettingsRadioRow(
                    label = stringResource(R.string.settings_unit_imperial),
                    selected = settings.unitSystem == "Imperial",
                    onClick = { viewModel.setUnitSystem("Imperial") }
                )
            }

            // ─── أسعار المواد ───
            SettingsSectionCard(
                title = stringResource(R.string.settings_material_prices),
                icon = Icons.Default.Payments,
                iconColor = Color(0xFFE65100)
            ) {
                SettingsPriceInput(
                    label = stringResource(R.string.settings_price_concrete),
                    value = settings.concretePrice.toString(),
                    currency = settings.currency,
                    onValueChange = {
                        it.toDoubleOrNull()?.let { v -> viewModel.setConcretePrice(v) }
                    }
                )
                SettingsPriceInput(
                    label = stringResource(R.string.settings_price_steel),
                    value = settings.steelPrice.toString(),
                    currency = settings.currency,
                    onValueChange = {
                        it.toDoubleOrNull()?.let { v -> viewModel.setSteelPrice(v) }
                    }
                )
                SettingsPriceInput(
                    label = stringResource(R.string.settings_price_formwork),
                    value = settings.formworkPrice.toString(),
                    currency = settings.currency,
                    onValueChange = {
                        it.toDoubleOrNull()?.let { v -> viewModel.setFormworkPrice(v) }
                    }
                )
            }

            // ─── العملة ───
            SettingsSectionCard(
                title = stringResource(R.string.settings_currency),
                icon = Icons.Default.AttachMoney,
                iconColor = Color(0xFF00838F)
            ) {
                listOf(
                    "EGP" to stringResource(R.string.settings_currency_egp),
                    "SAR" to stringResource(R.string.settings_currency_sar),
                    "USD" to stringResource(R.string.settings_currency_usd),
                    "AED" to stringResource(R.string.settings_currency_aed)
                ).forEach { (code, name) ->
                    SettingsRadioRow(
                        label = "$name ($code)",
                        selected = settings.currency == code,
                        onClick = { viewModel.setCurrency(code) }
                    )
                }
            }

            // ─── حول التطبيق ───
            SettingsSectionCard(
                title = stringResource(R.string.settings_about),
                icon = Icons.Default.Info,
                iconColor = Color(0xFF37474F)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AppText(stringResource(R.string.settings_version), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        AppText("v${com.civileg.app.BuildConfig.VERSION_NAME}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AppText(stringResource(R.string.settings_supported_codes), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        AppText("ECP 203 • ACI 318 • SBC 304", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AppText(stringResource(R.string.about_developer), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        AppText(stringResource(R.string.developer_name), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppText(stringResource(R.string.developer_github), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        AppButton(
                            label = "github.com/engahmed121314",
                            style = AppButtonStyle.Text,
                            fillMaxWidth = false,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/engahmed121314"))
                                context.startActivity(intent)
                            }
                        )
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppText(stringResource(R.string.settings_privacy_policy), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        AppButton(
                            label = stringResource(R.string.settings_privacy_policy_open),
                            style = AppButtonStyle.Text,
                            fillMaxWidth = false,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://engahmed121314.github.io/civileg2/privacy"))
                                context.startActivity(intent)
                            }
                        )
                    }
                    HorizontalDivider()
                    AppText(
                        text = stringResource(R.string.settings_disclaimer_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    AppText(
                        text = stringResource(R.string.settings_developer_team),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }

            SettingsSectionCard(
                title = stringResource(R.string.settings_support_title),
                icon = Icons.Default.Favorite,
                iconColor = Color(0xFFD81B60)
            ) {
                AppText(
                    text = stringResource(R.string.settings_support_message),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                AppButton(
                    label = stringResource(R.string.settings_support_button),
                    icon = Icons.Default.Favorite,
                    fontSize = 13.sp,
                    onClick = { openSponsorsPage(context) }
                )
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
        }
    }
}

// ═══════════════════════════════════════════════════════════════
// Reusable Components
// ═══════════════════════════════════════════════════════════════

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    iconColor: Color,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = iconColor, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            AppText(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsRadioRow(
    label: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            AppText(
                label,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 14.sp
            )
            if (subtitle != null) {
                AppText(
                    subtitle,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SettingsPriceInput(
    label: String,
    value: String,
    currency: String,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { AppText(label, fontSize = 13.sp) },
        suffix = { AppText(currency, fontWeight = FontWeight.Bold, fontSize = 13.sp) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        textStyle = MaterialTheme.typography.bodyMedium
    )
    Spacer(modifier = Modifier.height(8.dp))
}

private fun restartActivity(context: android.content.Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
    intent?.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    if (context is android.app.Activity) {
        context.finish()
    }
}