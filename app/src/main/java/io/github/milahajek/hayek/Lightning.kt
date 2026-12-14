package io.github.milahajek.hayek

import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.net.URLEncoder
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * Lightning přes váš vlastní LND uzel (RaspiBlitz). Telefon je jen „dálkové ovládání“:
 * peníze jsou v kanálech na uzlu, telefon posílá uzlu příkazy přes jeho REST API (port 8080)
 * s přístupovým klíčem (macaroon). Návod v aplikaci vytváří omezený klíč, který umí jen Lightning platby
 * a faktury (nedovolí vybrat bitcoiny z uzlu, otevírat ani zavírat kanály). POZOR: aplikace rozsah klíče
 * neumí ověřit – přijme i plný (admin) klíč, pokud ho uživatel vloží.
 *
 * Certifikát uzlu se při prvním spojení připne (TOFU), stejně jako u Fulcrumu.
 */

/** Příkaz pro RaspiBlitz, který vytvoří omezený klíč a ukáže ho jako QR kód. */
const val LND_PERMISSIONS = "offchain:read offchain:write invoices:read invoices:write info:read"

/** Vlastní ID kořenového klíče – klíč telefonu jde zneplatnit samostatně (lncli deletemacaroonid 8211), admin klíč RaspiBlitzu zůstane. */
const val LND_ROOT_KEY_ID = 8211

/**
 * Příkaz pro RaspiBlitz: omezený klíč + otisk certifikátu LND (certfp) v jednom QR kódu.
 * Díky otisku z QR aplikace pozná podvržený uzel ještě PŘED odesláním klíče.
 */
fun lndSetupCommand(hostPort: String = "IP-UZLU:8080"): String {
    val hp = runCatching { normalizeLndHost(hostPort) }.getOrDefault("IP-UZLU:8080")
    return "qrencode -t ANSIUTF8 \"lndconnect://$hp?macaroon=\$(lncli bakemacaroon --root_key_id $LND_ROOT_KEY_ID $LND_PERMISSIONS)" +
        "&certfp=\$(openssl x509 -in ~/.lnd/tls.cert -noout -fingerprint -sha256 | cut -d= -f2)\""
}

/** @param certFp otisk certifikátu LND z QR kódu (pokud byl v QR) – neukládá se, slouží jen k prvnímu ověření. */
data class LndConfig(val hostPort: String, val macaroonHex: String, val certFp: String? = null)

/**
 * Přečte připojení k LND z QR kódu / textu:
 *  - `lndconnect://host:port?macaroon=…` (macaroon hex nebo base64url; z případného certu nebo certfp se vezme otisk
 *    a nabídne se k potvrzení),
 *  - nebo jen samotný macaroon (hex), pokud je zadaná adresa zvlášť.
 */
fun parseLndConnect(raw: String, fallbackHost: String? = null): LndConfig {
    val text = raw.trim()
    if (text.startsWith("lndconnect://", ignoreCase = true)) {
        val rest = text.substring("lndconnect://".length)
        val hostPort = rest.substringBefore("?").substringBefore("/").trim()
        val params = rest.substringAfter("?", "").split("&").associate {
            it.substringBefore("=").lowercase() to urlDecode(it.substringAfter("=", ""))
        }
        val mac = params["macaroon"] ?: throw IllegalArgumentException(
            L("V QR kódu chybí přístupový klíč (macaroon).", "The QR code is missing the access key (macaroon).", "Im QR-Code fehlt der Zugangsschlüssel (Macaroon).", "Al código QR le falta la clave de acceso (macaroon).", "Falta a chave de acesso (macaroon) no código QR.", "Al codice QR manca la chiave di accesso (macaroon).", "W kodzie QR brakuje klucza dostępu (macaroon).", "Il manque la clé d'accès (macaroon) dans le code QR.")
        )
        val fp = params["certfp"]?.trim()?.uppercase()?.takeIf { it.matches(Regex("([0-9A-F]{2}:){31}[0-9A-F]{2}")) }
            ?: params["cert"]?.takeIf { it.isNotBlank() }?.let { certFingerprintFromBase64(it) }
        return LndConfig(normalizeLndHost(hostPort), macaroonToHex(mac), fp)
    }
    val host = fallbackHost?.takeIf { it.isNotBlank() }
        ?: throw IllegalArgumentException(
            L(
                "Zadejte adresu uzlu (např. 192.168.1.10:8080), nebo naskenujte QR kód lndconnect.",
                "Enter the node address (e.g. 192.168.1.10:8080), or scan an lndconnect QR code.",
                "Gib die Adresse der Node ein (z. B. 192.168.1.10:8080) oder scanne einen lndconnect-QR-Code.",
                "Introduce la dirección del nodo (p. ej. 192.168.1.10:8080) o escanea un código QR lndconnect.",
                "Digite o endereço do nó (ex.: 192.168.1.10:8080) ou escaneie um código QR lndconnect.",
                "Inserisci l'indirizzo del nodo (es. 192.168.1.10:8080) oppure scansiona un codice QR lndconnect.",
                "Wpisz adres węzła (np. 192.168.1.10:8080) albo zeskanuj kod QR lndconnect.",
                "Saisissez l'adresse du nœud (p. ex. 192.168.1.10:8080), ou scannez un code QR lndconnect."
            )
        )
    return LndConfig(normalizeLndHost(host), macaroonToHex(text))
}

