package io.github.milahajek.hayek

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.StrongBoxUnavailableException
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

const val AUTHENTICATORS =
    BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL

/**
 * Obnovovací fráze je zašifrovaná klíčem uloženým v bezpečném čipu telefonu (Android Keystore).
 * Klíč nejde z telefonu vytáhnout a použít ho jde jen do 60 s po ověření otiskem / PINem.
 */
// commit() místo apply() je záměrné: zašifrované tajemství musí být na disku dřív, než se pokračuje.
@android.annotation.SuppressLint("ApplySharedPref")
class SecureStore(context: Context) {
    private val prefs = context.getSharedPreferences("secure", Context.MODE_PRIVATE)
    /** Alias klíče: starší instalace „seed_key_v1“ (TEE), nové a přesunuté klíče ve StrongBoxu „seed_key_sb…“. */
    private var alias: String = prefs.getString("key_alias", null) ?: detectAlias()

    /**
     * Verze do 1.13.0 jméno klíče neukládaly. Nesmí se proto odvozovat z toho, jestli existuje záznam „seed“
     * (ten zmizí smazáním první peněženky), ale z toho, který klíč v Keystore skutečně je. Nalezené jméno se hned uloží.
     */
    private fun detectAlias(): String {
        val found = try {
            val ks = keyStore()
            listOf("seed_key_v1", "seed_key_sb1", "seed_key_sb2").firstOrNull { ks.containsAlias(it) }
        } catch (_: Exception) { null }
        if (found != null && hasAnySecret()) prefs.edit().putString("key_alias", found).commit()
        return found ?: if (prefs.contains("seed")) "seed_key_v1" else "seed_key_sb1"
    }

    private fun hasAnySecret() = prefs.contains("seed") || prefs.all.keys.any { it.startsWith("x_") }

    /** Názvy doplňkových zašifrovaných záznamů (další peněženky, Lightning). */
    fun extraNames(): List<String> = prefs.all.keys.filter { it.startsWith("x_") && !it.endsWith("_iv") }.map { it.removePrefix("x_") }

    fun hasSeed() = prefs.contains("seed")

    /** Odstraní hlavní slot (když se maže peněženka, která v něm byla, a jiné zůstávají). */
    fun removeSeed() { prefs.edit().remove("seed").remove("iv").commit(); cancelRemoval("seed") }

    // Mazání peněženky ve dvou krocích (záměr → smazání), aby se po pádu uprostřed dalo bezpečně dokončit.
    fun pendingRemovals(): Set<String> = prefs.getStringSet("pending_removal", emptySet())!!.toSet()
    fun planRemoval(slot: String) { prefs.edit().putStringSet("pending_removal", pendingRemovals() + slot).commit() }
    fun cancelRemoval(slot: String) { if (slot in pendingRemovals()) prefs.edit().putStringSet("pending_removal", pendingRemovals() - slot).commit() }

