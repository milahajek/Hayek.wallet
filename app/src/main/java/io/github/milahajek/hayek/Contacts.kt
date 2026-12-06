package io.github.milahajek.hayek

import org.json.JSONArray
import org.json.JSONObject

/** Kontakt v adresáři: jméno a bitcoinová adresa příjemce. Jen v telefonu. */
data class Contact(val name: String, val address: String, val added: Long = 0) {
    /** Kontakt přidaný v posledních 7 dnech – v potvrzení platby se na to upozorní. */
    fun isNew(now: Long = System.currentTimeMillis()) = added > 0 && now - added < 7 * 24 * 3600_000L

    /**
     * Adresa projde dnešní kontrolou (Contacts.normalize). Kontakt uložený starší verzí s adresou, kterou kontrola
     * odmítne (překlep, testnet, ne-ASCII znak), se při načtení neztratí: zůstane v adresáři označený „Neplatná
     * adresa“, platit na něj nejde a uživatel ho může opravit nebo smazat. Neukládá se, počítá se při načtení.
     */
    val valid: Boolean by lazy { Contacts.normalize(address) == address }
}

object Contacts {
    fun normalize(address: String): String? = parsePaymentQr(address.trim())?.address

    fun toJson(list: List<Contact>): String =
        JSONArray().apply {
            list.forEach {
                put(JSONObject().put("name", it.name).put("address", it.address).apply {
                    if (it.added > 0) put("added", it.added)
                })
            }
        }.toString()

    fun fromJson(text: String?): List<Contact> = try {
        val a = JSONArray(text ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            val raw = o.optString("address").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            // Adresu, kterou dnešní kontrola odmítne, nezahazovat – kontakt zůstane, jen označený (Contact.valid).
            val addr = normalize(raw) ?: raw
            o.optString("name").trim().takeIf { it.isNotEmpty() }
                ?.let { Contact(it.take(60), addr, o.optLong("added", 0)) }
        }
    } catch (_: Exception) { emptyList() }

    /** Jiný kontakt se stejným jménem (bez ohledu na velikost písmen) – dvě „Brácha“ by šly zaměnit. */
    fun nameTaken(list: List<Contact>, name: String, address: String): Boolean =
        list.any { it.address != address && it.name.trim().equals(name.trim(), ignoreCase = true) }

    /** Přidá nebo přejmenuje (podle adresy), seřadí podle jména. */
    fun upsert(list: List<Contact>, c: Contact): List<Contact> =
        (list.filter { it.address != c.address } + c).sortedBy { it.name.lowercase() }
}
