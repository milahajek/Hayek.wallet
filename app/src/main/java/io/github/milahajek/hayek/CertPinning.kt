package io.github.milahajek.hayek

import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * Kontrola certifikátu vlastního uzlu („připnutí“, TOFU – trust on first use).
 *
 * Domácí uzly (RaspiBlitz, Umbrel…) používají certifikát podepsaný samy sebou, takže běžné ověření
 * přes certifikační autority nejde. Místo toho si při prvním spojení zapamatujeme otisk (SHA-256)
 * certifikátu a příště přijmeme jen ten. Kdyby se někdo v síti vydával za váš uzel, otisk nebude
 * sedět a spojení se odmítne.
 *
 * BDK neumí certifikát připnout sama, proto před každým připojením certifikát uzlu nejdřív
 * zkontrolujeme vlastním krátkým TLS spojením. Když nesedí, BDK se k uzlu vůbec nepřipojí.
 */
interface PinStore {
    fun get(hostPort: String): String?
    fun set(hostPort: String, fingerprint: String)
}

class CertMismatchException(val hostPort: String, val expected: String, val actual: String) :
    Exception("CERT_MISMATCH")

/** První spojení: certifikát ještě nebyl potvrzen uživatelem – spojení se přeruší dřív, než server dostane jediný dotaz. */
class NewCertException(val hostPort: String, val fingerprint: String) : Exception("NEW_CERT")

fun isNewCert(e: Throwable?): NewCertException? {
    var t = e; var depth = 0
    while (t != null && depth++ < 10) { if (t is NewCertException) return t; t = t.cause }
    return null
}

fun sha256Fingerprint(cert: X509Certificate): String =
    MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(":") { "%02X".format(it) }

/**
 * Zjistí otisk certifikátu uzlu krátkým TLS spojením a porovná ho s uloženým.
 * Při prvním spojení otisk uloží (TOFU), při neshodě vyhodí CertMismatchException.
 * Volá se před každým připojením BDK k uzlu.
 */
fun verifyServerCert(host: String, port: Int, store: PinStore): String {
    val hostPort = "$host:$port"
    var seen: String? = null
    val capture = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
            throw CertificateException("not a server")
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String?) {
            if (chain.isEmpty()) throw CertificateException(
                L("Server neposlal certifikát", "The server sent no certificate", "Der Server hat kein Zertifikat gesendet", "El servidor no envió ningún certificado", "O servidor não enviou nenhum certificado", "Il server non ha inviato alcun certificato", "Serwer nie wysłał certyfikatu", "Le serveur n'a envoyé aucun certificat")
            )
            seen = sha256Fingerprint(chain[0])
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
    val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(capture), null) }
    Socket().use { raw ->
        raw.connect(InetSocketAddress(host, port), 10_000)
        raw.soTimeout = 10_000
        (ctx.socketFactory.createSocket(raw, host, port, false) as SSLSocket).use { it.startHandshake() }
    }
    val fp = seen ?: throw CertificateException(
        L("Certifikát se nepodařilo přečíst", "Could not read the certificate", "Das Zertifikat konnte nicht gelesen werden", "No se pudo leer el certificado", "Não foi possível ler o certificado", "Impossibile leggere il certificato", "Nie udało się odczytać certyfikatu", "Impossible de lire le certificat")
    )
    val pinned = store.get(hostPort)
    when {
        pinned == null -> store.set(hostPort, fp)
        pinned != fp -> throw CertMismatchException(hostPort, pinned, fp)
    }
    return fp
}

/**
 * Očistí adresu serveru od neviditelných znaků a mezer, které umí vložit klávesnice,
 * sjednotí různé druhy dvojteček a malá písmena ve schématu.
 */
fun normalizeServerUrl(input: String): String {
    val cleaned = input
        .replace('：', ':').replace('꞉', ':').replace('∶', ':').replace('﹕', ':')
        .filter { c -> !c.isWhitespace() && Character.getType(c) != Character.FORMAT.toInt() && c != '\uFEFF' }
    val lower = cleaned.lowercase()
    return when {
        lower.startsWith("ssl://") -> "ssl://" + cleaned.substring(6)
        lower.startsWith("tcp://") -> "tcp://" + cleaned.substring(6)
        else -> cleaned
    }
}

