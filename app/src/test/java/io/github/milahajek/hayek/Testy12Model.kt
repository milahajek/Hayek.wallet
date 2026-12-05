package io.github.milahajek.hayek

// POZNÁMKA (1.30.6): testy pocházejí z kontroly s důkazy č. 24 (Claude Code). Nálezy A, B, C, E, F, G, H, I, J jsou od
// verze 1.30.6 opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.security.keystore.UserNotAuthenticatedException
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Assume
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.InputStream
import java.io.OutputStream
import java.security.InvalidAlgorithmParameterException
import java.security.InvalidKeyException
import java.security.InvalidParameterException
import java.security.Key
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.ProviderException
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.security.spec.InvalidKeySpecException
import java.security.spec.KeySpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.SecretKeyFactorySpi
import javax.crypto.spec.SecretKeySpec

// ===========================================================================================
// KONTROLA 24 (zadání 12) – MODEL TELEFONU PRO DŮKAZNÍ TESTY. Tento soubor sám žádný test neobsahuje.
//
// CO TO JE: Robolectric nemá Android Keystore, takže třídu SecureStore dosud nešlo testovat vůbec. Tady je
// jeho náhrada jen pro testy: „čip“ (FakeChip), který se do Javy přihlásí pod jménem „AndroidKeyStore“,
// a „disk“ (FakeDisk), který napodobuje soubor nastavení „secure“ včetně selhání zápisu. SecureStore se
// NEMĚNÍ – běží jeho skutečný kód, jen proti modelu místo proti hardwaru.
//
// CO MODEL UMÍ (a z čeho vychází):
//  - klíče podle jména, vytvoření ve StrongBoxu / mimo něj, smazání, přepsání klíče stejného jména;
//  - telefon bez StrongBoxu hlásí StrongBoxUnavailableException; jde nastavit i JINOU chybu;
//  - klíč s 60s oknem bez platného ověření hlásí UserNotAuthenticatedException;
//  - klíč vázaný na otisky (hlídač) po změně otisků hlásí KeyPermanentlyInvalidatedException;
//  - hlídače nejde vytvořit bez zapsaného otisku (InvalidAlgorithmParameterException), jako na telefonu;
//  - commit(): nejdřív paměť, pak disk; když zápis selže, na disku zůstane předchozí stav a paměť je už nová;
//    každý pozdější úspěšný zápis uloží CELOU paměť (takhle se chová SharedPreferences);
//  - „pád procesu“ = nový FakeDisk z toho, co je na disku, a nový SecureStore.
//
// CO MODEL NEUMÍ: skutečné chování konkrétního čipu (rychlost, vlastní chyby výrobce), selhání uprostřed
// samotného šifrování (doFinal) a systémový dialog ověření – ten se v modelu bere jako úspěšný.
// Výsledky testů proto dokazují LOGIKU kódu peněženky, ne vlastnosti hardwaru.
//
// Kdyby prostředí odmítlo cizího poskytovatele šifer (Oracle JDK ověřuje podpis), testy se PŘESKOČÍ
// (Assume) – pak je výsledek „nespuštěno“, ne „prošlo“.
// ===========================================================================================

/** Model čipu telefonu (Android Keystore). */
class FakeChip {
    class Entry(
        val alias: String, val id: Long, val bytes: ByteArray, val strongBox: Boolean, val authRequired: Boolean,
        /** 0 = ověření pro každé použití zvlášť (dialog), jinak délka okna v sekundách. */
        val authSeconds: Int,
        /** Klíč zanikne při změně otisků (hlídač). */
        val bioBound: Boolean, val enrollStamp: Int,
    )

    val keys = LinkedHashMap<String, Entry>()
    private var nextId = 1L

    /** Má telefon samostatný bezpečnostní čip? */
    var hasStrongBox = true
    /** Chyba, kterou čip ohlásí při vytváření klíče ve StrongBoxu (null = žádná). */
    var strongBoxError: (() -> Throwable)? = null
    /** Chyba při mazání klíče (null = žádná). */
    var deleteError: (() -> Throwable)? = null
    /** Počet zapsaných otisků a „razítko“, které se změní při každém přidání / smazání všech. */
    var fingerprints = 1
    var enrollStamp = 0
    /** Platí právě 60s okno po ověření? */
    var authenticated = true
    /** Klíče, které čip (dočasně) neumí použít. */
    val broken = HashSet<String>()
    /** Klíče, které Android trvale zneplatnil (zrušený zámek obrazovky). */
    val invalidated = HashSet<String>()
    var onEvent: ((String) -> Unit)? = null

