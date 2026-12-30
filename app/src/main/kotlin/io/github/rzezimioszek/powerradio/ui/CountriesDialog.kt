package io.github.rzezimioszek.powerradio.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.rzezimioszek.powerradio.core.model.Countries

/** Wybór krajów katalogu „Odkrywaj”. Wspólny dla telefonu i TV (obsługa pilotem przez fokus). */
@Composable
internal fun CountriesDialog(selected: List<String>, onConfirm: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(ArrayList(selected - Countries.POLAND)) }
    // Wybrane na górze; kolejność ustalona przy otwarciu, żeby wiersze nie skakały pod palcem.
    val countries = remember { Countries.foreignByName().sortedByDescending { it in selected } }
    val confirmFocus = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stacje z innych krajów") },
        text = {
            Column {
                Text(
                    "Polskie stacje są zawsze. Zaznacz kraje, które chcesz dodać.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 400.dp).weight(1f, fill = false)) {
                    items(countries, key = { it }) { code ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                // Pilot: w prawo od razu do „Gotowe”, bez przewijania całej listy.
                                .focusProperties { right = confirmFocus }
                                .toggleable(
                                    value = code in chosen,
                                    role = Role.Checkbox,
                                    onValueChange = { on -> chosen = ArrayList(if (on) chosen + code else chosen - code) },
                                )
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = code in chosen, onCheckedChange = null)
                            Spacer(Modifier.width(12.dp))
                            Text(Countries.name(code))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(chosen.toSet())
                    onDismiss()
                },
                modifier = Modifier.focusRequester(confirmFocus),
            ) { Text("Gotowe") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Anuluj") } },
    )
}