/** Rozloží „ssl://host:port“ / „tcp://host:port“. */
data class ServerAddr(val ssl: Boolean, val host: String, val port: Int) {
    val hostPort get() = "$host:$port"

    companion object {
        fun parse(url: String): ServerAddr {
            val u = normalizeServerUrl(url)
            if (u.count { it == ':' } > 2 || u.indexOf("://", 6) >= 0)
                throw IllegalArgumentException(
                    L(
                        "Adresa obsahuje víc adres najednou – smažte pole (✕) a zadejte jednu",
                        "The field contains several addresses – clear it (✕) and enter one",
                        "Das Feld enthält mehrere Adressen – leere es (✕) und gib eine ein",
                        "El campo contiene varias direcciones: bórralo (✕) e introduce una sola",
                        "O campo contém vários endereços: limpe-o (✕) e digite apenas um",
                        "Il campo contiene più indirizzi – svuotalo (✕) e inseriscine uno",
                        "Pole zawiera kilka adresów – wyczyść je (✕) i wpisz jeden",
                        "Le champ contient plusieurs adresses – videz-le (✕) et saisissez-en une"
                    )
                )
            val ssl = when {
                u.startsWith("ssl://") -> true
                u.startsWith("tcp://") -> false
                else -> throw IllegalArgumentException(
                    L("Adresa musí začínat ssl:// nebo tcp://", "The address must start with ssl:// or tcp://", "Die Adresse muss mit ssl:// oder tcp:// beginnen", "La dirección debe empezar por ssl:// o tcp://", "O endereço deve começar com ssl:// ou tcp://", "L'indirizzo deve iniziare con ssl:// o tcp://", "Adres musi zaczynać się od ssl:// lub tcp://", "L'adresse doit commencer par ssl:// ou tcp://")
                )
            }
            val rest = u.substringAfter("://").trimEnd('/')
            val host = rest.substringBeforeLast(":")
            val portText = rest.substringAfterLast(":", "")
            val port = portText.toIntOrNull()
                ?: throw IllegalArgumentException(
                    if (!rest.contains(':')) L(
                        "V adrese chybí dvojtečka a číslo portu (např. :50002)",
                        "The address is missing a colon and port number (e.g. :50002)",
                        "In der Adresse fehlen Doppelpunkt und Portnummer (z. B. :50002)",
                        "A la dirección le faltan los dos puntos y el número de puerto (p. ej. :50002)",
                        "Faltam os dois-pontos e o número da porta no endereço (ex.: :50002)",
                        "All'indirizzo mancano i due punti e il numero di porta (es. :50002)",
                        "W adresie brakuje dwukropka i numeru portu (np. :50002)",
                        "Il manque à l'adresse les deux-points et le numéro de port (p. ex. :50002)"
                    )
                    else L(
                        "Za poslední dvojtečkou musí být jen číslo portu, je tam „$portText“",
                        "Only a port number may follow the last colon, found „$portText“",
                        "Nach dem letzten Doppelpunkt darf nur eine Portnummer stehen, gefunden: „$portText“",
                        "Tras los últimos dos puntos solo puede ir un número de puerto; se encontró „$portText“",
                        "Depois dos últimos dois-pontos só pode vir um número de porta; encontrado „$portText“",
                        "Dopo gli ultimi due punti può seguire solo un numero di porta, trovato «$portText»",
                        "Po ostatnim dwukropku może być tylko numer portu, znaleziono „$portText”",
                        "Seul un numéro de port peut suivre les derniers deux-points, trouvé « $portText »"
                    )
                )
            require(host.isNotBlank()) {
                L("V adrese chybí IP nebo název uzlu", "The address is missing the node's IP or name", "In der Adresse fehlt die IP oder der Name der Node", "A la dirección le falta la IP o el nombre del nodo", "Falta o IP ou o nome do nó no endereço", "All'indirizzo manca l'IP o il nome del nodo", "W adresie brakuje IP lub nazwy węzła", "Il manque à l'adresse l'IP ou le nom du nœud")
            }
            // Nešifrované spojení jde odposlechnout i podvrhnout (falešné zůstatky, poplatky, „potvrzené“ platby).
            // Povolíme ho jen tam, kde to dává smysl: domácí síť, tento telefon,
            // Tor (.onion – jen s Torem v telefonu, např. Orbot jako VPN).
            require(ssl || isPrivateHost(host)) {
                L(
                    "Nešifrované tcp:// jde jen v domácí síti (192.168…, 10…, .local) nebo přes Tor (.onion). Pro server na internetu použijte ssl://.",
                    "Unencrypted tcp:// is only allowed on a home network (192.168…, 10…, .local) or over Tor (.onion). Use ssl:// for a server on the internet.",
                    "Unverschlüsseltes tcp:// ist nur im Heimnetz (192.168…, 10…, .local) oder über Tor (.onion) erlaubt. Verwende ssl:// für einen Server im Internet.",
                    "tcp:// sin cifrar solo se permite en una red doméstica (192.168…, 10…, .local) o a través de Tor (.onion). Usa ssl:// para un servidor en internet.",
                    "tcp:// sem criptografia só é permitido em uma rede doméstica (192.168…, 10…, .local) ou via Tor (.onion). Use ssl:// para um servidor na internet.",
                    "tcp:// non cifrato è consentito solo nella rete di casa (192.168…, 10…, .local) o tramite Tor (.onion). Per un server su internet usa ssl://.",
                    "Nieszyfrowane tcp:// jest dozwolone tylko w sieci domowej (192.168…, 10…, .local) lub przez Tor (.onion). Dla serwera w internecie użyj ssl://.",
                    "Le tcp:// non chiffré n'est autorisé que sur le réseau domestique (192.168…, 10…, .local) ou via Tor (.onion). Pour un serveur sur internet, utilisez ssl://."
                )
            }
            return ServerAddr(ssl, host, port)
        }
    }
}