    fun event(e: String) { onEvent?.invoke(e) }
    fun addFingerprint() { fingerprints++; enrollStamp++ }
    fun removeAllFingerprints() { fingerprints = 0; enrollStamp++ }
    fun clearFaults() { broken.clear(); strongBoxError = null; deleteError = null; authenticated = true }

    /** Vytvoří klíč rovnou (příprava výchozího stavu staré instalace). */
    fun createKey(
        alias: String, strongBox: Boolean, authRequired: Boolean = true, authSeconds: Int = 60, bioBound: Boolean = false
    ): Entry {
        val e = Entry(
            alias, nextId++, ByteArray(32).also { SecureRandom().nextBytes(it) }, strongBox, authRequired, authSeconds,
            bioBound, enrollStamp
        )
        keys[alias] = e
        return e
    }

    fun seedKeys() = keys.keys.filter { it.startsWith("seed_key_") }
}

/** Klíč z modelu čipu. Bajty vydá jen tehdy, když by ho skutečný čip dovolil použít. */
class FakeKey(private val chip: FakeChip, val alias: String, val id: Long) : SecretKey {
    override fun getAlgorithm(): String = "AES"
    override fun getFormat(): String = "RAW"
    override fun getEncoded(): ByteArray {
        chip.event("use:$alias")
        val e = chip.keys[alias]?.takeIf { it.id == id } ?: throw ProviderException("model: klíč $alias už neexistuje")
        if (alias in chip.broken) throw ProviderException("model: chyba čipu u klíče $alias")
        if (alias in chip.invalidated) throw KeyPermanentlyInvalidatedException("model: klíč zneplatněn")
        if (e.bioBound && (chip.fingerprints == 0 || e.enrollStamp != chip.enrollStamp))
            throw KeyPermanentlyInvalidatedException("model: změnily se otisky")
        if (e.authRequired && e.authSeconds > 0 && !chip.authenticated)
            throw UserNotAuthenticatedException("model: okno po ověření vypršelo")
        return e.bytes.clone()
    }
}

class FakeKeyStoreSpi : KeyStoreSpi() {
    private val chip get() = FakeAndroidKeyStore.chip
    override fun engineGetKey(alias: String?, password: CharArray?): Key? =
        chip.keys[alias]?.let { FakeKey(chip, it.alias, it.id) }
    override fun engineGetCertificateChain(alias: String?): Array<Certificate>? = null
    override fun engineGetCertificate(alias: String?): Certificate? = null
    override fun engineGetCreationDate(alias: String?): Date? = null
    override fun engineSetKeyEntry(alias: String?, key: Key?, password: CharArray?, chain: Array<out Certificate>?) {
        throw KeyStoreException("model: nepodporováno")
    }
    override fun engineSetKeyEntry(alias: String?, key: ByteArray?, chain: Array<out Certificate>?) {
        throw KeyStoreException("model: nepodporováno")
    }
    override fun engineSetCertificateEntry(alias: String?, cert: Certificate?) {
        throw KeyStoreException("model: nepodporováno")
    }
    override fun engineDeleteEntry(alias: String?) {
        chip.event("delete:$alias")
        chip.deleteError?.let { throw it() }
        chip.keys.remove(alias)
    }
    override fun engineAliases(): Enumeration<String> = Collections.enumeration(chip.keys.keys.toList())
    override fun engineContainsAlias(alias: String?): Boolean = chip.keys.containsKey(alias)
    override fun engineSize(): Int = chip.keys.size
    override fun engineIsKeyEntry(alias: String?): Boolean = chip.keys.containsKey(alias)
    override fun engineIsCertificateEntry(alias: String?): Boolean = false
    override fun engineGetCertificateAlias(cert: Certificate?): String? = null
    override fun engineStore(stream: OutputStream?, password: CharArray?) {}
    override fun engineLoad(stream: InputStream?, password: CharArray?) {}
}

