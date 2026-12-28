package com.malmostosa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.malmostosa.AppViewModel
import com.malmostosa.core.Sex

/** One row of options, one of them on (same look as the theme choice). */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val c = LocalMalm.current
    Row(Modifier.clip(RoundedCornerShape(12.dp)).background(c.surface2).padding(Space.s1), horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Text(label, style = Type.label.copy(color = if (on) c.onPink else c.ink2),
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (on) c.pink else c.surface2)
                    .clickable(role = Role.RadioButton) { onSelect(value) }.padding(vertical = Space.s3),
                textAlign = TextAlign.Center)
        }
    }
}

/** Who you are and who you write to: changes words and drawings, the tabs stay the same. */
@Composable
fun ProfilePicker(vm: AppViewModel) {
    val c = LocalMalm.current
    val p by vm.profile.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Text("Sei", style = Type.small.copy(color = c.ink2))
        Choice(listOf(Sex.M to "Un ragazzo", Sex.F to "Una ragazza"), p.me) { vm.setProfile(p.copy(me = it)) }
        Gap(Space.s1)
        Text("Vuoi leggere le chat con", style = Type.small.copy(color = c.ink2))
        Choice(listOf(Sex.F to "Ragazze", Sex.M to "Ragazzi"), p.them) { vm.setProfile(p.copy(them = it)) }
    }
}