/** Přijme jakýkoli certifikát – POUZE pro krok „TLS (Java)“ v diagnostice, nikdy pro skutečnou práci s peněženkou. */
@android.annotation.SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
private object DiagnosticOnlyTrust : X509TrustManager {
    override fun checkClientTrusted(c: Array<out X509Certificate>?, a: String?) =
        throw CertificateException("not a server")
    override fun checkServerTrusted(c: Array<out X509Certificate>?, a: String?) {}
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

/** Pozná výpis diagnostiky spojení v kterémkoli jazyce aplikace (kvůli tlačítku „Kopírovat“ a menšímu písmu). */
fun isDiagnosticsText(msg: String): Boolean =
    listOf(
        "Diagnostika", "diagnostika", "Diagnostics", "diagnostics", "Diagnose", "Diagnóstico",
        "Diagnostica", "Diagnostyka", "diagnostyka", "Diagnostic", "diagnostic",
    ).any { it in msg }

/**
 * Podrobná diagnostika spojení s uzlem – krok po kroku, každý krok samostatně.
 * Výsledek je text pro uživatele (aby šlo přesně zjistit, kde se spojení zastaví).
 */
fun diagnoseConnection(url: String, pins: PinStore): String {
    val out = StringBuilder()
    fun step(name: String, block: () -> String) {
        val t0 = System.currentTimeMillis()
        try {
            val r = block()
            out.append("✔ $name (${System.currentTimeMillis() - t0} ms)").append(if (r.isNotEmpty()) "\n   $r" else "")
                .append('\n')
        } catch (e: Throwable) {
            val root = generateSequence(e) { it.cause }.last()
            out.append("✘ $name: ${e::class.simpleName}: ${e.message}")
            if (root !== e) out.append(" ← ${root::class.simpleName}: ${root.message}")
            out.append('\n')
        }
    }
    val addr = try { ServerAddr.parse(url) } catch (e: Exception) {
        return L("✘ Adresa: ${e.message}", "✘ Address: ${e.message}", "✘ Adresse: ${e.message}", "✘ Dirección: ${e.message}", "✘ Endereço: ${e.message}", "✘ Indirizzo: ${e.message}", "✘ Adres: ${e.message}", "✘ Adresse : ${e.message}")
    }
    out.append(
        L(
            "Diagnostika ${addr.hostPort} (${if (addr.ssl) "ssl" else "tcp"})\n",
            "Diagnostics ${addr.hostPort} (${if (addr.ssl) "ssl" else "tcp"})\n",
            "Diagnose ${addr.hostPort} (${if (addr.ssl) "ssl" else "tcp"})\n",
            "Diagnóstico ${addr.hostPort} (${if (addr.ssl) "ssl" else "tcp"})\n",
            "Diagnóstico ${addr.hostPort} (${if (addr.ssl) "ssl" else "tcp"})\n",
            "Diagnostica ${addr.hostPort} (${if (addr.ssl) "ssl" else "tcp"})\n",
            "Diagnostyka ${addr.hostPort} (${if (addr.ssl) "ssl" else "tcp"})\n",
            "Diagnostic ${addr.hostPort} (${if (addr.ssl) "ssl" else "tcp"})\n"
        )
    )
    step(L("1 TCP spojení", "1 TCP connection", "1 TCP-Verbindung", "1 Conexión TCP", "1 Conexão TCP", "1 Connessione TCP", "1 Połączenie TCP", "1 Connexion TCP")) {
        Socket().use { it.connect(InetSocketAddress(addr.host, addr.port), 8000) }; ""
    }
    if (addr.ssl) {
        step("2 TLS (Java)") {
            // Jen diagnostika: zjišťuje, jestli TLS vůbec funguje (i když certifikát nesedí – to ukáže krok 3).
            // Posílá se jen dotaz na verzi serveru, žádné adresy ani jiné údaje peněženky.
            val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(DiagnosticOnlyTrust), null) }
            Socket().use { raw ->
                raw.connect(InetSocketAddress(addr.host, addr.port), 8000); raw.soTimeout = 8000
                (ctx.socketFactory.createSocket(raw, addr.host, addr.port, false) as SSLSocket).use { s ->
                    s.startHandshake()
                    val sess = s.session
                    s.outputStream.write(
                        "{\"id\":1,\"method\":\"server.version\",\"params\":[\"diag\",\"1.4\"]}\n".toByteArray()
                    )
                    s.outputStream.flush()
                    val line = readLineBounded(s.inputStream, 4096) ?: L("(žádná odpověď)", "(no response)", "(keine Antwort)", "(sin respuesta)", "(sem resposta)", "(nessuna risposta)", "(brak odpowiedzi)", "(pas de réponse)")
                    L(
                        "${sess.protocol} ${sess.cipherSuite}\n   odpověď: ${untrusted(line, 80)}",
                        "${sess.protocol} ${sess.cipherSuite}\n   response: ${untrusted(line, 80)}",
                        "${sess.protocol} ${sess.cipherSuite}\n   Antwort: ${untrusted(line, 80)}",
                        "${sess.protocol} ${sess.cipherSuite}\n   respuesta: ${untrusted(line, 80)}",
                        "${sess.protocol} ${sess.cipherSuite}\n   resposta: ${untrusted(line, 80)}",
                        "${sess.protocol} ${sess.cipherSuite}\n   risposta: ${untrusted(line, 80)}",
                        "${sess.protocol} ${sess.cipherSuite}\n   odpowiedź: ${untrusted(line, 80)}",
                        "${sess.protocol} ${sess.cipherSuite}\n   réponse : ${untrusted(line, 80)}"
                    )
                }
            }
        }
        step(L("3 Otisk certifikátu", "3 Certificate fingerprint", "3 Fingerabdruck des Zertifikats", "3 Huella del certificado", "3 Impressão digital do certificado", "3 Impronta del certificato", "3 Odcisk certyfikatu", "3 Empreinte du certificat")) {
            val fp = verifyServerCert(addr.host, addr.port, object : PinStore {
                override fun get(hostPort: String) = pins.get(hostPort)
                override fun set(hostPort: String, fingerprint: String) {}
            })
            val p = pins.get(addr.hostPort)
            "${fp.take(23)}… " + when (p) {
                null -> L("(zatím neuložen)", "(not saved yet)", "(noch nicht gespeichert)", "(aún no guardada)", "(ainda não salva)", "(non ancora salvata)", "(jeszcze nie zapisany)", "(pas encore enregistrée)")
                fp -> L("(sedí s uloženým)", "(matches the saved one)", "(stimmt mit dem gespeicherten überein)", "(coincide con la guardada)", "(confere com a salva)", "(corrisponde a quella salvata)", "(zgadza się z zapisanym)", "(correspond à celle enregistrée)")
                else -> L("(NESEDÍ s uloženým ${p.take(11)}…)", "(DOES NOT match the saved ${p.take(11)}…)", "(stimmt NICHT mit dem gespeicherten ${p.take(11)}… überein)", "(NO coincide con la guardada ${p.take(11)}…)", "(NÃO confere com a salva ${p.take(11)}…)", "(NON corrisponde a quella salvata ${p.take(11)}…)", "(NIE zgadza się z zapisanym ${p.take(11)}…)", "(NE correspond PAS à celle enregistrée ${p.take(11)}…)")
            }
        }
    }
    step(L("4 BDK přímo", "4 BDK directly", "4 BDK direkt", "4 BDK directamente", "4 BDK diretamente", "4 BDK direttamente", "4 BDK bezpośrednio", "4 BDK directement")) {
        val c = org.bitcoindevkit.ElectrumClient(url.trim(), null, 15.toUByte(), 0.toUByte(), false)
        val f = c.serverFeatures()
        val h = c.blockHeadersSubscribe().height
        untrusted(f.serverVersion, 60).let { v ->
            L("$v, blok $h", "$v, block $h", "$v, Block $h", "$v, bloque $h", "$v, bloco $h", "$v, blocco $h", "$v, blok $h", "$v, bloc $h")
        }
    }
    step(L("5 BDK podruhé", "5 BDK second attempt", "5 BDK zweiter Versuch", "5 BDK segundo intento", "5 BDK segunda tentativa", "5 BDK secondo tentativo", "5 BDK druga próba", "5 BDK deuxième tentative")) {
        val c = org.bitcoindevkit.ElectrumClient(url.trim(), null, 15.toUByte(), 0.toUByte(), false)
        untrusted(c.serverFeatures().serverVersion, 60)
    }
    if (addr.ssl && !isPublicServer(url)) step(
        L(
            "6 Ověřené spojení (přeposílač s kontrolou certifikátu)",
            "6 Verified connection (relay with certificate check)",
            "6 Geprüfte Verbindung (Relay mit Zertifikatsprüfung)",
            "6 Conexión verificada (relé con comprobación del certificado)",
            "6 Conexão verificada (relay com verificação do certificado)",
            "6 Connessione verificata (relay con controllo del certificato)",
            "6 Zweryfikowane połączenie (przekaźnik ze sprawdzeniem certyfikatu)",
            "6 Connexion vérifiée (relais avec contrôle du certificat)"
        )
    ) {
        val c = connect(url, pins)
        L(
            "${c.serverFeatures().serverVersion}, blok ${c.blockHeadersSubscribe().height}",
            "${c.serverFeatures().serverVersion}, block ${c.blockHeadersSubscribe().height}",
            "${c.serverFeatures().serverVersion}, Block ${c.blockHeadersSubscribe().height}",
            "${c.serverFeatures().serverVersion}, bloque ${c.blockHeadersSubscribe().height}",
            "${c.serverFeatures().serverVersion}, bloco ${c.blockHeadersSubscribe().height}",
            "${c.serverFeatures().serverVersion}, blocco ${c.blockHeadersSubscribe().height}",
            "${c.serverFeatures().serverVersion}, blok ${c.blockHeadersSubscribe().height}",
            "${c.serverFeatures().serverVersion}, bloc ${c.blockHeadersSubscribe().height}"
        )
    }
    if (!addr.ssl && out.contains("✘ 4") && out.contains("unexpected EOF"))
        out.append(
            L(
                "\n→ Port nejspíš čeká šifrované spojení. Zkuste ssl://${addr.hostPort}",
                "\n→ The port probably expects an encrypted connection. Try ssl://${addr.hostPort}",
                "\n→ Der Port erwartet vermutlich eine verschlüsselte Verbindung. Versuche ssl://${addr.hostPort}",
                "\n→ Probablemente el puerto espera una conexión cifrada. Prueba ssl://${addr.hostPort}",
                "\n→ A porta provavelmente espera uma conexão criptografada. Tente ssl://${addr.hostPort}",
                "\n→ La porta si aspetta probabilmente una connessione cifrata. Prova ssl://${addr.hostPort}",
                "\n→ Port prawdopodobnie oczekuje szyfrowanego połączenia. Spróbuj ssl://${addr.hostPort}",
                "\n→ Le port attend probablement une connexion chiffrée. Essayez ssl://${addr.hostPort}"
            )
        )
    return out.toString().trimEnd()
}