fun normalizeLndHost(input: String): String {
    val s = input.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
    if (s.isEmpty()) throw IllegalArgumentException(L("Chybí adresa uzlu.", "The node address is missing.", "Die Adresse der Node fehlt.", "Falta la dirección del nodo.", "Falta o endereço do nó.", "Manca l'indirizzo del nodo.", "Brakuje adresu węzła.", "L'adresse du nœud manque."))
    if (s.contains(".onion")) throw IllegalArgumentException(
        L(
            "Adresy přes Tor (.onion) zatím nepodporuji. Použijte IP adresu uzlu v domácí síti, např. 192.168.1.10:8080.",
            "Tor addresses (.onion) aren't supported yet. Use the node's IP address in your home network, e.g. 192.168.1.10:8080.",
            "Tor-Adressen (.onion) werden noch nicht unterstützt. Verwende die IP-Adresse der Node in deinem Heimnetz, z. B. 192.168.1.10:8080.",
            "Las direcciones Tor (.onion) aún no se admiten. Usa la dirección IP del nodo en tu red doméstica, p. ej. 192.168.1.10:8080.",
            "Endereços Tor (.onion) ainda não são suportados. Use o endereço IP do nó na sua rede doméstica, ex.: 192.168.1.10:8080.",
            "Gli indirizzi Tor (.onion) non sono ancora supportati. Usa l'indirizzo IP del nodo nella rete di casa, es. 192.168.1.10:8080.",
            "Adresy Tor (.onion) nie są jeszcze obsługiwane. Użyj adresu IP węzła w sieci domowej, np. 192.168.1.10:8080.",
            "Les adresses Tor (.onion) ne sont pas encore prises en charge. Utilisez l'adresse IP du nœud sur votre réseau domestique, p. ex. 192.168.1.10:8080."
        )
    )
    val hasPort = s.substringAfterLast(":", "").toIntOrNull() != null && !s.endsWith("]")
    val hp = if (hasPort) s else "$s:8080"
    val host = hp.substringBeforeLast(":")
    val port = hp.substringAfterLast(":").toIntOrNull()
        ?: throw IllegalArgumentException(L("Neplatný port.", "Invalid port.", "Ungültiger Port.", "Puerto no válido.", "Porta inválida.", "Porta non valida.", "Nieprawidłowy port.", "Port invalide."))
    // Jen IP adresa nebo běžné jméno – žádné „@“, lomítka, uvozovky ani znaky pro příkazovou řádku.
    val okHost = host.matches(Regex("[A-Za-z0-9]([A-Za-z0-9.-]{0,250}[A-Za-z0-9])?")) ||
        host.matches(Regex("\\[[0-9A-Fa-f:.]+]"))
    if (!okHost) throw IllegalArgumentException(L("Neplatná adresa uzlu: $host", "Invalid node address: $host", "Ungültige Node-Adresse: $host", "Dirección de nodo no válida: $host", "Endereço do nó inválido: $host", "Indirizzo del nodo non valido: $host", "Nieprawidłowy adres węzła: $host", "Adresse de nœud invalide : $host"))
    if (port !in 1..65535) throw IllegalArgumentException(L("Neplatný port.", "Invalid port.", "Ungültiger Port.", "Puerto no válido.", "Porta inválida.", "Porta non valida.", "Nieprawidłowy port.", "Port invalide."))
    return "$host:$port"
}

/** SHA-256 otisk certifikátu předaného v lndconnect jako base64url (DER). */
fun certFingerprintFromBase64(b64: String): String? = runCatching {
    val der = Base64.getUrlDecoder().decode(b64.replace('+', '-').replace('/', '_').trimEnd('='))
    java.security.MessageDigest.getInstance("SHA-256").digest(der).joinToString(":") { "%02X".format(it) }
}.getOrNull()

fun macaroonToHex(mac: String): String {
    val m = mac.trim().replace("\\s".toRegex(), "")
    if (m.isEmpty()) throw IllegalArgumentException(
        L("Chybí přístupový klíč (macaroon).", "The access key (macaroon) is missing.", "Der Zugangsschlüssel (Macaroon) fehlt.", "Falta la clave de acceso (macaroon).", "Falta a chave de acesso (macaroon).", "Manca la chiave di accesso (macaroon).", "Brakuje klucza dostępu (macaroon).", "La clé d'accès (macaroon) manque.")
    )
    val hex = if (m.length % 2 == 0 && m.all { it in "0123456789abcdefABCDEF" }) m.lowercase()
    else try {
        Base64.getUrlDecoder().decode(m.replace('+', '-').replace('/', '_').trimEnd('='))
            .joinToString("") { "%02x".format(it) }
    } catch (e: Exception) {
        throw IllegalArgumentException(
            L(
                "Přístupový klíč (macaroon) není ve správném formátu.",
                "The access key (macaroon) has the wrong format.",
                "Der Zugangsschlüssel (Macaroon) hat das falsche Format.",
                "La clave de acceso (macaroon) tiene un formato incorrecto.",
                "A chave de acesso (macaroon) está em formato incorreto.",
                "La chiave di accesso (macaroon) ha un formato errato.",
                "Klucz dostępu (macaroon) ma zły format.",
                "La clé d'accès (macaroon) a un format incorrect."
            )
        )
    }
    if (hex.length < 100) throw IllegalArgumentException(
        L("Přístupový klíč (macaroon) je neúplný.", "The access key (macaroon) is incomplete.", "Der Zugangsschlüssel (Macaroon) ist unvollständig.", "La clave de acceso (macaroon) está incompleta.", "A chave de acesso (macaroon) está incompleta.", "La chiave di accesso (macaroon) è incompleta.", "Klucz dostępu (macaroon) jest niekompletny.", "La clé d'accès (macaroon) est incomplète.")
    )
    return hex
}

