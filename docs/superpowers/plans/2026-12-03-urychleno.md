# „Urychleno“ a poplatek proti doporučení sítě – plán (verze 1.29.0)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Lidé nemají urychlovat transakci zbytečně opakovaně: urychlená transakce se v seznamu označí „urychleno“ a detail ukáže, jestli současný poplatek stačí proti doporučení sítě.

**Architecture:** Nový soubor `Bumped.kt` obsahuje tři části. (1) `BumpedTxs` si pamatuje txid úspěšných urychlení v nastavení dané peněženky pod novým klíčem `bumped_txids`. (2) `pendingSuffix()` vrací text za „Čeká na potvrzení“. (3) `feeAdvice()` porovná poplatek s doporučením sítě. ViewModel a obrazovky to jen napojí. Funkce „urychleno“ zakázanou zónu (`WalletCore` a spol.) nemění (jedinou změnou v zóně je schválená oprava `sync()` z větve oprava-sync): `TxItem` už má vše potřebné (`feeRate`, `confirmed`, `deltaSat`, `canBump`) a `FeeEstimates.fast` už aplikace načítá.

**Tech Stack:** Kotlin, Jetpack Compose, SharedPreferences, JUnit 4 + Robolectric + Roborazzi. Build a testy jen ve WSL `~/hodl-wallet`.

**Spec:** zadání uživatele z 2026-12-03 (v konverzaci). Shrnutí: seznam „Čeká na potvrzení · urychleno“; detail ukáže poplatek v sat/vB, doporučení pro rychlé potvrzení a jednu ze dvou vět; bez odhadu jen poplatek; tlačítko Urychlit zůstává; CZ i EN; verze 1.29.0 (68).

## Global Constraints

- Zakázaná zóna beze změny: `WalletCore.kt`, `SecureStore.kt`, `SealBox.kt`, `CertPinning.kt`, `Headers.kt`, `ElectrumRaw.kt`, `Bip174.kt`, `DiceCheck.kt`, `Passphrase.kt`, `Util.kt` (ověří `git diff main -- <soubory>` = prázdné).
- Žádné nové závislosti, `build.gradle.kts` se mění jen ve versionCode/versionName.
- Existující klíče nastavení se nemění. Nový klíč: `bumped_txids` (StringSet) v souboru nastavení peněženky (`settings` u první, `w_<id>` u ostatních).
- Texty přesně:
  - CZ „ · urychleno“ / EN „ · sped up“
  - CZ „Poplatek stačí na rychlé potvrzení, urychlovat není potřeba.“ / EN „The fee is enough for fast confirmation, no need to speed it up.“
  - CZ „Poplatek je nižší než aktuální doporučení (X sat/vB), urychlení může pomoct.“ / EN „The fee is lower than the current recommendation (X sat/vB), speeding up may help.“
  - CZ „Doporučení sítě pro rychlé potvrzení: X sat/vB“ / EN „Network recommendation for fast confirmation: X sat/vB“
- „Stačí“ = `feeRate >= FeeEstimates.fast`.
- Tlačítko „Urychlit“ zůstává podle `tx.canBump` jako dnes.
- Verze 1.29.0, versionCode 68. Nepushovat, nesahat na podpisové klíče.
- Oprava synchronizace z větve `oprava-sync` (f790257, ce28b86) **je** součástí 1.29.0 (rozhodnutí uživatele 2026-12-03). Větev `urychleno` z ní vychází (fast-forward). Jediná povolená změna zakázané zóny je `WalletCore.sync()` z této opravy. Kontrola zóny se proto dělá proti `oprava-sync`, ne proti `main`. Differential-review ji projde zvlášť. Changelog 68 dostane větu o méně zbytečných hláškách o nedostupném uzlu.

## Review Focus

