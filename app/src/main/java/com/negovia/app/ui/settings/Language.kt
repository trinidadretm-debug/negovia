package com.negovia.app.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.negovia.app.R
import com.negovia.app.i18n.EN
import com.negovia.app.i18n.ES
import com.negovia.app.ui.common.SectionTitle
import com.negovia.app.ui.common.Segmented

/** Idioma de la app con la API oficial. Vacío significa "el del teléfono"; si no es inglés, los textos base son en español. */
@Composable
fun LanguagePicker(modifier: Modifier = Modifier) {
    val current = AppCompatDelegate.getApplicationLocales().get(0)?.language ?: ""
    Column(modifier) {
        SectionTitle(stringResource(R.string.language), Modifier.padding(bottom = 6.dp))
        Segmented(
            listOf("" to stringResource(R.string.lang_auto), ES to stringResource(R.string.lang_es), EN to stringResource(R.string.lang_en)),
            if (current == ES || current == EN) current else "",
            { AppCompatDelegate.setApplicationLocales(if (it.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(it)) },
        )
    }
}