class FakeKeyGeneratorSpi : KeyGeneratorSpi() {
    private var spec: KeyGenParameterSpec? = null
    override fun engineInit(random: SecureRandom?) { throw InvalidParameterException("model: chybí popis klíče") }
    override fun engineInit(keysize: Int, random: SecureRandom?) {
        throw InvalidParameterException("model: chybí popis klíče")
    }
    override fun engineInit(params: AlgorithmParameterSpec?, random: SecureRandom?) {
        val s = params as? KeyGenParameterSpec ?: throw InvalidAlgorithmParameterException("model: čekám KeyGenParameterSpec")
        val bioOnly = s.isUserAuthenticationRequired &&
            s.userAuthenticationType == KeyProperties.AUTH_BIOMETRIC_STRONG
        // Skutečný telefon: klíč jen na otisk nejde vytvořit, když žádný otisk zapsaný není.
        if (bioOnly && FakeAndroidKeyStore.chip.fingerprints == 0) throw InvalidAlgorithmParameterException(
            IllegalStateException("At least one biometric must be enrolled to create keys requiring user authentication for every use")
        )
        spec = s
    }
    override fun engineGenerateKey(): SecretKey {
        val s = spec ?: throw IllegalStateException("model: generátor není připraven")
        val chip = FakeAndroidKeyStore.chip
        chip.event("generate:${s.keystoreAlias}")
        if (s.isStrongBoxBacked) {
            chip.strongBoxError?.let { throw it() }
            if (!chip.hasStrongBox) throw StrongBoxUnavailableException("model: telefon StrongBox nemá")
        }
        val bio = s.isUserAuthenticationRequired && s.isInvalidatedByBiometricEnrollment &&
            (s.userAuthenticationType and KeyProperties.AUTH_BIOMETRIC_STRONG) != 0
        val e = chip.createKey(
            s.keystoreAlias, s.isStrongBoxBacked, s.isUserAuthenticationRequired,
            s.userAuthenticationValidityDurationSeconds.coerceAtLeast(0), bio
        )
        return FakeKey(chip, e.alias, e.id)
    }
}

class FakeSecretKeyFactorySpi : SecretKeyFactorySpi() {
    override fun engineGenerateSecret(keySpec: KeySpec?): SecretKey { throw InvalidKeySpecException("model: nepodporováno") }
    override fun engineTranslateKey(key: SecretKey?): SecretKey { throw InvalidKeyException("model: nepodporováno") }
    override fun engineGetKeySpec(key: SecretKey?, keySpec: Class<*>?): KeySpec {
        val k = key as? FakeKey ?: throw InvalidKeySpecException("model: cizí klíč")
        val e = FakeAndroidKeyStore.chip.keys[k.alias]?.takeIf { it.id == k.id }
            ?: throw InvalidKeySpecException("model: klíč už neexistuje")
        return fakeKeyInfo(e)
    }
}

/**
 * Popis klíče, jaký vrací Android (kde klíč leží). Konstruktor KeyInfo je skrytý, proto reflexe:
 * objekt se vytvoří s prázdnými hodnotami a doplní se dvě pole, která SecureStore.keyLevel() čte.
 */
private fun fakeKeyInfo(e: FakeChip.Entry): KeyInfo {
    val ctor = KeyInfo::class.java.declaredConstructors.maxByOrNull { it.parameterCount }!!
    ctor.isAccessible = true
    val args = ctor.parameterTypes.map<Class<*>, Any?> { t ->
        when (t) {
            String::class.java -> e.alias
            java.lang.Boolean.TYPE -> false
            Integer.TYPE -> 0
            java.lang.Long.TYPE -> 0L
            else -> null
        }
    }.toTypedArray()
    val info = ctor.newInstance(*args) as KeyInfo
    fun set(name: String, v: Any) {
        KeyInfo::class.java.getDeclaredField(name).apply { isAccessible = true }.set(info, v)
    }
    set("mInsideSecureHardware", true)
    set(
        "mSecurityLevel",
        if (e.strongBox) KeyProperties.SECURITY_LEVEL_STRONGBOX else KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT
    )
    return info
}

/** Poskytovatel „AndroidKeyStore“ pro Javu – napojuje model čipu na běžná volání KeyStore / KeyGenerator. */
class FakeKeystoreProvider : Provider("AndroidKeyStore", 1.0, "Model Android Keystore pro testy kontroly 24") {
    init {
        putService(Svc(this, "KeyStore", "AndroidKeyStore", FakeKeyStoreSpi::class.java.name) { FakeKeyStoreSpi() })
        putService(Svc(this, "KeyGenerator", "AES", FakeKeyGeneratorSpi::class.java.name) { FakeKeyGeneratorSpi() })
        putService(
            Svc(this, "SecretKeyFactory", "AES", FakeSecretKeyFactorySpi::class.java.name) { FakeSecretKeyFactorySpi() }
        )
    }