/** Požadavek na platbu odešel, ale odpověď nedorazila: výsledek neznáme a platba mohla proběhnout. */
class LnPayUnknownException : java.io.IOException(
    L(
        "Výsledek platby se nepodařilo zjistit – spojení s uzlem se přerušilo až po odeslání požadavku. Platba MOHLA odejít. Než zaplatíte znovu (hlavně novou fakturu), podívejte se do historie Lightning nebo přímo do uzlu.",
        "The payment result could not be determined – the connection to the node dropped after the request was sent. The payment MAY have gone through. Before paying again (especially a new invoice), check the Lightning history or the node itself.",
        "Das Ergebnis der Zahlung ließ sich nicht feststellen – die Verbindung zur Node brach nach dem Absenden der Anfrage ab. Die Zahlung KANN durchgegangen sein. Prüfe vor einer erneuten Zahlung (besonders bei einer neuen Rechnung) den Lightning-Verlauf oder die Node selbst.",
        "No se pudo determinar el resultado del pago: la conexión con el nodo se cortó después de enviar la solicitud. Es POSIBLE que el pago se haya realizado. Antes de volver a pagar (sobre todo una factura nueva), revisa el historial de Lightning o el propio nodo.",
        "Não foi possível determinar o resultado do pagamento: a conexão com o nó caiu depois que a solicitação foi enviada. O pagamento PODE ter sido concluído. Antes de pagar de novo (principalmente uma fatura nova), confira o histórico da Lightning ou o próprio nó.",
        "Non è stato possibile determinare l'esito del pagamento – la connessione al nodo si è interrotta dopo l'invio della richiesta. Il pagamento POTREBBE essere andato a buon fine. Prima di pagare di nuovo (soprattutto una nuova fattura) controlla la cronologia Lightning o il nodo stesso.",
        "Nie udało się ustalić wyniku płatności – połączenie z węzłem zerwało się po wysłaniu żądania. Płatność MOGŁA przejść. Zanim zapłacisz ponownie (zwłaszcza nową fakturę), sprawdź historię Lightning albo sam węzeł.",
        "Le résultat du paiement n'a pas pu être déterminé – la connexion au nœud a été coupée après l'envoi de la demande. Le paiement est PEUT-ÊTRE passé. Avant de payer à nouveau (surtout une nouvelle facture), vérifiez l'historique Lightning ou le nœud lui-même."
    )
)

/** Částka faktury v celých satoshi zaokrouhlená nahoru; 0 = faktura bez částky. */
fun invoiceSat(msat: Long?, sat: Long?): Long =
    if (msat != null && msat > 0) (msat + 999) / 1000 else (sat ?: 0L).coerceAtLeast(0L)

/** Chyba vznikla ještě před odesláním požadavku (nepodařilo se spojit nebo ověřit uzel)? */
fun failedBeforeSending(e: Throwable): Boolean =
    e is java.net.ConnectException || e is java.net.UnknownHostException || e is java.net.NoRouteToHostException ||
        e is javax.net.ssl.SSLHandshakeException || e is CertMismatchException ||
        (e is java.net.SocketTimeoutException && e.message.orEmpty().contains("connect", ignoreCase = true))

class LndException(message: String, val code: Int = 0, val kind: Kind = Kind.OTHER) : Exception(message) {
    /** AUTH = uzel odmítl přístupový klíč, LOCKED = LND je zamčené; obojí platí pro všechny příkazy, ne jen pro jednu platbu. */
    enum class Kind { AUTH, LOCKED, OTHER }
}

data class LnInfo(
    val alias: String, val pubkey: String, val activeChannels: Int, val syncedToChain: Boolean, val version: String
)
data class LnBalance(val canSendSat: Long, val canReceiveSat: Long, val pendingSat: Long)
data class LnDecoded(
    val paymentRequest: String, val amountSat: Long, val description: String, val destination: String,
    val paymentHash: String, val timestamp: Long, val expirySec: Long,
) {
    val expiresAt get() = timestamp + expirySec
    fun expired(nowSec: Long = System.currentTimeMillis() / 1000) = nowSec > expiresAt
}
data class LnPayResult(val ok: Boolean, val feeSat: Long, val preimage: String?, val failure: String?)
data class LnInvoice(val paymentRequest: String, val rHashHex: String, val amountSat: Long, val memo: String)
/** Jeden kanál Lightning uzlu, jak ho vidí uživatel. */
data class LnChannel(
    val peerPubkey: String,
    val peerAlias: String?,
    val peerColor: String?,
    val capacitySat: Long,
    val localSat: Long,
    val remoteSat: Long,
    /** Rezerva, kterou protokol drží na vaší straně – nejde utratit. */
    val reserveSat: Long,
    val active: Boolean,
    val pending: Boolean,
    val private: Boolean,
    val initiator: Boolean,
    val channelPoint: String,
    val sentSat: Long = 0,
    val receivedSat: Long = 0,
) {
    val fundingTxid get() = channelPoint.substringBefore(":")
    val canSendSat get() = maxOf(0L, localSat - reserveSat)
    val canReceiveSat get() = remoteSat
    val title get() = peerAlias?.takeIf { it.isNotBlank() && it != peerPubkey.take(20) } ?: (peerPubkey.take(10) + "…")
}