    // ---------- Údaje pro práci na pozadí (upozornění na platby) ----------
    // Jen VEŘEJNÝ deskriptor (adresy, ne klíče). Šifrovaný klíčem bez ověření otiskem, aby ho šlo
    // přečíst i bez odemčení – chrání před vynesením souboru, ne před aplikací samotnou.
    private val bgAlias = "bg_key_v1"
    private fun bgKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(bgAlias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(bgAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }
    fun saveBg(name: String, value: String) {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, bgKey()) }
        val ct = c.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString("bg_$name", Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)).apply()
    }
    fun loadBg(name: String): String? {
        val v = prefs.getString("bg_$name", null) ?: return null
        val (iv, ct) = v.split(":").let { Base64.decode(it[0], Base64.NO_WRAP) to Base64.decode(it[1], Base64.NO_WRAP) }
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, bgKey(), GCMParameterSpec(128, iv)) }
        return String(c.doFinal(ct), Charsets.UTF_8)
    }
    fun removeBg(name: String) = prefs.edit().remove("bg_$name").apply()

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    /** Vytvoří klíč; se strongBox = true v samostatném bezpečnostním čipu (StrongBox), jinak v TEE. */
    private fun generate(a: String, strongBox: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(a, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setUserAuthenticationParameters(
                60, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
            )
            // Přidání nového otisku nesmí peněženku zamknout navždy.
            .setInvalidatedByBiometricEnrollment(false)
            .setIsStrongBoxBacked(strongBox)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    private fun key(): SecretKey {
        (keyStore().getKey(alias, null) as? SecretKey)?.let { return it }
        // Klíč, kterým jsou zašifrovaná existující data, zmizel (Android ho smaže např. po zrušení zámku obrazovky).
        // Nový klíč by data stejně neotevřel – jen by chybu zamaskoval nesrozumitelnou hláškou.
        if (hasAnySecret()) throw KeyLostException()
        // Nový klíč: nejdřív zkusit StrongBox, když ho telefon nemá, běžné chráněné úložiště.
        return try { generate(alias, true) } catch (_: StrongBoxUnavailableException) { generate(alias, false) }
    }

    /**
     * true = uložená data už nejde nikdy dešifrovat: klíč chybí nebo ho Android trvale zneplatnil (zrušený zámek obrazovky).
     * Jediná cesta je smazat peněženky z telefonu a obnovit je ze slov.
     */
    fun keyUnusable(): Boolean {
        if (!hasAnySecret()) return false
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").init(Cipher.ENCRYPT_MODE, key()); false
        } catch (e: KeyLostException) { true
        } catch (e: KeyPermanentlyInvalidatedException) { true
        } catch (e: Exception) { false }
    }

    /** Kde je klíč uložen: STRONGBOX, TEE, SOFTWARE, nebo null (zatím žádný). */
    fun keyLevel(): String? = try {
        val k = keyStore().getKey(alias, null) as? SecretKey ?: return null
        val info = SecretKeyFactory.getInstance(k.algorithm, "AndroidKeyStore").getKeySpec(k, KeyInfo::class.java) as KeyInfo
        if (Build.VERSION.SDK_INT >= 31) when (info.securityLevel) {
            KeyProperties.SECURITY_LEVEL_STRONGBOX -> "STRONGBOX"
            KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "TEE"
            else -> "SOFTWARE"
        } else @Suppress("DEPRECATION") if (info.isInsideSecureHardware) "TEE" else "SOFTWARE"
    } catch (_: Exception) { null }

    /**
     * Přesune šifrovací klíč do StrongBoxu (samostatný bezpečnostní čip), pokud ho telefon má a klíč tam ještě není.
     * Volat jen do 60 s po ověření. Bezpečné: nový klíč se použije až po úspěšném zašifrování všeho,
     * starý se smaže až potom. Vrací true, pokud se přesunulo.
     */
    fun migrateToStrongBox(hasStrongBox: Boolean): Boolean {
        val names = prefs.all.keys.filter { it.startsWith("x_") && !it.endsWith("_iv") }.map { it.removePrefix("x_") }
        if (!hasStrongBox || (!hasSeed() && names.isEmpty()) || keyLevel() == "STRONGBOX") return false
        val seed = if (hasSeed()) loadSeed() else null
        val extras = names.associateWith { loadExtra(it) }
        val newAlias = if (alias == "seed_key_sb1") "seed_key_sb2" else "seed_key_sb1"
        keyStore().deleteEntry(newAlias)
        val nk = try { generate(newAlias, true) } catch (_: StrongBoxUnavailableException) { return false }
        fun enc(v: String): Pair<String, String> {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, nk) }
            return Base64.encodeToString(c.doFinal(v.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP) to Base64.encodeToString(c.iv, Base64.NO_WRAP)
        }
        val e = prefs.edit()
        seed?.let { enc(it).let { (ct, iv) -> e.putString("seed", ct).putString("iv", iv) } }
        extras.forEach { (n, v) -> if (v != null) enc(v).let { (ct, iv) -> e.putString("x_$n", ct).putString("x_${n}_iv", iv) } }
        e.putString("key_alias", newAlias)
        if (!e.commit()) { keyStore().deleteEntry(newAlias); return false }
        val old = alias
        alias = newAlias
        try { keyStore().deleteEntry(old) } catch (_: Exception) {}
        return true
    }

    /** Musí se volat do 60 s po úspěšném ověření. */
    fun saveSeed(words: String) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(words.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString("seed", Base64.encodeToString(ct, Base64.NO_WRAP))
            .putString("iv", Base64.encodeToString(c.iv, Base64.NO_WRAP))
            .putString("key_alias", alias)
            .commit()
    }

    /** Musí se volat do 60 s po úspěšném ověření. */
    fun loadSeed(): String {
        val ct = Base64.decode(prefs.getString("seed", null), Base64.NO_WRAP)
        val iv = Base64.decode(prefs.getString("iv", null), Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return String(c.doFinal(ct), Charsets.UTF_8)
    }

    /** Další tajný údaj (např. přístupový klíč k Lightning uzlu), šifrovaný stejným klíčem. Do 60 s po ověření. */
    fun saveExtra(name: String, value: String) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val ct = c.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString("x_$name", Base64.encodeToString(ct, Base64.NO_WRAP))
            .putString("x_${name}_iv", Base64.encodeToString(c.iv, Base64.NO_WRAP))
            .putString("key_alias", alias)
            .commit()
    }

    fun hasExtra(name: String) = prefs.contains("x_$name")

    /** Do 60 s po ověření. */
    fun loadExtra(name: String): String? {
        val ct = prefs.getString("x_$name", null) ?: return null
        val iv = prefs.getString("x_${name}_iv", null) ?: return null
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return String(c.doFinal(Base64.decode(ct, Base64.NO_WRAP)), Charsets.UTF_8)
    }

    fun removeExtra(name: String) {
        prefs.edit().remove("x_$name").remove("x_${name}_iv").commit()
        cancelRemoval(name)
    }

    // ---- Hlídač otisků: pozná, že do telefonu někdo přidal nový otisk prstu ----
    private val canaryAlias = "bio_canary_v1"

    /** Vytvoří hlídací klíč, který Android zneplatní, jakmile se změní otisky prstů. */
    fun ensureBioCanary() {
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(canaryAlias)) { markBioSeen(); return }
            // Hlídač už jednou existoval a teď chybí: nový se smí vytvořit až po ověření slov (resetBioCanary),
            // jinak by si útočník po smazání otisků přidal vlastní a dostal čistý štít.
            if (bioSeen()) return
            val spec = KeyGenParameterSpec.Builder(canaryAlias, KeyProperties.PURPOSE_ENCRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                .setInvalidatedByBiometricEnrollment(true)
                .build()
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
            markBioSeen()
            prefs.edit().remove("canary_error").apply()
        } catch (e: java.security.InvalidAlgorithmParameterException) {
            // telefon bez otisku – hlídač nejde vytvořit, silné ověření pak stejně používá PIN
            prefs.edit().remove("canary_error").apply()
        } catch (e: Exception) {
            prefs.edit().putString("canary_error", e.javaClass.simpleName + (e.message?.let { ": " + it.take(120) } ?: "")).apply()
        }
    }

    /**
     * true = peněženka už někdy byla chráněná otiskem. Když pak v telefonu žádný otisk není, někdo je smazal
     * (stačí k tomu PIN) – a než se spokojíme s PINem, musí uživatel prokázat, že zná svá slova.
     */
    fun bioSeen() = prefs.getBoolean("bio_seen", false)
    private fun markBioSeen() { if (!bioSeen()) prefs.edit().putBoolean("bio_seen", true).commit() }

    /** true = od posledního ověření se změnily otisky prstů (někdo přidal / odebral otisk). */
    fun fingerprintsChanged(): Boolean = try {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val k = ks.getKey(canaryAlias, null) as? SecretKey
        if (k == null) bioSeen() else { Cipher.getInstance("AES/GCM/NoPadding").init(Cipher.ENCRYPT_MODE, k); false }
    } catch (e: KeyPermanentlyInvalidatedException) {
        true
    } catch (e: java.security.UnrecoverableKeyException) {
        true   // některé verze Androidu hlásí zneplatněný klíč už při načtení
    } catch (e: Exception) {
        // Zneplatněný klíč hlásí různé telefony různě (InvalidKeyException, ProviderException…).
        // Neznámá chyba = raději „změněno“: horší je pustit cizí otisk než jednou navíc ověřit slova.
        true
    }

    /** Hlídač otisků se nepodařilo vytvořit z jiného důvodu než „telefon nemá otisk“ – ochrana pak neběží. */
    fun canaryProblem(): String? = prefs.getString("canary_error", null)

    fun resetBioCanary() {
        try { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(canaryAlias) } catch (_: Exception) {}
        // Majitel se prokázal slovy: stav bereme jako nový výchozí (bez otisku = PIN, s otiskem = nový hlídač).
        prefs.edit().putBoolean("bio_seen", false).commit()
        ensureBioCanary()
    }

    fun wipe() {
        prefs.edit().clear().commit()
        try {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.apply { deleteEntry(alias); deleteEntry("seed_key_v1"); deleteEntry("seed_key_sb1"); deleteEntry("seed_key_sb2"); deleteEntry(canaryAlias); deleteEntry(bgAlias) }
        } catch (_: Exception) {}
    }
}