1. Poplatek transakce neznámý (`feeRate == null`) a odhad k dispozici: nesmí spadnout ani tvrdit „stačí“. Nezobrazí se nic navíc. Test `adviceNeedsBothValues`.
2. Poplatek přesně rovný doporučení: „stačí“ (hranice `>=`). Test `adviceEqualIsEnough`.
3. Dvě peněženky: urychlení ve druhé peněžence se nesmí ukázat v první a smazání druhé peněženky smaže i její záznam. Test `bumpedTxidsAreStoredPerWallet`.
4. Úplné smazání / smazání první peněženky odstraní `bumped_txids` z `settings`, nastavení aplikace zůstane. Testy `bumpedTxidsRemovedWithPrimaryWallet` a rozšířený `removersTouchOnlyTheirKeys`.
5. Potvrzená transakce, která byla dřív urychlená: v seznamu „Potvrzeno“ beze značky, v detailu žádná rada. Test `suffixOnlyForPending` (seznam). Detail hlídá podmínka `!tx.confirmed`, kterou zachytí snímek 27 (beze změny).

6. Úklid záznamu (doplnění uživatele 2026-12-03): po každé úspěšné synchronizaci zobrazené peněženky se z `bumped_txids` smažou txid, které už nejsou nepotvrzené. Jde o potvrzené transakce a o ty, které ze seznamu zmizely (znovu urychlené, vyhozené z mempoolu). Záznam tak neroste donekonečna. Test `pruneKeepsOnlyPendingTxids`.

**Známé omezení (zdokumentovat v `docs/ARCHITEKTURA.md`):** záznam „urychleno“ je jen v telefonu. Po obnově peněženky ze slov (nebo na jiném telefonu) se ztratí. Stejně se ztratí i seznam transakcí odeslaných z tohoto telefonu (soubor `<db>.sent`, WalletCore). Nepotvrzená odeslaná transakce s RBF se proto ukáže jako cizí: v seznamu jen „Čeká na potvrzení“ bez „lze urychlit“ a v detailu upozornění, že ji tento telefon neodeslal, a bez tlačítka Urychlit (bezpečnostní pravidlo z dřívějška, beze změny). Rada k poplatku v detailu se ukáže i tak. Je to v pořádku, informace se po potvrzení stejně nepotřebuje.

---

### Task 1: Paměť urychlených transakcí (`BumpedTxs`) a nový klíč

**Files:**
- Create: `app/src/main/java/io/github/milahajek/hayek/Bumped.kt`
- Modify: `app/src/main/java/io/github/milahajek/hayek/Settings.kt` (konstanta + dvě mazací funkce)
- Modify: `app/src/main/java/io/github/milahajek/hayek/WalletViewModel.kt` (vlastnost, `activate`, `deleteEverything`, `broadcastBump`)
- Test: `app/src/test/java/io/github/milahajek/hayek/SettingsKeysTest.kt`, `app/src/test/java/io/github/milahajek/hayek/PrefsCharacterizationTest.kt`

**Interfaces:**
- Produces:
  - `Settings.BUMPED_TXIDS = "bumped_txids"`;
  - `class BumpedTxs(wPrefs: () -> SharedPreferences)` s `val ids: Set<String>` (Compose state), `fun reload()`, `fun mark(txid: String)`, `fun isBumped(txid: String): Boolean`, `fun prune(txs: List<TxItem>)` (ponechá jen txid, které jsou v `txs` jako nepotvrzené; zapisuje jen při změně);
  - ve ViewModelu `val bumpedTxs: BumpedTxs` a `fun isBumped(txid: String): Boolean`.