    private class Svc(p: Provider, type: String, alg: String, cls: String, private val make: () -> Any) :
        Provider.Service(p, type, alg, cls, null, null) {
        override fun newInstance(constructorParameter: Any?): Any = make()
    }
}

object FakeAndroidKeyStore {
    @Volatile var chip: FakeChip = FakeChip()
    private var previous: Provider? = null

    /** Přihlásí model místo (případného) dosavadního poskytovatele a vrátí čistý čip. */
    fun install(): FakeChip {
        previous = Security.getProvider("AndroidKeyStore")
        if (previous != null) Security.removeProvider("AndroidKeyStore")
        Security.addProvider(FakeKeystoreProvider())
        chip = FakeChip()
        return chip
    }

    fun uninstall() {
        Security.removeProvider("AndroidKeyStore")
        previous?.let { Security.addProvider(it) }
        previous = null
    }

    /** Dovolí prostředí model použít? (Oracle JDK cizího poskytovatele šifer odmítne.) */
    fun usable(): Boolean = runCatching {
        KeyStore.getInstance("AndroidKeyStore").load(null)
        KeyGenerator.getInstance("AES", "AndroidKeyStore")
        SecretKeyFactory.getInstance("AES", "AndroidKeyStore")
    }.isSuccess
}

/** Model souboru nastavení „secure“: zvlášť paměť běžícího procesu a zvlášť to, co je opravdu na disku. */
class FakeDisk(initial: Map<String, Any?> = emptyMap()) : SharedPreferences {
    val mem = LinkedHashMap<String, Any?>(initial)
    var disk: Map<String, Any?> = LinkedHashMap(initial)
        private set
    /** true = úložiště odmítá zápis (plný nebo poškozený disk). */
    var failWrites = false
    /** Volá se před každým pokusem o zápis na disk. */
    var onWrite: ((String) -> Unit)? = null

    /** Příprava výchozího stavu: změní paměť i disk bez „události“. */
    fun raw(block: (MutableMap<String, Any?>) -> Unit) { block(mem); disk = LinkedHashMap(mem) }

    private fun flush(kind: String): Boolean {
        onWrite?.invoke(kind)
        if (failWrites) return false
        disk = LinkedHashMap(mem)
        return true
    }

    override fun getAll(): MutableMap<String, *> = LinkedHashMap(mem)
    override fun getString(key: String?, defValue: String?): String? = mem[key] as String? ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        (mem[key] as Set<String>?)?.toMutableSet() ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = mem[key] as Int? ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = mem[key] as Long? ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = mem[key] as Float? ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = mem[key] as Boolean? ?: defValue
    override fun contains(key: String?): Boolean = mem.containsKey(key)
    override fun edit(): SharedPreferences.Editor = Ed()
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}

    private inner class Ed : SharedPreferences.Editor {
        private val ops = ArrayList<(MutableMap<String, Any?>) -> Unit>()
        private var wipe = false
        private fun put(key: String?, value: Any?): SharedPreferences.Editor {
            ops += { m -> if (value == null) m.remove(key) else m[key!!] = value }
            return this
        }
        override fun putString(key: String?, value: String?) = put(key, value)
        override fun putStringSet(key: String?, values: MutableSet<String>?) = put(key, values?.toSet())
        override fun putInt(key: String?, value: Int) = put(key, value)
        override fun putLong(key: String?, value: Long) = put(key, value)
        override fun putFloat(key: String?, value: Float) = put(key, value)
        override fun putBoolean(key: String?, value: Boolean) = put(key, value)
        override fun remove(key: String?) = put(key, null)
        override fun clear(): SharedPreferences.Editor { wipe = true; return this }
        private fun toMemory() {
            // Android: clear() se provede vždy jako první, ať je v řetězu kdekoli.
            if (wipe) mem.clear()
            ops.forEach { it(mem) }
        }
        override fun commit(): Boolean { toMemory(); return flush("commit") }
        override fun apply() { toMemory(); flush("apply") }
    }
}

