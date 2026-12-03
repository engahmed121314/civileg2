package com.civileg.app.ui.compose.screens

import com.civileg.app.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.civileg.app.pricing.PriceManager
import com.civileg.app.ui.components.AppText

/**
 * The rates the priced output actually reads. Shows only the ids the building estimate uses,
 * prefilled only with what the user already entered; an untouched field stays empty and prices
 * nothing. Saving records each typed number with today's date via PriceManager.updatePrices.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialRatesScreen(onNavigateBack: () -> Unit = {}) {
    val context = LocalContext.current

    // The exact ids BuildingQuantityEngine and ComprehensiveCostManager read.
    val rateIds = listOf(
        "steel_16", "conc_c25", "conc_c30", "sand", "agg_20",
        "cement_ordinary", "labor_concrete", "formwork_wood", "equipment_excavator"
    )

    val catalog = remember { PriceManager.getAllPrices(context) }
    val entered = remember { PriceManager.getUserEnteredPrices(context) }
    val fields = remember {
        mutableStateMapOf<String, String>().apply {
            rateIds.forEach { id -> entered[id]?.let { put(id, it.price.toString()) } }
        }
    }
    var invalidId by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppText(stringResource(R.string.rates_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.bd_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            AppText(stringResource(R.string.rates_note), style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(12.dp))

            rateIds.forEach { id ->
                val meta = catalog[id] ?: return@forEach
                OutlinedTextField(
                    value = fields[id] ?: "",
                    onValueChange = { fields[id] = it; if (invalidId == id) invalidId = null },
                    label = { AppText("${meta.name} (${meta.unit})") },
                    supportingText = {
                        val dateText = entered[id]?.lastUpdated?.takeIf { it > 0L }?.let {
                            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date(it))
                        }
                        if (invalidId == id) {
                            AppText(stringResource(R.string.rates_err_number))
                        } else if (dateText != null) {
                            AppText(stringResource(R.string.rates_entered_on, dateText))
                        }
                    },
                    isError = invalidId == id,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = {
                    val parsed = mutableMapOf<String, Double>()
                    var bad: String? = null
                    fields.forEach { (id, raw) ->
                        val v = raw.trim()
                        if (v.isNotEmpty()) {
                            val d = v.toDoubleOrNull()
                            if (d == null || d < 0) bad = id else parsed[id] = d
                        }
                    }
                    if (bad != null) {
                        invalidId = bad
                    } else {
                        PriceManager.updatePrices(context, parsed)
                        onNavigateBack()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                AppText(stringResource(R.string.rates_save))
            }
        }
    }
}
