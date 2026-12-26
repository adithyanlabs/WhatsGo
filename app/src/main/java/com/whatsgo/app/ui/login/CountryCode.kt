package com.whatsgo.app.ui.login

import androidx.compose.ui.semantics.Role

import androidx.compose.runtime.saveable.rememberSaveable

import com.whatsgo.app.R

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.ConfigurationCompat
import java.util.Locale

private data class Country(val region: String, val code: String) {
    fun name(locale: Locale): String = Locale.Builder().setRegion(region).build().getDisplayCountry(locale)
}

private val countries = listOf(
    Country("IN", "+91"),
    Country("US", "+1"),
    Country("CA", "+1"),
    Country("GB", "+44"),
    Country("AE", "+971"),
    Country("SA", "+966"),
    Country("QA", "+974"),
    Country("KW", "+965"),
    Country("OM", "+968"),
    Country("BH", "+973"),
    Country("AU", "+61"),
    Country("PK", "+92"),
    Country("BD", "+880"),
    Country("LK", "+94"),
    Country("NP", "+977"),
    Country("SG", "+65"),
    Country("MY", "+60"),
    Country("ID", "+62"),
    Country("DE", "+49"),
    Country("FR", "+33")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountryCodePicker(
    selected: String,
    onSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var showSheet by rememberSaveable { mutableStateOf(false) }

    Surface(
        onClick = { showSheet = true },
        modifier = modifier.height(64.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                selected, fontWeight = FontWeight.Bold, fontSize = 17.sp,
                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Ltr)
            )
            Icon(Icons.Filled.ArrowDropDown, contentDescription = stringResource(com.whatsgo.app.R.string.ui_pick_country_code))
        }
    }

    if (showSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var query by rememberSaveable { mutableStateOf("") }
        val focusRequester = remember { FocusRequester() }

        val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.ENGLISH
        val digits = query.mapNotNull(Char::digitToIntOrNull).joinToString("")
        val numericQuery = query.isNotEmpty() && query.all { it.isDigit() || it == '+' }

        val filtered = remember(query, locale) {
            when {
                query.isBlank() -> countries
                numericQuery -> countries.filter { it.code.removePrefix("+").startsWith(digits) }
                else -> countries.filter {
                    it.name(locale).contains(query.trim(), ignoreCase = true) ||
                        it.name(Locale.ENGLISH).contains(query.trim(), ignoreCase = true)
                }
            }
        }
        val showCustom = numericQuery && digits.isNotEmpty() && digits.length <= 4 &&
                filtered.none { it.code == "+$digits" }

        fun pick(code: String) {
            onSelected(code)
            showSheet = false
        }

        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .imePadding()
                    .navigationBarsPadding()
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(20) },
                    placeholder = { Text(stringResource(com.whatsgo.app.R.string.ui_search_country_or_type_code)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(com.whatsgo.app.R.string.ui_clear))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (showCustom) pick("+$digits")
                        else filtered.firstOrNull()?.let { pick(it.code) }
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )

                Spacer(Modifier.height(8.dp))

                LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                    if (showCustom) {
                        item {
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.ui_use_x, digits), fontWeight = FontWeight.SemiBold) },
                                supportingContent = { Text(stringResource(com.whatsgo.app.R.string.ui_custom_country_code)) },
                                leadingContent = { Icon(Icons.Filled.Add, contentDescription = null) },
                                modifier = Modifier.clickable(role = Role.Button) { pick("+$digits") }
                            )
                        }
                    }
                    items(filtered) { c ->
                        ListItem(
                            headlineContent = { Text(c.name(locale)) },
                            trailingContent = {
                                Text(
                                    c.code,
                                    fontWeight = FontWeight.Bold,
                                    color = if (c.code == selected)
                                        MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            modifier = Modifier.clickable(role = Role.Button) { pick(c.code) }
                        )
                    }
                    if (filtered.isEmpty() && !showCustom) {
                        item {
                            Text(
                                stringResource(R.string.ui_no_match),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }

        LaunchedEffect(Unit) { focusRequester.requestFocus() }
    }
}