/** Stav telefonu v jednom okamžiku: co je na disku a jaké klíče jsou v čipu. */
class Snap(val label: String, val disk: Map<String, Any?>, val keys: Map<String, FakeChip.Entry>)

/** Telefon = čip + disk. Počítá „události“ (použití klíče, vytvoření, smazání, zápis) a umí je zaznamenávat. */
class FakePhone(base: Context, val chip: FakeChip) : ContextWrapper(base) {
    var disk = FakeDisk()
        private set
    var events = 0
        private set
    val snaps = ArrayList<Snap>()
    /** true = před každou změnou (zápis, vytvoření a smazání klíče) se uloží snímek stavu. */
    var recording = false
    /** Volá se při každé události s jejím pořadím – slouží k vyvolání poruchy v přesně daném kroku. */
    var trap: ((Int, String) -> Unit)? = null

    init { chip.onEvent = { e -> tick(e, e.startsWith("delete:") || e.startsWith("generate:")) }; hook(disk) }

    private fun hook(d: FakeDisk) { d.onWrite = { kind -> tick("write:$kind", true) } }
    private fun tick(e: String, mutating: Boolean) {
        events++
        if (recording && mutating) snaps += snapshot("pád těsně před krokem č. $events ($e)")
        trap?.invoke(events, e)
    }

    fun snapshot(label: String) = Snap(label, LinkedHashMap(disk.disk), LinkedHashMap(chip.keys))

    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
        if (name == "secure") disk else super.getSharedPreferences(name, mode)

    /** Nový objekt úložiště nad současným stavem (jako při startu aplikace). */
    fun store() = SecureStore(this)

    /** Proces skončil: paměť zmizí, zůstane disk a klíče. Přechodné poruchy pominuly, ověření je čerstvé. */
    fun restart(): SecureStore {
        SecureStore.createdHere.clear()                 // nový běh aplikace (1.30.8: seznam je společný pro proces)
        disk = FakeDisk(disk.disk); hook(disk); trap = null; chip.clearFaults()
        return store()
    }

    /** Proces skončil přesně ve stavu [s]. */
    fun restartFrom(s: Snap): SecureStore {
        SecureStore.createdHere.clear()
        chip.keys.clear(); chip.keys.putAll(s.keys)
        disk = FakeDisk(s.disk); hook(disk); trap = null; chip.clearFaults()
        return store()
    }

    /** Úplně nový telefon (mezi jednotlivými případy v jednom testu). */
    fun reset() {
        SecureStore.createdHere.clear()
        chip.keys.clear(); chip.clearFaults(); chip.invalidated.clear()
        chip.hasStrongBox = true; chip.fingerprints = 1; chip.enrollStamp = 0
        disk = FakeDisk(); hook(disk); trap = null; recording = false; snaps.clear()
    }

    /** Zapíše záznam tak, jak ho zapisovaly starší verze: AES-GCM klíčem [alias], Base64 bez zalomení. */
    fun legacyRecord(alias: String, name: String, value: String) {
        val raw = chip.keys[alias]!!.bytes
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(raw, "AES")) }
        val ct = Base64.encodeToString(c.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        val iv = Base64.encodeToString(c.iv, Base64.NO_WRAP)
        disk.raw { m -> if (name == "seed") { m["seed"] = ct; m["iv"] = iv } else { m["x_$name"] = ct; m["x_${name}_iv"] = iv } }
    }
}

/** Co má jít po startu přečíst: záznamy uložené postaru a zapečetěná slova. */
class Expect(
    val seed: String? = null, val extras: Map<String, String> = emptyMap(), val sealed: Map<String, String> = emptyMap()
)