- [ ] **Step 1: Failing tests**
  - V `SettingsKeysTest.keysAreLiterallyTheSameAsIn1273` přidat `Settings.BUMPED_TXIDS to "bumped_txids"`.
  - V `removersTouchOnlyTheirKeys` přidat `putStringSet("bumped_txids", setOf("t"))` do přípravy a `"bumped_txids"` do obou seznamů, které po `removePrimaryWalletKeys()` a `removeOnDeleteEverything()` nesmí existovat.
  - Do `PrefsCharacterizationTest` přidat nové testy (stávající se nemění):
    ```kotlin
    @Test fun bumpedTxidsAreStoredPerWallet() {
        // w1 + w2, aktivní w2 (stejná příprava jako activeSecondWalletUsesItsOwnFiles)
        val vm = vm(); vm.bumpedTxs.mark(txB)
        assertEquals(setOf(txB), sp("w_w2").getStringSet("bumped_txids", null))
        assertFalse(sp("settings").contains("bumped_txids"))
        assertTrue(vm().isBumped(txB))            // po restartu
        sp("settings").edit().putString("active_wallet", "w1").commit()
        assertFalse(vm().isBumped(txB))           // první peněženka o tom neví
    }
    @Test fun bumpedTxidsRemovedWithPrimaryWallet() {
        // jediná peněženka w1, settings obsahuje bumped_txids = {txA} a theme = 2
        assertTrue(vm().isBumped(txA))
        val vm = vm(); vm.deleteWallet(); idleUntil { true }
        assertFalse(sp("settings").contains("bumped_txids")); assertEquals(2, sp("settings").getInt("theme", -1))
        assertFalse(vm.isBumped(txA))
    }
    ```
    (WorkManager inicializovat stejně jako v `deleteLastWalletKeepsAppSettings`.)
    ```kotlin
    @Test fun pruneKeepsOnlyPendingTxids() {
        // settings: bumped_txids = {txA, txB, "c"*64}; txA nepotvrzená, txB potvrzená, "c"*64 v seznamu chybí
        val vm = vm(); vm.bumpedTxs.prune(listOf(TxItem(txA, -1, 1, false, null, null), TxItem(txB, -1, 1, true, 5, 1)))
        assertEquals(setOf(txA), sp("settings").getStringSet("bumped_txids", null))
        assertTrue(vm.isBumped(txA)); assertFalse(vm.isBumped(txB))
    }
    ```
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*SettingsKeysTest' --tests '*PrefsCharacterizationTest'`. Expected: FAIL kompilace (`BUMPED_TXIDS`, `bumpedTxs`, `isBumped` neexistují).
- [ ] **Step 3: Implement**
  - Konstanta do sekce „Klíče jedné peněženky“. `.remove(BUMPED_TXIDS)` do `removePrimaryWalletKeys()` a `removeOnDeleteEverything()`.
  - `BumpedTxs`: čte `getStringSet(BUMPED_TXIDS, emptySet())!!.toSet()` (kopie, vrácenou sadu SharedPreferences neměnit). `mark` zapíše novou sadu přes `apply()`.
  - VM:
    - `val bumpedTxs = BumpedTxs { wPrefs }` za deklaraci `wPrefs`;
    - `bumpedTxs.reload()` v `activate()` za `wPrefs = …` a v `deleteEverything()` za `settings.removeOnDeleteEverything()`;
    - v `broadcastBump` hned za získáním `newId` volat `bumpedTxs.mark(newId)`;
    - v `syncNow()` uvnitř `if (activeId == wid)` za `state = s` volat `bumpedTxs.prune(s.txs)` (jen po úspěšné synchronizaci, jen pro zobrazenou peněženku).
  - Známé omezení (obnova ze slov) zapsat do `docs/ARCHITEKTURA.md`.
- [ ] **Step 4: Run** stejný příkaz. Expected: PASS.
- [ ] **Step 5: Commit** `urychleno: peněženka si pamatuje urychlené transakce (klíč bumped_txids)`

### Task 2: Texty – značka v seznamu a rada k poplatku

**Files:**
- Modify: `app/src/main/java/io/github/milahajek/hayek/Bumped.kt`
- Test: `app/src/test/java/io/github/milahajek/hayek/BumpedTest.kt` (Robolectric kvůli `Lang.set`; v `@After` vrátit `Lang.set(ctx, "auto")`)

**Interfaces:**
- Produces:
  - `fun pendingSuffix(canBump: Boolean, bumped: Boolean): String`. Priorita: bumped → „ · urychleno“, jinak canBump → „ · lze urychlit“ (stávající text), jinak „“.
  - `data class FeeAdvice(val feeRate: Long, val fastRate: Long)` s `val enough: Boolean` (`feeRate >= fastRate`), `fun text(): String` (věta), `fun recommendation(): String` (řádek doporučení).
  - `fun feeAdvice(feeRate: Long?, estimates: FeeEstimates?): FeeAdvice?`. null, když chybí kterýkoli údaj.