/**
 * Přeposílač (relay) pro vlastní uzel: BDK se připojuje jen na 127.0.0.1 a každé jeho spojení
 * se tady přepošle do NOVÉHO TLS spojení k uzlu, u kterého se certifikát porovná s připnutým otiskem.
 * Tím platí připnutí pro všechna spojení BDK, i pro automatická znovupřipojení
 * (dřív se ověřovalo jen samostatné „zkušební“ spojení a BDK si pak otevřelo vlastní bez kontroly).
 * Naslouchá jen na loopbacku, z jiného zařízení se k němu nikdo nepřipojí.
 */
class PinnedRelay private constructor(private val host: String, private val port: Int, private val store: PinStore) {
    private val hostPort = "$host:$port"
    // Výslovně IPv4 127.0.0.1: na Androidu vrací getLoopbackAddress() IPv6 ::1
    // a BDK (tcp://127.0.0.1) by se netrefilo.
    private val server = ServerSocket(0, 16, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)))
    val localPort: Int get() = server.localPort
    /** Poslední zjištěná neshoda certifikátu (aby šla ukázat uživateli). */
    @Volatile var lastMismatch: CertMismatchException? = null
        private set

    init {
        Thread({
            while (!server.isClosed) {
                val client = try { server.accept() } catch (e: Exception) { break }
                Thread({ handle(client) }, "pin-relay-conn").apply { isDaemon = true }.start()
            }
        }, "pin-relay").apply { isDaemon = true }.start()
    }

    private fun pinnedContext(): SSLContext {
        val tm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) =
                throw CertificateException("not a server")
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String?) {
                if (chain.isEmpty()) throw CertificateException(
                    L("Server neposlal certifikát", "The server sent no certificate", "Der Server hat kein Zertifikat gesendet", "El servidor no envió ningún certificado", "O servidor não enviou nenhum certificado", "Il server non ha inviato alcun certificato", "Serwer nie wysłał certyfikatu", "Le serveur n'a envoyé aucun certificat")
                )
                val fp = sha256Fingerprint(chain[0])
                // Relay se spouští až po verifyServerCert, otisk tedy už musí být uložený. Bez něj nic nepustíme.
                val pinned = store.get(hostPort) ?: throw CertificateException(
                    L("Certifikát uzlu není připnutý", "The node certificate is not pinned", "Das Zertifikat der Node ist nicht gepinnt", "El certificado del nodo no está fijado", "O certificado do nó não está fixado", "Il certificato del nodo non è fissato", "Certyfikat węzła nie jest przypięty", "Le certificat du nœud n'est pas épinglé")
                )
                if (!pinned.equals(fp, ignoreCase = true)) {
                    lastMismatch = CertMismatchException(hostPort, pinned, fp)
                    throw CertificateException(
                        L(
                            "Certifikát uzlu nesouhlasí s připnutým otiskem",
                            "The node certificate does not match the pinned fingerprint",
                            "Das Zertifikat der Node stimmt nicht mit dem gepinnten Fingerabdruck überein",
                            "El certificado del nodo no coincide con la huella fijada",
                            "O certificado do nó não confere com a impressão digital fixada",
                            "Il certificato del nodo non corrisponde all'impronta fissata",
                            "Certyfikat węzła nie zgadza się z przypiętym odciskiem",
                            "Le certificat du nœud ne correspond pas à l'empreinte épinglée"
                        )
                    )
                }
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        return SSLContext.getInstance("TLS").apply { init(null, arrayOf(tm), null) }
    }

    private fun handle(client: Socket) {
        val upstream: SSLSocket = try {
            val raw = Socket()
            raw.connect(InetSocketAddress(host, port), 10_000)
            val ssl = pinnedContext().socketFactory.createSocket(raw, host, port, true) as SSLSocket
            ssl.startHandshake()   // tady se ověří otisk; při neshodě výjimka a spojení se zavře
            ssl
        } catch (e: Exception) {
            runCatching { client.close() }
            return
        }
        client.tcpNoDelay = true
        // Electrum je dotaz–odpověď: když jedna strana skončí, ukončíme obě
        // (BDK se případně připojí znovu – a znovu se ověří certifikát).
        val closeBoth = { runCatching { client.close() }; runCatching { upstream.close() }; Unit }
        pipe(client.getInputStream(), upstream.getOutputStream(), "c2s", closeBoth)
        pipe(upstream.getInputStream(), client.getOutputStream(), "s2c", closeBoth)
    }

    private fun pipe(input: InputStream, output: OutputStream, name: String, onEnd: () -> Unit) {
        Thread({
            val buf = ByteArray(16 * 1024)
            try {
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    output.flush()
                }
            } catch (_: Exception) {
            } finally {
                onEnd()
            }
        }, "pin-relay-$name").apply { isDaemon = true }.start()
    }

    fun close() { runCatching { server.close() } }

    companion object {
        private val relays = ConcurrentHashMap<String, PinnedRelay>()

        /**
         * Jeden relay na uzel po dobu běhu aplikace – i když o něj žádá někdo jiný (kontrola plateb na pozadí).
         * Relay z úložiště otisků jen čte a všechna úložiště v aplikaci čtou stejná data, takže ho není proč měnit.
         * Kdyby se zavíral a otevíral, uvolněný místní port by mezitím mohla obsadit jiná aplikace v telefonu.
         */
        /** Zavře relay k uzlu (když uživatel jeho certifikát odmítl). */
        fun forget(hostPort: String) { relays.remove(hostPort)?.close() }

        fun forServer(host: String, port: Int, store: PinStore): PinnedRelay =
            relays.compute("$host:$port") { _, old ->
                if (old != null && !old.server.isClosed) old else PinnedRelay(host, port, store)
            }!!
    }
}

