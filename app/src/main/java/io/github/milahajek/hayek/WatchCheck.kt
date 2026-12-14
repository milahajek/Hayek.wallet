package io.github.milahajek.hayek

import android.content.SharedPreferences

/**
 * Kontrola sledovací peněženky proti displeji podpisového zařízení (Coldcard).
 *
 * Telefon zná jen veřejný klíč. Kdyby byl klíč zadaný špatně (jiný účet, jiná passphrase na Coldcardu,
 * podvržený zpub), telefon by ukazoval adresy, ke kterým Coldcard nemá klíče. Proto uživatel jednou
 * porovná první přijímací adresu (index 0) s Address Explorerem na Coldcardu a potvrdí shodu.
 *
 * Ukládá se přímo potvrzená adresa, ne jen „ano“: potvrzení tak platí jen pro tu peněženku, pro kterou
 * bylo dané, i kdyby se soubor nastavení použil znovu (první peněženka sdílí soubor „settings“).
 */
object WatchCheck {
    const val KEY = "watch_addr0_confirmed"

    fun isConfirmed(prefs: SharedPreferences, firstAddress: String?): Boolean =
        firstAddress != null && prefs.getString(KEY, null) == firstAddress

    fun confirm(prefs: SharedPreferences, firstAddress: String) {
        prefs.edit().putString(KEY, firstAddress).apply()
    }

    /** Začátek adresy, podle kterého si uživatel na Coldcardu vybere správný typ adres. */
    fun prefix(address: String): String = when {
        address.startsWith("bc1q", ignoreCase = true) -> "bc1q"
        address.startsWith("bc1p", ignoreCase = true) -> "bc1p"
        else -> address.take(1)
    }
}