- [ ] **Step 1: Failing tests**, CZ i EN přesné texty z Global Constraints:
  - `suffixOnlyForPending`: `pendingSuffix(true, true) == " · urychleno"`, `pendingSuffix(false, true) == " · urychleno"`, `pendingSuffix(true, false) == " · lze urychlit"`, `pendingSuffix(false, false) == ""`; EN `" · sped up"` / `" · can be sped up"`.
  - `adviceLowFee`: `feeAdvice(2, FeeEstimates(12, 6, 2))!!.text() == "Poplatek je nižší než aktuální doporučení (12 sat/vB), urychlení může pomoct."`, `enough == false`; EN obdobně.
  - `adviceEnough`: `feeAdvice(14, FeeEstimates(12, 6, 2))!!.text() == "Poplatek stačí na rychlé potvrzení, urychlovat není potřeba."`; `recommendation() == "Doporučení sítě pro rychlé potvrzení: 12 sat/vB"`.
  - `adviceEqualIsEnough`: `feeAdvice(12, FeeEstimates(12, 6, 2))!!.enough`.
  - `adviceNeedsBothValues`: `feeAdvice(null, FeeEstimates(12, 6, 2)) == null`, `feeAdvice(5, null) == null`.
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*BumpedTest'`. Expected: FAIL kompilace.
- [ ] **Step 3: Implement** v `Bumped.kt` (texty přes `L(cs, en)`).
- [ ] **Step 4: Run.** Expected: PASS.
- [ ] **Step 5: Commit** `urychleno: texty „urychleno“ a rada k poplatku (CZ/EN)`

### Task 3: Napojení na obrazovky a nové snímky

**Files:**
- Modify: `WalletScreens.kt:272-273` (`TxRow`): `+ pendingSuffix(tx.canBump, vm.isBumped(tx.txid))` místo `if (tx.canBump) … else ""`.
- Modify: `TxDetail.kt` za řádek s poplatkem (ř. 106–110): pro `!tx.confirmed && !incoming` a `feeAdvice(tx.feeRate, vm.feeEstimates)` ≠ null zobrazit:
  - `recommendation()`, 13 sp, `onSurfaceVariant`;
  - `text()`, 13 sp, zeleně `0xFF2E9E4F`, když `enough`, jinak `HayekOrange`.
- Modify: `WalletViewModel.openTxDetail`: odhad načíst pro každou nepotvrzenou odchozí transakci (`!tx.confirmed && tx.deltaSat < 0`). `bumpSuggested` nastavovat jen při `tx.canBump` (beze změny chování urychlení).
- Test: `ScreenshotTest.kt`, tři nové snímky:
  - `32_seznam_urychleno`: Home, `pendingOut` v seznamu označený `bumpedTxs.mark(...)` → „Čeká na potvrzení · urychleno“;
  - `33_detail_nizky_poplatek`: `pendingOut` (2 sat/vB), `feeEstimates = FeeEstimates(12, 6, 2)` → oranžová věta s 12 sat/vB a tlačítko Urychlit;
  - `34_detail_poplatek_staci`: `pendingOut.copy(feeRate = 14)` označený jako urychlený, stejný odhad → zelená věta a tlačítko Urychlit pořád vidět.

- [ ] **Step 1:** Přidat tři snímkové testy (vzor `s27_txdetail`, `screen = true` u detailu).
- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*ScreenshotTest'` a prohlédnout snímky 32–34. Expected: texty ještě chybí (červená fáze).
- [ ] **Step 3:** Upravit `TxRow`, `TxDetailDialog`, `openTxDetail` podle výše.
- [ ] **Step 4: Run** znovu a prohlédnout 32–34. Expected: texty přesně podle Global Constraints; `27_detail_transakce` beze změny (odhad tam není).
- [ ] **Step 5: Commit** `urychleno: značka v seznamu a rada k poplatku v detailu`