/** Adresa v domácí síti / v telefonu / v Toru – jen tam smí být nešifrované tcp://. */
fun isPrivateHost(hostIn: String): Boolean {
    val host = hostIn.trim().trim('[', ']').lowercase()
    if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa") ||
        host.endsWith(".onion")) return true
    if (host == "::1" || host.startsWith("fe80:") || host.startsWith("fc") ||
        host.startsWith("fd")) return host.contains(':')
    // Jen čistý desítkový zápis: „010.0.0.1“ by systém mohl číst osmičkově (= 8.0.0.1, adresa na internetu).
    val p = host.split('.').map { part -> part.toIntOrNull()?.takeIf { it.toString() == part } ?: return false }
    if (p.size != 4 || p.any { it !in 0..255 }) return false
    return p[0] == 10 || p[0] == 127 || (p[0] == 172 && p[1] in 16..31) || (p[0] == 192 && p[1] == 168) ||
        (p[0] == 100 && p[1] in 64..127)
}

/** Smí se k serveru připojovat práce na pozadí? Jen přes ssl:// (ověřený certifikát) – tcp:// v cizí síti by mohl
 *  na stejné adrese poslouchat kdokoli a dostal by všechny adresy peněženky. */
fun backgroundAllowed(server: String): Boolean = runCatching { ServerAddr.parse(server).ssl }.getOrDefault(false)

