package io.github.milahajek.hayek

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Vlastní klávesnice pro obnovovací slova. Slova se tak vůbec nedostanou do klávesnice telefonu
 * (Samsung, Gboard, cizí klávesnice…) – ta je cizí aplikace a mohla by si je zapamatovat nebo odeslat.
 * Slovník BIP39 má jen malá písmena a–z, takže stačí 26 kláves, mazání a potvrzení.
 */
@Composable
fun WordKeyboard(
    onLetter: (Char) -> Unit, onBackspace: () -> Unit, onNext: () -> Unit, nextEnabled: Boolean,
    nextLabel: String = L("Další", "Next", "Weiter", "Siguiente", "Avançar", "Avanti", "Dalej", "Suivant"), keyHeight: Dp = 46.dp
) {
    val haptic = LocalHapticFeedback.current
    @Composable fun RowScope.Key(
        weight: Float = 1f, enabled: Boolean = true, primary: Boolean = false, onClick: () -> Unit,
        content: @Composable () -> Unit
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (primary && enabled) HayekOrange else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (primary && enabled) androidx.compose.ui.graphics.Color.Black
            else MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.4f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.weight(weight).height(keyHeight).clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        ) { Box(contentAlignment = Alignment.Center) { content() } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (row in listOf("qwertyuiop", "asdfghjkl")) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            row.forEach { ch ->
                Key(onClick = { onLetter(ch) }) {
                    Text(ch.toString(), fontSize = 18.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            "zxcvbnm".forEach { ch ->
                Key(onClick = { onLetter(ch) }) {
                    Text(ch.toString(), fontSize = 18.sp, fontFamily = FontFamily.Monospace)
                }
            }
            Key(weight = 1.5f, onClick = onBackspace) {
                Icon(Icons.AutoMirrored.Filled.Backspace, L("Smazat", "Delete", "Löschen", "Eliminar", "Excluir", "Elimina", "Usuń", "Supprimer"))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Key(enabled = nextEnabled, primary = true, onClick = onNext) {
                Text(nextLabel, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Pole s právě psaným slovem (jen zobrazení – nepíše se do něj klávesnicí telefonu). */
@Composable
fun WordField(
    label: String, value: String, modifier: Modifier = Modifier, error: Boolean = false, active: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val border = when {
        error -> MaterialTheme.colorScheme.error
        active -> HayekOrange
        else -> MaterialTheme.colorScheme.outline
    }
    Surface(
        shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (active) 2.dp else 1.dp, border),
        modifier = modifier.heightIn(min = 52.dp).let { if (onClick != null) it.clickable { onClick() } else it }
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value + if (active) "▏" else "", fontSize = 18.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

/** Našeptávání ze slovníku BIP39 podle napsaných písmen. */
@Composable
fun WordHints(input: String, onPick: (String) -> Unit) {
    val dictionary = Bip39Words.load(LocalContext.current)
    val hints = remember(input) { Bip39Words.suggest(dictionary, input) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        hints.forEach { w ->
            SuggestionChip(onClick = { onPick(w) }, label = { Text(w, fontFamily = FontFamily.Monospace) })
        }
    }
}
