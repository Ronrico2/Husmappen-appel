package dk.husmappen.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.husmappen.core.T
import dk.husmappen.core.tr
import dk.husmappen.core.deviceLanguageTag
import dk.husmappen.data.I18nLoader
import dk.husmappen.platform.applyPlatformLanguage
import dk.husmappen.platform.recreateForLanguage
import dk.husmappen.data.Store

/** Gemmer sprogvalget og genstarter skærmen, så alle tekster og telefonens egne dialoger skifter. */
fun applyLanguage(store: Store, code: String) {
    store.updateSettings { it.copy(language = code) }
    store.flush()
    I18nLoader.apply(code)
    applyPlatformLanguage(T.languages.firstOrNull { it.code == code }?.tag)
    UiRefresh.epoch++
    recreateForLanguage()
}

@Composable
private fun LanguageList(selected: String, onPick: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    HusCard(Modifier.fillMaxWidth()) {
        T.languages.forEachIndexed { i, lang ->
            if (i > 0) HorizontalDivider(color = c.outlineVariant)
            Row(
                Modifier.fillMaxWidth().clickable { onPick(lang.code) }.padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selected == lang.code, onClick = { onPick(lang.code) })
                Text(lang.name, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** Sprogvalg i Mere. */
@Composable
fun LanguageScreen(store: Store, nav: Nav) {
    val current = store.data.settings.language.ifBlank { T.BASE }
    OverlayPage(title = tr("Sprog"), onBack = { nav.pop() }) {
        Text(
            tr("Vælg det sprog appen skal vises på. Dine egne tekster, som titler og noter, oversættes ikke."),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LanguageList(current) { code -> if (code != current) applyLanguage(store, code) }
    }
}

/** Vises første gang appen åbnes, før alt andet. Står bevidst på flere sprog på én gang. */
@Composable
fun FirstLanguageScreen(store: Store) {
    val suggested = T.bestFor(deviceLanguageTag())
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BigTitle("Language · Sprog · Sprache · Langue", "Choose your language · Vælg sprog")
            LanguageList(suggested) { code -> applyLanguage(store, code) }
            androidx.compose.foundation.layout.Spacer(Modifier.navigationBarsPadding().padding(bottom = 24.dp))
        }
    }
}