/** Je na telefonu nastavený zámek obrazovky / otisk? */
fun canAuthenticate(activity: FragmentActivity): Boolean =
    BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

/** Má telefon nastavený otisk prstu (nebo jinou silnou biometrii)? */
fun hasStrongBiometric(activity: FragmentActivity): Boolean =
    BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
        BiometricManager.BIOMETRIC_SUCCESS

/**
 * @param strong true = jen otisk prstu (PIN nestačí). Používá se pro odeslání platby, zobrazení
 *  slov a smazání peněženky – PIN může někdo odkoukat, otisk ne. Když telefon otisk nemá, použije se PIN.
 */
fun authenticate(activity: FragmentActivity, title: String, strong: Boolean, onOk: () -> Unit, onFail: (String) -> Unit) {
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON && errorCode != BiometricPrompt.ERROR_USER_CANCELED)
                    onFail(errString.toString())
            }
        })
    val fingerprintOnly = strong && hasStrongBiometric(activity)
    val b = BiometricPrompt.PromptInfo.Builder().setTitle(title)
    if (fingerprintOnly) {
        b.setSubtitle(L("Potvrďte otiskem prstu", "Confirm with your fingerprint"))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText(L("Zrušit", "Cancel"))
    } else {
        b.setSubtitle(L("Ověřte se otiskem prstu nebo PINem", "Verify with fingerprint or PIN")).setAllowedAuthenticators(AUTHENTICATORS)
    }
    prompt.authenticate(b.build())
}

/** Šifrovací klíč peněženky v telefonu chybí, ačkoli jsou jím zašifrovaná uložená data. */
class KeyLostException : Exception("KEY_LOST")