/** Společný základ testů části 1: přihlásí model, po testu ho zase odhlásí. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
abstract class Testy12Base {
    protected lateinit var chip: FakeChip
    protected lateinit var phone: FakePhone

    // Veřejně známé zkušební věty BIP39 – žádná skutečná peněženka.
    protected val SEED = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
    protected val SEED2 = "legal winner thank year wave sausage worth useful legal winner thank yellow"
    protected val SEED3 = "letter advice cage absurd amount doctor acoustic avoid letter advice cage above"
    protected val PUB = "zkušební-veřejné-klíče-1"
    protected val PUB2 = "zkušební-veřejné-klíče-2"
    protected val WATCH = "zkušební-sledovací-peněženka"
    protected val LND = "zkušební-přístup-k-lightning"

    @Before fun installModel() {
        chip = FakeAndroidKeyStore.install()
        Assume.assumeTrue(
            "Prostředí nedovolí přihlásit model Keystore (ověřování podpisu poskytovatele) – test se přeskakuje.",
            FakeAndroidKeyStore.usable()
        )
        phone = FakePhone(ApplicationProvider.getApplicationContext(), chip)
        nowMs = 1_800_000_000_000L
        SecureStore.clock = { nowMs }
        SecureStore.createdHere.clear()
    }

    @After fun removeModel() {
        SecureStore.clock = { System.currentTimeMillis() }
        FakeAndroidKeyStore.uninstall()
    }

    /** Hodiny modelu (doplněno ve verzi 1.30.7: zbytek po pokusu o přesun klíče se uklízí nejdřív za hodinu). */
    protected var nowMs = 1_800_000_000_000L
    /** O dvě hodiny později a v novém běhu aplikace. */
    protected fun later(): SecureStore { nowMs += 2 * 60 * 60 * 1000L; return phone.restart() }

    /** Selže, když něco z [x] nejde přečíst nebo vrátí jinou hodnotu. */
    protected fun assertOpens(s: SecureStore, x: Expect, where: String) {
        try {
            x.seed?.let { assertEquals("$where: slova hlavní peněženky", it, s.loadSeed()) }
            x.extras.forEach { (n, v) -> assertEquals("$where: záznam „$n“", v, s.loadExtra(n)) }
            if (x.sealed.isNotEmpty()) {
                val dek = s.unwrapDek(s.unwrapCipher())
                x.sealed.forEach { (slot, w) -> assertEquals("$where: zapečetěná slova „$slot“", w, s.openSealed(dek, slot)) }
            }
        } catch (e: Exception) {
            fail("$where: PENĚŽENKA NEJDE OTEVŘÍT – ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    /**
     * Část WalletViewModel.unlocked(), která pracuje s úložištěm (řádky 846–861), ve stejném pořadí:
     * načtení tajemství, hlídač otisků, přesun klíče (jeho výjimku ViewModel spolkne). Vrací „přesunuto“.
     */
    protected fun unlock(s: SecureStore, hasStrongBox: Boolean = true): Boolean {
        runCatching { s.loadSeed() }
        s.extraNames().forEach { n -> runCatching { s.loadExtra(n) } }
        s.ensureBioCanary()
        return runCatching { s.migrateToStrongBox(hasStrongBox) }.getOrDefault(false)
    }

    /** První zapečetění, kroky v pořadí z MainActivity.sealWallets (oba dialogy se berou jako potvrzené). */
    protected fun sealFirstTime(s: SecureStore, seeds: Map<String, String>) {
        val dek = SealBox.newKey()
        val c1 = s.wrapCipher()
        s.storePendingDek(c1, dek)
        val c2 = s.unwrapCipher(pending = true)
        check(s.unwrapDek(c2, pending = true).contentEquals(dek)) { "round trip" }
        s.sealSeeds(dek, seeds, promote = true)
    }

    /** Zapečetění další peněženky, když datový klíč už existuje (jedno ověření). */
    protected fun sealMore(s: SecureStore, seeds: Map<String, String>) {
        val dek = s.unwrapDek(s.unwrapCipher())
        s.sealSeeds(dek, seeds, promote = false)
    }

    /** Ověří, že model hlásí umístění klíče tak, jak ho SecureStore čte. Bez toho by testy přesunu nic neříkaly. */
    protected fun assumeLevelsWork() {
        val probe = FakePhone(ApplicationProvider.getApplicationContext(), chip)
        chip.createKey("seed_key_sb1", strongBox = true)
        probe.disk.raw { it["key_alias"] = "seed_key_sb1" }
        val sb = probe.store().keyLevel()
        chip.createKey("seed_key_sb1", strongBox = false)
        val tee = probe.store().keyLevel()
        chip.keys.clear()
        chip.onEvent = null
        phone = FakePhone(ApplicationProvider.getApplicationContext(), chip)
        Assume.assumeTrue(
            "Model neumí ohlásit umístění klíče (jiná podoba třídy KeyInfo) – test se přeskakuje. Hlášeno: $sb / $tee",
            sb == "STRONGBOX" && tee == "TEE"
        )
    }
}