data class LnHistoryItem(
    val incoming: Boolean, val amountSat: Long, val feeSat: Long, val time: Long, val memo: String, val id: String
)

class LndClient(val config: LndConfig, private val pins: PinStore) {
    private val pinKey = "ln:${config.hostPort}"

    /**
     * Certifikát musí odpovídat připnutému otisku. Otisk se připíná VÝSLOVNĚ při nastavení
     * (z QR kódu, nebo po potvrzení uživatelem) – přístupový klíč se nikdy nepošle neověřenému serveru.
     */
    private val trust = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
            throw CertificateException("not a server")
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String?) {
            if (chain.isEmpty()) throw CertificateException(
                L("Uzel neposlal certifikát", "The node sent no certificate", "Die Node hat kein Zertifikat gesendet", "El nodo no envió ningún certificado", "O nó não enviou nenhum certificado", "Il nodo non ha inviato alcun certificato", "Węzeł nie wysłał certyfikatu", "Le nœud n'a envoyé aucun certificat")
            )
            val fp = sha256Fingerprint(chain[0])
            val pinned = pins.get(pinKey) ?: throw CertificateException(
                L("Certifikát Lightning uzlu není ověřený", "The Lightning node certificate is not verified", "Das Zertifikat der Lightning-Node ist nicht geprüft", "El certificado del nodo Lightning no está verificado", "O certificado do nó Lightning não foi verificado", "Il certificato del nodo Lightning non è verificato", "Certyfikat węzła Lightning nie jest zweryfikowany", "Le certificat du nœud Lightning n'est pas vérifié")
            )
            if (!pinned.equals(fp, ignoreCase = true)) throw CertificateException("PIN:" + pinned + "|" + fp)
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    private val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }

    private fun request(method: String, path: String, body: JSONObject? = null, timeoutMs: Int = 20_000): String {
        val conn = URL("https://${config.hostPort}$path").openConnection() as HttpsURLConnection
        conn.sslSocketFactory = ssl.socketFactory
        // Domácí uzel nemá certifikát na jméno – ověřujeme ho připnutým otiskem výše.
        conn.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, _ -> true }
        conn.requestMethod = method
        conn.connectTimeout = 10_000
        conn.readTimeout = timeoutMs
        conn.setRequestProperty("Grpc-Metadata-macaroon", config.macaroonHex)
        conn.setRequestProperty("Accept", "application/json")
        try {
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            val code = conn.responseCode
            // Horní mez velikosti: i potvrzený uzel může poslat chybně obří odpověď (záloha kanálů se vejde s rezervou).
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.use { String(readBounded(it, MAX_RESPONSE), Charsets.UTF_8) }.orEmpty()
            if (code !in 200..299) { val (msg, kind) = errorMessage(text, code); throw LndException(msg, code, kind) }
            return text
        } catch (e: javax.net.ssl.SSLException) {
            val pin = generateSequence<Throwable>(e) { it.cause }.mapNotNull { it.message }
                .firstOrNull { it.startsWith("PIN:") }
            if (pin != null) {
                val (exp, act) = pin.removePrefix("PIN:").split("|")
                throw CertMismatchException(config.hostPort, exp, act)
            }
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private fun errorMessage(text: String, code: Int): Pair<String, LndException.Kind> {
        val msg = runCatching {
            val j = JSONObject(text)
            (j.optJSONObject("error") ?: j).optString("message")
        }.getOrNull().orEmpty().ifBlank { text.take(200) }
            .let { untrusted(it, 160) }   // text od uzlu (může obsahovat i text protistrany)
        return when {
            code == 401 || code == 403 || msg.contains("permission denied") || msg.contains("verification failed") ||
                msg.contains("macaroon", true) || msg.contains("unmarshal", true) ->
                L(
                    "Uzel odmítl přístupový klíč ($msg). Vytvořte na uzlu nový a připojte se znovu.",
                    "The node rejected the access key ($msg). Create a new one on the node and connect again.",
                    "Die Node hat den Zugangsschlüssel abgelehnt ($msg). Erstelle auf der Node einen neuen und verbinde dich erneut.",
                    "El nodo rechazó la clave de acceso ($msg). Crea una nueva en el nodo y vuelve a conectar.",
                    "O nó rejeitou a chave de acesso ($msg). Crie uma nova no nó e conecte de novo.",
                    "Il nodo ha rifiutato la chiave di accesso ($msg). Creane una nuova sul nodo e riconnettiti.",
                    "Węzeł odrzucił klucz dostępu ($msg). Utwórz nowy na węźle i połącz się ponownie.",
                    "Le nœud a refusé la clé d'accès ($msg). Créez-en une nouvelle sur le nœud et reconnectez-vous."
                ) to LndException.Kind.AUTH
            msg.contains("wallet locked", true) || msg.contains("not yet ready", true) ||
                msg.contains("unlock", true) ->
                L(
                    "LND na uzlu je zamčené. Odemkněte ho na RaspiBlitzu (menu → LND → UNLOCK, heslo C).",
                    "LND on the node is locked. Unlock it on RaspiBlitz (menu → LND → UNLOCK, password C).",
                    "LND auf der Node ist gesperrt. Entsperre es auf dem RaspiBlitz (Menü → LND → UNLOCK, Passwort C).",
                    "LND está bloqueado en el nodo. Desbloquéalo en RaspiBlitz (menú → LND → UNLOCK, contraseña C).",
                    "O LND está bloqueado no nó. Desbloqueie-o no RaspiBlitz (menu → LND → UNLOCK, senha C).",
                    "LND sul nodo è bloccato. Sbloccalo su RaspiBlitz (menu → LND → UNLOCK, password C).",
                    "LND na węźle jest zablokowany. Odblokuj go na RaspiBlitz (menu → LND → UNLOCK, hasło C).",
                    "LND est verrouillé sur le nœud. Déverrouillez-le sur RaspiBlitz (menu → LND → UNLOCK, mot de passe C)."
                ) to LndException.Kind.LOCKED
            else -> msg.ifBlank { L("Chyba LND (HTTP $code)", "LND error (HTTP $code)", "LND-Fehler (HTTP $code)", "Error de LND (HTTP $code)", "Erro do LND (HTTP $code)", "Errore LND (HTTP $code)", "Błąd LND (HTTP $code)", "Erreur LND (HTTP $code)") } to LndException.Kind.OTHER
        }
    }

    fun info(): LnInfo {
        val j = JSONObject(request("GET", "/v1/getinfo"))
        return LnInfo(
            alias = untrusted(j.optString("alias"), 40), pubkey = j.optString("identity_pubkey"),
            activeChannels = j.optInt("num_active_channels"), syncedToChain = j.optBoolean("synced_to_chain"),
            version = untrusted(j.optString("version").substringBefore(" "), 30),
        )
    }

    fun balance(): LnBalance {
        val j = JSONObject(request("GET", "/v1/balance/channels"))
        fun sat(k: String) = j.optJSONObject(k)?.optString("sat")?.toLongOrNull() ?: 0L
        return LnBalance(sat("local_balance"), sat("remote_balance"), sat("pending_open_local_balance"))
    }

    /** Jméno a barva uzlu z mapy sítě (null, pokud ho uzel ještě nezná). */
    fun nodeAlias(pubkey: String): Pair<String?, String?> = aliasCache[pubkey] ?: try {
        val n = JSONObject(request("GET", "/v1/graph/node/$pubkey?include_channels=false")).optJSONObject("node")
        ((n?.optString("alias")?.let { untrusted(it, 40) }?.takeIf { it.isNotBlank() }) to n?.optString("color")
            ?.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) }).also { if (it.first != null) aliasCache[pubkey] = it }
    } catch (e: LndException) {
        null to null
    }

    /**
     * Záloha kanálů (Static Channel Backup) – stejný obsah jako soubor channel.backup na uzlu.
     * Je zašifrovaná slovy LND, bez nich je k ničemu. Stačí oprávnění offchain:read.
     */
    fun channelBackup(): ByteArray {
        val j = JSONObject(request("GET", "/v1/channels/backup"))
        val b64 = j.optJSONObject("multi_chan_backup")?.optString("multi_chan_backup").orEmpty()
        require(b64.isNotBlank()) { L("Uzel neposlal zálohu kanálů.", "The node sent no channel backup.", "Die Node hat kein Kanal-Backup gesendet.", "El nodo no envió ninguna copia de seguridad de canales.", "O nó não enviou nenhum backup dos canais.", "Il nodo non ha inviato alcun backup dei canali.", "Węzeł nie wysłał kopii kanałów.", "Le nœud n'a envoyé aucune sauvegarde des canaux.") }
        return java.util.Base64.getDecoder().decode(b64)
    }

    /** Nechá uzel ověřit, že záloha je platná (dá se z ní obnovit). */
    fun verifyChannelBackup(data: ByteArray) {
        val body = JSONObject().put(
            "multi_chan_backup",
            JSONObject().put("multi_chan_backup", java.util.Base64.getEncoder().encodeToString(data))
        )
        request("POST", "/v1/channels/backup/verify", body)
    }

    /** Otevřené i otevírající se kanály. */
    fun channels(): List<LnChannel> {
        val out = mutableListOf<LnChannel>()
        val open = JSONObject(request("GET", "/v1/channels")).optJSONArray("channels")
        for (i in 0 until (open?.length() ?: 0)) {
            val c = open!!.getJSONObject(i)
            val pk = c.optString("remote_pubkey")
            val (alias, color) = nodeAlias(pk)
            out += LnChannel(
                peerPubkey = pk, peerAlias = alias, peerColor = color,
                capacitySat = c.optString("capacity").toLongOrNull() ?: 0,
                localSat = c.optString("local_balance").toLongOrNull() ?: 0,
                remoteSat = c.optString("remote_balance").toLongOrNull() ?: 0,
                reserveSat = c.optJSONObject("local_constraints")?.optString("chan_reserve_sat")?.toLongOrNull() ?: 0,
                active = c.optBoolean("active"), pending = false,
                private = c.optBoolean("private"), initiator = c.optBoolean("initiator"),
                channelPoint = c.optString("channel_point"),
                sentSat = c.optString("total_satoshis_sent").toLongOrNull() ?: 0,
                receivedSat = c.optString("total_satoshis_received").toLongOrNull() ?: 0,
            )
        }
        val pend = JSONObject(request("GET", "/v1/channels/pending")).optJSONArray("pending_open_channels")
        for (i in 0 until (pend?.length() ?: 0)) {
            val c = pend!!.getJSONObject(i).optJSONObject("channel") ?: continue
            val pk = c.optString("remote_node_pub")
            val (alias, color) = nodeAlias(pk)
            out += LnChannel(
                peerPubkey = pk, peerAlias = alias, peerColor = color,
                capacitySat = c.optString("capacity").toLongOrNull() ?: 0,
                localSat = c.optString("local_balance").toLongOrNull() ?: 0,
                remoteSat = c.optString("remote_balance").toLongOrNull() ?: 0,
                reserveSat = 0, active = false, pending = true,
                private = c.optBoolean("private"), initiator = c.optString("initiator") == "INITIATOR_LOCAL",
                channelPoint = c.optString("channel_point"),
            )
        }
        return out.sortedWith(compareBy({ it.pending }, { !it.active }, { -it.capacitySat }))
    }

    fun decode(paymentRequest: String): LnDecoded {
        val pr = cleanInvoice(paymentRequest)
        val j = JSONObject(request("GET", "/v1/payreq/" + URLEncoder.encode(pr, "UTF-8")))
        return LnDecoded(
            paymentRequest = pr,
            // Přesná částka je v tisícinách satoshi. Zlomek se zaokrouhlí NAHORU, aby limit ani souhrn neukazovaly
            // méně, než faktura žádá (kontrola 19, A8). Faktura pod 1 sat se tak nebere jako „bez částky“.
            amountSat = invoiceSat(j.optString("num_msat").toLongOrNull(), j.optString("num_satoshis").toLongOrNull()),
            description = j.optString("description"),
            destination = j.optString("destination"),
            paymentHash = j.optString("payment_hash"),
            timestamp = j.optString("timestamp").toLongOrNull() ?: 0L,
            expirySec = j.optString("expiry").toLongOrNull() ?: 3600L,
        )
    }

    /**
     * Zaplatí fakturu. [amountSat] jen u faktur bez částky. Čeká na výsledek (max ~60 s).
     * [feeLimitSat] = nejvyšší poplatek, který jsme ochotni za doručení zaplatit.
     */
    fun pay(paymentRequest: String, feeLimitSat: Long, amountSat: Long? = null): LnPayResult {
        val body = JSONObject()
            .put("payment_request", cleanInvoice(paymentRequest))
            .put("timeout_seconds", 60)
            .put("fee_limit_sat", feeLimitSat.toString())
            .put("no_inflight_updates", true)
        if (amountSat != null && amountSat > 0) body.put("amt", amountSat.toString())
        val text = try {
            request("POST", "/v2/router/send", body, timeoutMs = 90_000)
        } catch (e: LndException) {
            // Odmítnutí před odesláním (už zaplaceno, vlastní faktura, vypršelo…) přijde jako HTTP chyba.
            if (e.kind != LndException.Kind.OTHER) throw e
            return LnPayResult(false, 0, null, translateFailure(e.message.orEmpty()))
        } catch (e: java.io.IOException) {
            // Spojení se vůbec nenavázalo → nic neodešlo, běžná chyba spojení. Cokoli pozdějšího (výpadek při
            // čekání na odpověď, vypršení času) znamená, že uzel platbu mohl odeslat (kontrola 20, nález 2).
            if (failedBeforeSending(e)) throw e
            throw LnPayUnknownException()
        }
        return parsePayStream(text)
    }

    fun addInvoice(amountSat: Long, memo: String, expirySec: Long = 3600): LnInvoice {
        val j = JSONObject(request("POST", "/v1/invoices", JSONObject()
            .put("value", amountSat.toString()).put("memo", memo).put("expiry", expirySec.toString())
            .put("private", true)))
        val rHash = Base64.getDecoder().decode(j.getString("r_hash")).joinToString("") { "%02x".format(it) }
        return LnInvoice(j.getString("payment_request"), rHash, amountSat, memo)
    }

    /** true = faktura je zaplacená. */
    fun isSettled(rHashHex: String): Boolean {
        val j = JSONObject(request("GET", "/v1/invoice/$rHashHex"))
        return j.optString("state") == "SETTLED" || j.optBoolean("settled")
    }

    fun history(limit: Int = 30): List<LnHistoryItem> {
        val out = mutableListOf<LnHistoryItem>()
        val pays = JSONObject(request("GET", "/v1/payments?reversed=true&max_payments=$limit")).optJSONArray("payments")
        for (i in 0 until (pays?.length() ?: 0)) {
            val p = pays!!.getJSONObject(i)
            if (p.optString("status") != "SUCCEEDED") continue
            val hash = p.optString("payment_hash")
            out += LnHistoryItem(
                false, p.optString("value_sat").toLongOrNull() ?: 0, p.optString("fee_sat").toLongOrNull() ?: 0,
                (p.optString("creation_time_ns").toLongOrNull() ?: 0) / 1_000_000_000, "", "p:$hash"
            )
        }
        val invs = JSONObject(request("GET", "/v1/invoices?reversed=true&num_max_invoices=$limit"))
            .optJSONArray("invoices")
        for (i in 0 until (invs?.length() ?: 0)) {
            val v = invs!!.getJSONObject(i)
            if (v.optString("state") != "SETTLED") continue
            out += LnHistoryItem(
                true, v.optString("amt_paid_sat").toLongOrNull() ?: v.optString("value").toLongOrNull() ?: 0, 0,
                v.optString("settle_date").toLongOrNull() ?: 0, v.optString("memo"), "i:${v.optString("add_index")}"
            )
        }
        return out.sortedByDescending { it.time }.take(limit)
    }

    companion object {
        /** Největší odpověď LND, kterou klient přijme (8 MB). */
        const val MAX_RESPONSE = 8 * 1024 * 1024
        /** Jen zjistí otisk certifikátu uzlu (TLS handshake) – nic se neposílá, žádný klíč. */
        fun probeFingerprint(hostPort: String): String {
            var seen: String? = null
            val capture = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
                    throw CertificateException("not a server")
                override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String?) {
                    if (chain.isEmpty()) throw CertificateException(
                        L("Uzel neposlal certifikát", "The node sent no certificate", "Die Node hat kein Zertifikat gesendet", "El nodo no envió ningún certificado", "O nó não enviou nenhum certificado", "Il nodo non ha inviato alcun certificato", "Węzeł nie wysłał certyfikatu", "Le nœud n'a envoyé aucun certificat")
                    )
                    seen = sha256Fingerprint(chain[0])
                }
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(capture), null) }
            val host = hostPort.substringBeforeLast(":").removePrefix("[").removeSuffix("]")
            val port = hostPort.substringAfterLast(":").toInt()
            java.net.Socket().use { raw ->
                raw.connect(java.net.InetSocketAddress(host, port), 10_000)
                raw.soTimeout = 10_000
                (ctx.socketFactory.createSocket(raw, host, port, false) as javax.net.ssl.SSLSocket)
                    .use { it.startHandshake() }
            }
            return seen ?: throw IOException(
                L("Certifikát uzlu se nepodařilo přečíst", "Could not read the node certificate", "Das Zertifikat der Node konnte nicht gelesen werden", "No se pudo leer el certificado del nodo", "Não foi possível ler o certificado do nó", "Impossibile leggere il certificato del nodo", "Nie udało się odczytać certyfikatu węzła", "Impossible de lire le certificat du nœud")
            )
        }

        /** Jména uzlů se mění zřídka – pamatujeme si je po dobu běhu aplikace. */
        private val aliasCache = java.util.concurrent.ConcurrentHashMap<String, Pair<String?, String?>>()

        /** Odstraní předponu lightning: a mezery; QR kódy bývají velkými písmeny. */
        fun cleanInvoice(raw: String): String {
            var s = raw.trim()
            if (s.startsWith("lightning:", ignoreCase = true)) s = s.substring("lightning:".length)
            // bitcoin:…?lightning=lnbc… (sjednocený QR)
            if (s.startsWith("bitcoin:", ignoreCase = true) && s.contains("lightning=", ignoreCase = true))
                s = s.substring(s.indexOf("lightning=", ignoreCase = true) + "lightning=".length).substringBefore("&")
            return s.replace("\\s".toRegex(), "").lowercase()
        }

        fun looksLikeInvoice(raw: String): Boolean {
            val s = cleanInvoice(raw)
            return s.startsWith("lnbc") && s.length > 50
        }

        /** Výsledek /v2/router/send – po řádcích JSON, poslední obsahuje konečný stav. */
        fun parsePayStream(text: String): LnPayResult {
            val lines = text.lines().map { it.trim() }.filter { it.startsWith("{") }
            if (lines.isEmpty()) throw IOException(
                L("Uzel nevrátil výsledek platby.", "The node returned no payment result.", "Die Node hat kein Zahlungsergebnis zurückgegeben.", "El nodo no devolvió ningún resultado del pago.", "O nó não retornou nenhum resultado do pagamento.", "Il nodo non ha restituito alcun esito del pagamento.", "Węzeł nie zwrócił wyniku płatności.", "Le nœud n'a renvoyé aucun résultat de paiement.")
            )
            val last = JSONObject(lines.last())
            last.optJSONObject("error")?.let { e ->
                val m = e.optString("message")
                return LnPayResult(false, 0, null, translateFailure(m))
            }
            val r = last.optJSONObject("result") ?: last
            return when (r.optString("status")) {
                "SUCCEEDED" -> LnPayResult(
                    true, r.optString("fee_sat").toLongOrNull() ?: 0, r.optString("payment_preimage"), null
                )
                "FAILED" -> LnPayResult(false, 0, null, translateFailure(r.optString("failure_reason")))
                else -> LnPayResult(
                    false, 0, null,
                    L(
                        "Platba zatím není dokončená (stav ${untrusted(r.optString("status"), 30)}). Zkontrolujte ji za chvíli v historii.",
                        "The payment isn't finished yet (status ${untrusted(r.optString("status"), 30)}). Check it in the history in a moment.",
                        "Die Zahlung ist noch nicht abgeschlossen (Status ${untrusted(r.optString("status"), 30)}). Sieh gleich im Verlauf nach.",
                        "El pago aún no ha terminado (estado ${untrusted(r.optString("status"), 30)}). Compruébalo en el historial dentro de un momento.",
                        "O pagamento ainda não terminou (status ${untrusted(r.optString("status"), 30)}). Confira no histórico daqui a pouco.",
                        "Il pagamento non è ancora concluso (stato ${untrusted(r.optString("status"), 30)}). Controllalo tra poco nella cronologia.",
                        "Płatność jeszcze się nie zakończyła (stan ${untrusted(r.optString("status"), 30)}). Sprawdź ją za chwilę w historii.",
                        "Le paiement n'est pas encore terminé (état ${untrusted(r.optString("status"), 30)}). Vérifiez-le dans l'historique dans un instant."
                    )
                )
            }
        }

        fun translateFailure(reason: String): String = when {
            reason.contains("NO_ROUTE") -> L(
                "Nenašla se cesta k příjemci. Zkuste to za chvíli znovu, nebo zvyšte limit poplatku.",
                "No route to the recipient found. Try again in a moment, or raise the fee limit.",
                "Keine Route zum Empfänger gefunden. Versuche es gleich noch einmal oder erhöhe das Gebührenlimit.",
                "No se encontró ruta hasta el destinatario. Inténtalo de nuevo en un momento o sube el límite de comisión.",
                "Nenhuma rota até o destinatário foi encontrada. Tente de novo daqui a pouco ou aumente o limite de taxa.",
                "Nessun percorso verso il destinatario. Riprova tra poco oppure alza il limite della commissione.",
                "Nie znaleziono trasy do odbiorcy. Spróbuj za chwilę albo podnieś limit opłaty.",
                "Aucun chemin trouvé vers le destinataire. Réessayez dans un instant ou augmentez la limite de frais."
            )
            reason.contains("INSUFFICIENT_BALANCE") -> L(
                "Na kanálu není dost prostředků (včetně poplatku).",
                "Not enough funds in the channel (including the fee).",
                "Nicht genug Guthaben im Kanal (einschließlich Gebühr).",
                "No hay fondos suficientes en el canal (incluida la comisión).",
                "Não há fundos suficientes no canal (incluindo a taxa).",
                "Fondi insufficienti nel canale (commissione inclusa).",
                "Za mało środków w kanale (wraz z opłatą).",
                "Fonds insuffisants dans le canal (frais compris)."
            )
            reason.contains("TIMEOUT") -> L(
                "Platba nestihla doběhnout. Peníze neodešly, zkuste to znovu.",
                "The payment timed out. No money was sent, try again.",
                "Zeitüberschreitung bei der Zahlung. Es wurde kein Geld gesendet, versuche es erneut.",
                "El pago agotó el tiempo de espera. No se envió dinero; inténtalo de nuevo.",
                "O pagamento expirou. Nenhum dinheiro foi enviado; tente de novo.",
                "Il pagamento è scaduto. Non è stato inviato denaro, riprova.",
                "Upłynął czas płatności. Nie wysłano pieniędzy, spróbuj ponownie.",
                "Le paiement a expiré. Aucun argent n'a été envoyé, réessayez."
            )
            reason.contains("INCORRECT_PAYMENT_DETAILS") -> L(
                "Příjemce platbu odmítl (faktura už je zaplacená, vypršela nebo nesedí částka).",
                "The recipient rejected the payment (invoice already paid, expired or the amount doesn't match).",
                "Der Empfänger hat die Zahlung abgelehnt (Rechnung bereits bezahlt, abgelaufen oder der Betrag stimmt nicht).",
                "El destinatario rechazó el pago (factura ya pagada, caducada o el importe no coincide).",
                "O destinatário rejeitou o pagamento (fatura já paga, expirada ou o valor não confere).",
                "Il destinatario ha rifiutato il pagamento (fattura già pagata, scaduta o importo non corrispondente).",
                "Odbiorca odrzucił płatność (faktura już opłacona, wygasła albo kwota się nie zgadza).",
                "Le destinataire a refusé le paiement (facture déjà payée, expirée ou montant incorrect)."
            )
            reason.contains("already paid", true) || reason.contains("ALREADY_PAID", true) ->
                L("Tahle faktura už je zaplacená.", "This invoice is already paid.", "Diese Rechnung ist bereits bezahlt.", "Esta factura ya está pagada.", "Esta fatura já foi paga.", "Questa fattura è già pagata.", "Ta faktura jest już opłacona.", "Cette facture est déjà payée.")
            reason.contains("self-payments", true) ->
                L("Nelze platit fakturu vlastního uzlu.", "You can't pay your own node's invoice.", "Du kannst keine Rechnung deiner eigenen Node bezahlen.", "No puedes pagar una factura de tu propio nodo.", "Você não pode pagar uma fatura do seu próprio nó.", "Non puoi pagare una fattura del tuo stesso nodo.", "Nie możesz zapłacić faktury własnego węzła.", "Vous ne pouvez pas payer une facture de votre propre nœud.")
            reason.contains("invoice expired", true) -> L(
                "Faktura vypršela. Požádejte příjemce o novou.",
                "The invoice has expired. Ask the recipient for a new one.",
                "Die Rechnung ist abgelaufen. Bitte den Empfänger um eine neue.",
                "La factura ha caducado. Pide una nueva al destinatario.",
                "A fatura expirou. Peça uma nova ao destinatário.",
                "La fattura è scaduta. Chiedine una nuova al destinatario.",
                "Faktura wygasła. Poproś odbiorcę o nową.",
                "La facture a expiré. Demandez-en une nouvelle au destinataire."
            )
            else -> untrusted(reason, 120).let { r -> L("Platba se nezdařila: $r", "The payment failed: $r", "Die Zahlung ist fehlgeschlagen: $r", "El pago ha fallado: $r", "O pagamento falhou: $r", "Pagamento non riuscito: $r", "Płatność nie powiodła się: $r", "Le paiement a échoué : $r") }
        }
    }
}
