# Plán refaktoringu Hayek Wallet (úklid bez změny chování)

> **Pro AI agenty:** Povinná dovednost: superpowers:executing-plans (krok za krokem v jedné relaci).
> Kroky mají zaškrtávací políčka (`- [ ]`).

**Cíl:** čitelnější kód (kratší řádky, menší `WalletViewModel.kt`, jedno místo pro nastavení), aplikace se chová
**přesně stejně** a je stejně bezpečná.

**Postup:** nejdřív pojistky (testy + porovnání snímků obrazovek), pak malé mechanické kroky od nejbezpečnějšího.
Po každém kroku build + všechny testy + porovnání snímků + commit.

**Technologie:** Kotlin, Jetpack Compose, BDK 3.1.1, Robolectric 4.18.1, Roborazzi 1.79.0.

**Zadání:** `C:\Users\milah\Desktop\zdrojaky\Zadani_refaktor_Hayek.md` · mapa aplikace: `docs/ARCHITEKTURA.md`

## Globální pravidla (platí pro každý krok)

1. Žádná změna chování, žádné opravy po cestě – nález zapsat do `docs/REFAKTOR_NALEZY.md`.
2. `build.gradle.kts`, `AndroidManifest.xml`, verze knihoven, podepisování: **beze změny**.
3. Názvy souborů SharedPreferences a klíčů, `dbFile`, SecureStore/SealBox/Keystore aliasy, derivační cesty,
   formát BIP-329: **beze změny, řetězce kopírovat doslova**. Hlídá je `PrefsCharacterizationTest` (nesmí se měnit).
4. Zakázaná zóna (jen přeformátování řádků): `WalletCore.kt`, `SecureStore.kt`, `SealBox.kt`, `CertPinning.kt`,
   `Headers.kt`, `ElectrumRaw.kt`, `Bip174.kt`, `DiceCheck.kt`, `Passphrase.kt`, `Util.kt` (`untrusted`).
5. Existující test se nikdy neupravuje, aby prošel. Když krok neprojde, vrátit (`git reset --hard HEAD`) a zkusit jinak.
6. Nic se nepřipojuje k reálným peněženkám ani uzlu (testy používají jen 10.x / 192.168.x adresy bez spojení),
   na podpisové klíče se nesahá. Nic se nepushuje na GitHub.
7. Práce probíhá ve WSL (`~/hodl-wallet`, větev `refaktor`); po každé fázi se commity přenesou do Windows
   (`git fetch wsl --tags` + `git merge --ff-only wsl/refaktor`).

## Kontrola po každém kroku („zelená“)

```bash
~/refaktor-shots/verify.sh      # build + 267 testů + porovnání 66 snímků s referencí
```
Zelená = výpis `selhalo N (z toho skutečně 0)`, `lišících se: 0`, návratový kód 0.

## Na co si dát pozor (nepokryto testy)

1. **Pořadí zápisů `commit()` vs `apply()`** při mazání/přidávání peněženky (seznam musí být na disku dřív než
   tajemství). Při přesunu kódu zachovat přesně, které volání je `commit()`.
2. **Chování při pádu uprostřed** (`planRemoval` → `saveWallets` → `removeSeed`) – pořadí řádků se nesmí prohodit.
3. **Kontext aktivní peněženky** (`notesPrefs`, `tagPrefs`, `wPrefs` se mění při `activate`): pomocník musí číst
   *aktuální* soubor, ne ten z doby svého vytvoření.
4. **Compose stav** (`mutableStateOf`, `tagsVersion`, `notesVersion`, `pinVersion`): po přesunu musí obrazovky
   dál překreslovat při změně – hlídají to snímky jen částečně, proto ruční test na telefonu.
5. **Zápisy, které v testu nejdou vyvolat** (vyžadují skutečnou peněženku): `dust_ids`/`dust_seen` v `guardDust`,
   `t:<txid>` při odeslání a RBF. Tyto řádky se v refaktoringu **nepřesouvají** (zůstávají ve ViewModelu).

---

## Fáze 0 – příprava ✅ (čeká na schválení)

- [x] Čistý strom, tag `pred-refaktorem` (= a9cac17 = v1.27.3), větev `refaktor`.
- [x] Výchozí stav: build OK, **247 testů prošlo**, 5 přeskočeno (už dřív), testy trvají ~90 s, celý běh ~2,5 min.
- [x] Screenshoty: reference 66 snímků v `~/refaktor-shots/baseline`, skript `~/refaktor-shots/verify.sh`
      (režim Roborazzi VerifyAndRecord zapnutý přes `JAVA_TOOL_OPTIONS`, **build.gradle.kts beze změny**).
      Dva snímky kolísají i bez změny kódu (`p16_verify`, `request`) – skript je vynechává, viz NALEZY.
- [x] `PrefsCharacterizationTest` (20 testů): názvy souborů a klíčů, co zapisují akce, výchozí hodnoty,
      poznámky, značky, kontakty, více peněženek, mazání, záloha BIP-329 (zlatý soubor), LN záloha, vlastní server.
- [ ] Commit testů + `docs/REFAKTOR_PLAN.md` + `docs/REFAKTOR_NALEZY.md`, přenos do Windows.

## Fáze 1 – dlouhé řádky (jen formátování)

Pravidlo: řádky > 120 znaků rozlámat; stejné výrazy, stejné pořadí, žádné přejmenování, žádný formátovač.
Kontrola navíc: `git diff -w --word-diff-regex='[^[:space:]]+'` musí ukázat **nulový rozdíl** kromě bílých znaků
(tj. změnily se jen mezery a konce řádků).

