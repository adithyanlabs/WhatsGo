package com.whatsgo.app.ui.settings

import android.content.res.Resources
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.whatsgo.app.R
import com.whatsgo.app.ui.components.AppBottomSheet
import com.whatsgo.app.ui.settings.components.CategoryCard
import com.whatsgo.app.ui.theme.GroupedItem
import java.text.Normalizer
import java.util.Locale
import org.xmlpull.v1.XmlPullParser

@Composable
internal fun AppLanguageSetting(index: Int = 0, count: Int = 1) {
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val locales = remember(resources) { supportedLocales(resources) }
    // Re-read the platform selection when its configuration changes, including from system Settings.
    var selectedLocale by remember(configuration) { mutableStateOf(AppCompatDelegate.getApplicationLocales()[0]) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        selectedLocale = AppCompatDelegate.getApplicationLocales()[0]
    }
    val systemDefault = stringResource(R.string.app_language_system)
    val selectedName = selectedLocale?.nativeName() ?: systemDefault
    var showPicker by rememberSaveable { mutableStateOf(false) }

    CategoryCard(
        icon = Icons.Filled.Language,
        title = stringResource(R.string.app_language),
        subtitle = selectedName,
        onClick = { showPicker = true },
        index = index,
        count = count
    )
    if (showPicker) {
        AppLanguagePicker(
            locales = locales,
            selectedLocale = selectedLocale,
            displayLocale = ConfigurationCompat.getLocales(configuration)[0] ?: Locale.ENGLISH,
            systemDefault = systemDefault,
            onDismiss = { showPicker = false },
            onSelect = { locale ->
                showPicker = false
                if (locale != selectedLocale) {
                    AppCompatDelegate.setApplicationLocales(
                        LocaleListCompat.forLanguageTags(locale?.toLanguageTag().orEmpty())
                    )
                    selectedLocale = AppCompatDelegate.getApplicationLocales()[0]
                }
            }
        )
    }
}

@Composable
private fun AppLanguagePicker(
    locales: List<Locale>,
    selectedLocale: Locale?,
    displayLocale: Locale,
    systemDefault: String,
    onDismiss: () -> Unit,
    onSelect: (Locale?) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val search = query.trim().searchKey()
    val options = (listOf(null) + locales).filter { locale ->
        if (locale == null) systemDefault.searchKey().contains(search)
        else locale.nativeName().searchKey().contains(search) ||
            locale.getDisplayName(displayLocale).searchKey().contains(search) ||
            locale.getDisplayName(Locale.ENGLISH).searchKey().contains(search) ||
            locale.toLanguageTag().searchKey().contains(search)
    }

    AppBottomSheet(onDismiss = onDismiss) {
        Column(
            Modifier.fillMaxWidth().imePadding().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.app_language),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.app_language_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                shape = CircleShape,
                singleLine = true
            )
            if (options.isEmpty()) {
                Text(
                    stringResource(R.string.app_language_no_results),
                    modifier = Modifier.padding(vertical = 16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(max = 480.dp).selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(options, key = { _, locale -> locale?.toLanguageTag().orEmpty() }) { index, locale ->
                        val isSelected = locale == selectedLocale
                        GroupedItem(
                            modifier = Modifier.semantics { selected = isSelected },
                            index = index,
                            count = options.size,
                            role = Role.RadioButton,
                            onClick = { onSelect(locale) },
                            color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                            else MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                RadioButton(selected = isSelected, onClick = null)
                                Text(
                                    locale?.nativeName() ?: systemDefault,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer
                                    else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The same locale list is used in Android Settings and both in-app entry points. */
private fun supportedLocales(resources: Resources): List<Locale> = buildList {
    resources.getXml(R.xml.locales_config).use { parser ->
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "locale") {
                val tag = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "name")
                add(Locale.forLanguageTag(tag))
            }
        }
    }
}

private fun Locale.nativeName(): String = getDisplayName(this).replaceFirstChar { it.titlecase(this) }

private val combiningMarks = Regex("\\p{M}+")

private fun String.searchKey(): String =
    Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(combiningMarks, "")