**Odchylka při provedení (2026-12-03):** snímky nejsou v `ScreenshotTest`, ale v nové třídě `UrychlenoShotsTest` (`u1_seznam_urychleno`, `u2_detail_nizky_poplatek`, `u3_detail_poplatek_staci`, všechny v jednom testu).
- Snímkové testy běží v jednom procesu a předávají si stav (nastavení, Compose).
- Nové testy v `ScreenshotTest` změnily referenční snímky 11 a 17. Značka „urychleno“ v `PromoTest` prosákla do dalších promo snímků.
- Třída s názvem „Urychleno…“ běží podle abecedy až po všech stávajících snímkových testech.
- V celé sadě se obrazovka přesto nepřekreslí. Test proto běží jen samostatně (`-Dhayek.shots.urychleno=1`, `~/refaktor-shots/promo3.sh`) a má vlastní referenci `~/refaktor-shots/baseline-urychleno`. V celé sadě se přeskočí.

**Doplněno po code review (2026-12-03):**
- `prune` nesmaže čerstvou značku, dokud ji seznam aspoň jednou neukázal. Sync hned po urychlení ještě může od serveru dostat původní transakci.
- Odhad 1/1/1 (náhradní hodnota z `WalletCore.feeEstimates()`, když server odhad nemá) se bere jako chybějící.
- Rada se neukáže u platby, na kterou navazuje další (`hasChild`). Logika je v `txFeeAdvice(tx, estimates)`.
- `openTxDetail` před načtením nového odhadu zahodí starý.
- Testy: `freshMarkSurvivesPruneUntilSeen`, `openTxDetailDropsStaleEstimate`, `adviceHiddenWhenServerHasNoEstimate`, `adviceOnlyForPendingOutgoingWithoutChild`.

### Task 4: Ověření a revize

- [ ] `~/refaktor-shots/verify.sh`. Expected:
  - 0 skutečných selhání;
  - 66 referenčních snímků se neliší (kromě známých nestabilních);
  - `UrychlenoShotsTest` se v celé sadě přeskočí; u1–u3 shodné s `baseline-urychleno` (`promo3.sh`).
- [ ] `git diff oprava-sync --stat -- <zakázaná zóna>` = prázdné; `git diff main -- app/build.gradle.kts` = prázdné.
- [ ] superpowers:verification-before-completion.
- [ ] differential-review ve dvou samostatných částech, zpráva do `docs/REFAKTOR_REVIEW.md` jako nová sekce: (a) `main..oprava-sync` (WalletCore.sync, zakázaná zóna), (b) `oprava-sync..urychleno` (nová funkce).
- [ ] superpowers:requesting-code-review. Nálezy opravit, znovu `verify.sh`.
- [ ] Commit zprávy z revize.

### Task 5: Verze 1.29.0 a APK

- [ ] `app/build.gradle.kts`: `versionCode = 68`, `versionName = "1.29.0"`.
- [ ] `fastlane/metadata/android/{cs-CZ,en-US}/changelogs/68.txt`: úklid kódu z 1.28, nová informace u urychlení a „Méně zbytečných hlášek o nedostupném uzlu při slabém signálu“ (max. 500 znaků).
- [ ] Commit `Verze 1.29.0 (68): „urychleno“ a poplatek proti doporučení sítě + úklid kódu z 1.28`.
- [ ] Na Windows: `git fetch wsl urychleno` a ff-merge do lokální `main` (stejně jako u 1.28.0). Nic nepushovat.
- [ ] Debug APK → `C:\Users\milah\Desktop\zdrojaky\hayek-1.29.0-debug.apk`.
- [ ] Nepodepsaný release (skript jako `release128.sh`, KS_PASS odstraněn, `release.jks` v repu nesmí být) → `C:\Users\milah\Desktop\zdrojaky\hayek-1.29.0-release-unsigned.apk`. Ověřit zarovnání, verzi z `aapt2`, SHA-256.
- [ ] Uživateli napsat příkazy: podpis, ověření otisku (`88d92fb9…9090c5d`), push `main` a tagu `v1.29.0`.