Pořadí (jeden commit na soubor, za každým zelená): `LightningUi.kt` (124 dlouhých řádků), `WalletScreens.kt` (125),
`SettingsScreen.kt` (73), `SetupScreens.kt` (69), `NetworkUi.kt` (57), `TxDetail.kt` (40), `PassphraseUi.kt` (19),
pak ostatní podle počtu; `WalletViewModel.kt` (143) až nakonec.
Zakázaná zóna: jen pokud je to čisté zalomení řádku (ověřeno stejnou kontrolou bílých znaků).

Pozor v Kotlinu: zalomení před binárním operátorem (`+`, `?:`, `&&`) mění význam – lámat **za** operátorem nebo
uvnitř závorek. Proto ta kontrola + build + testy.

## Fáze 2 – rozdělení `WalletViewModel.kt` (1 482 řádků)

Vzor pro každý bod: nová třída v novém souboru, ViewModel ji drží jako `private val` / `val` a jeho veřejné funkce
a vlastnosti **zůstávají se stejným jménem a podpisem** (jen přeposílají) → obrazovky ani testy se nemění.
Pomocník dostává funkce místo hodnot (např. `prefs: () -> SharedPreferences`), aby četl vždy soubor aktivní peněženky.

| # | Pomocník (soubor) | Co se přesune (dnes řádky ve VM) |
|---|---|---|
| 2.1 | `MinersModel` (`MinersModel.kt`) | `addMiner`, `removeMiner`, `refreshMiners`, stav těžařů (~296–335) |
| 2.2 | `NetworkModel` (`NetworkModel.kt`) | `openNetwork`, `refreshNetwork`, stav sítě |
| 2.3 | `ContactsModel` (`ContactsModel.kt`) | Adresář + Žádost o platbu (378–408): `saveContact`, `removeContact`, `contactFor`, `rememberRequest`, `applyRequestNotes` |
| 2.4 | `LabelsModel` (`LabelsModel.kt`) | Poznámky + značky KYC (234–349): `note`, `setNote`, `coinTag`, `setCoinTag`, `addressTag`, `setAddressTag`, `txGroup`, `labelChanged` |
| 2.5 | `NotifyModel` (`NotifyModel.kt`) | Upozornění (350–377): `setNotify`, `notifyEntries`, `refreshNotifyList` |
| 2.6 | `LabelsBackup` (`LabelsBackup.kt`) | BIP-329 (436–520): `labelsForExport`, `exportLabels`, `importLabels` |
| 2.7 | `Appearance` (`Appearance.kt`) | skrytí zůstatku, motiv, explorer, snímky obrazovky |
| 2.8 | `PinsModel` (`PinsModel.kt`) | `acceptPin`, `rejectPin`, `forgetPin`, `pinNotice` – **jen přesun, nic jiného** |

Nepřesouvá se (citlivé): více peněženek a přepínání, zapečetěná slova, odemknutí a založení, odeslání, poplatky,
RBF, ochrana proti prachu.

**Odchylky při provedení (bez vlivu na chování):**
- 2.2: `openNetwork` a `networkReturn` zůstaly ve ViewModelu – řídí navigaci (`screen`), ne stav sítě.
- 2.4: `labelChanged` (a počítadlo `labelChanges`) se přesunuly až v kroku 2.6 do `LabelsBackup`, protože
  počítadlo patří k záloze štítků (export ho nuluje). LabelsModel ho volá přes funkci.

Každý bod: (1) ověřit, že pojistné testy daný kus pokrývají, případně doplnit test **před** přesunem a vidět ho
projít na starém kódu; (2) přesunout; (3) zelená; (4) commit `refaktor 2.N: …`.
Po fázi: **differential-review** proti `pred-refaktorem`, **requesting-code-review**.

## Fáze 3 – jedno místo pro nastavení

- Nový `Settings.kt`: třída `Settings(prefs: SharedPreferences)` s vlastnostmi pro každý klíč souboru `settings`
  (`theme`, `hideBalance`, `server`, `explorer`, `dustThreshold`, `lnLimit`, `contactsJson`, …), klíče jako
  konstanty se **stejným textem**. Tajemství (slova, klíče) sem nepatří.
- Ve ViewModelu i pomocnících nahradit `prefs.edit().put…("klíč", …)` voláním `Settings` – po jednom klíči/skupině,
  za každou skupinou zelená a commit. Zachovat `commit()` tam, kde je dnes `commit()`.
- Test navíc: `SettingsKeysTest` – každá konstanta v `Settings` se rovná doslovnému řetězci z verze 1.27.3.
- Po fázi: **differential-review**.

## Fáze 4 – mrtvý kód

- Seznam z varování kompilátoru (`./gradlew compileDebugKotlin` – „never used“) a hledání v kódu; ověřit i testy,
  reflexi a manifest (widget, přijímač notifikací, WorkManager).
- **Seznam ukázat autorovi před mazáním.** Mazat až po souhlasu, po skupinách, zelená + commit.

## Fáze 5 – závěr

1. **differential-review**, **sharp-edges**, **insecure-defaults** nad `pred-refaktorem..refaktor`; zvlášť ověřit
   seed, šifrování, podpis, certifikáty, ověřování řetězu (`git diff pred-refaktorem -- <zakázaná zóna>` = jen bílé znaky).
2. Aktualizovat `docs/ARCHITEKTURA.md`.
3. Shrnutí česky: změny po souborech, úbytek řádků, největší soubory, nálezy, kontrolní seznam pro ruční test.
4. Verze až po souhlasu. Nic se nepublikuje ani nepushuje.
