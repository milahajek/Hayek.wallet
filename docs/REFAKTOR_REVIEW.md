# Bezpečnostní revize rozdílu (differential review) – refaktor fáze 1 a 2

- **Rozsah:** větev `refaktor` (7b47db4) proti tagu `pred-refaktorem` (a9cac17), 53 commitů.
- **Metoda:** skill *differential-review* (Trail of Bits), strategie FOCUSED (střední projekt).
- **Datum:** 3. 12. 2026.

## Shrnutí

| Riziko | Počet | Poznámka |
|---|---|---|
| Vysoké | 0 | – |
| Střední | 0 | – |
| Nízké / informativní | 5 | Viz níže. Žádné nevyžaduje změnu kódu. |

**Závěr:** Změny nemění chování aplikace. Klíče ve SharedPreferences, pořadí zápisů, zacházení se soubory aktivní peněženky, tok potvrzení certifikátu uzlu ani souběh (zámek spojení, korutiny) se nezměnily. Míra jistoty: **vysoká** pro fázi 1 (ověřeno bajtkódem), **vysoká až střední** pro fázi 2 (ověřeno testy, snímky, porovnáním textů a ručním čtením; přepnutí peněženky za běhu nemá vlastní test, viz bod 3).

## Fáze 1 – jen zalamování řádků (42 commitů)

- Po každé skupině souborů se porovnával normalizovaný bajtkód s referencí (`bytecheck.sh` / `semantic.py`). Výsledek byl vždy „CHOVÁNÍ SHODNÉ“.
- Zakázaná zóna (`WalletCore`, `SecureStore`, `SealBox`, `CertPinning`, `Headers`, `ElectrumRaw`, `Bip174`, `DiceCheck`, `Passphrase`, `Util`) dostala jen nové zalomení řádků. `SealBox` a `Bip174` nebylo potřeba měnit vůbec, `DiceCheck` zůstal beze změny.
- Riziko: **nízké**. Bajtkódová kontrola vylučuje změnu logiky.

## Fáze 2 – přesun částí WalletViewModelu do pomocných tříd (8 commitů)

| Krok | Nová třída | Riziko podle obsahu | Testy, které přesun hlídají |
|---|---|---|---|
| 2.1 | MinersModel | nízké (jen domácí síť, čtení) | PrefsCharacterizationTest (klíč `miners`), PromoTest p22 |
| 2.2 | NetworkModel | střední (spojení, zámek) | PromoTest p22 (snímek), NetworkCache testy |
| 2.3 | ContactsModel | střední (adresy příjemců) | PrefsCharacterizationTest (`contacts`, `rq:`), LabelsUiTest |
| 2.4 | LabelsModel | střední (KYC značky → výběr mincí) | PrefsCharacterizationTest (značky, txGroup), PromoTest.txGroups |
| 2.5 | NotifyModel | nízké | PrefsCharacterizationTest (`notify`/`enabled`) |
| 2.6 | LabelsBackup | **vysoké** (import cizího souboru, zmrazení mincí) | PrefsCharacterizationTest (zlatý export, import jen doplňuje), Bip329 testy |
| 2.7 | Appearance | nízké | PrefsCharacterizationTest (všechny 4 klíče) |
| 2.8 | PinsModel | **vysoké** (ověření certifikátu uzlu) | PrefsCharacterizationTest (accept/reject/forget, `pin:`), PinKeyTest |

### Co bylo ověřeno

1. **Texty a klíče:** skript `strcheck.py` porovnal všechny řetězce v uvozovkách v celém modulu `app/src/main` mezi tagem `pred-refaktorem` a HEAD (komentáře se vynechávají). Výsledek: **0 zmizelých, 0 nových**. Žádný klíč SharedPreferences, žádná hláška ani formátovací řetězec se nezměnily ani neztratily.
2. **Aktivní peněženka:** soubory poznámek, značek a nastavení peněženky (`notesPrefs`, `tagPrefs`, `wPrefs`) dál drží ViewModel a mění je jen `activate()` a `deleteEverything()`. Pomocné třídy je dostávají jako funkce (`{ notesPrefs }`), takže je při každém použití čtou znovu, stejně jako dřív. V `LabelsBackup.importLabels` se soubor uloží do proměnné až po posledním čekání (čtení souboru, dešifrování) a mezi uložením a použitím už se nečeká, takže chování je shodné s původním.
3. **Pořadí zápisů:** všechny `edit()…apply()` jsou přesunuté doslova a ve stejném pořadí vzhledem k `notesVersion++`, `tagsVersion++` a `labelChanged()`. V `rejectPin` zůstalo pořadí: smazání pinu → `pinVersion++` → `pinNotice = null` → `connected = false` → `announceConnect = false` → odpojení jader → `PinnedRelay.forget` → hláška.
4. **Certifikát uzlu:** úložiště otisků `pins` (PinStore), které při novém certifikátu vyhazuje `NewCertException` a nic neuloží, zůstalo beze změny ve ViewModelu. `PinsModel` se vytváří **před** ním, takže `pinNotice` je k dispozici dřív, než ho `pins.set` může nastavit.
5. **Souběh:** pomocné třídy dostávají stejný objekt `lock` (Mutex) a `viewModelScope` přes funkci. `setNotify`, `exportLabels` a `importLabels` dál běží ve ViewModelu přes `run { }`, takže se zachoval příznak `busy` i převod chyb na hlášky (včetně dialogu nového certifikátu).
6. **Viditelnost:** pomocné objekty jsou ve ViewModelu `private val`. Vlastnosti, které měly `private set` (`contacts`, `notesVersion`, `tagsVersion`, `labelChanges`, `hideBalance`, `theme`, `explorerUrl`, `allowScreenshots`, `notifyEnabled`), ho mají dál. Veřejné settery v pomocných třídách nejsou zvenku ViewModelu dosažitelné.

### Nálezy (nízké / informativní)

| # | Kde | Popis | Dopad |
|---|---|---|---|
| R1 | `WalletViewModel` – `appearance` | Nastavení vzhledu se při startu čtou o něco dřív než dřív: `theme`, `explorer` a `allow_screenshots` se teď čtou spolu s `hide_balance`. Mezi původní a novou pozicí nic tyto klíče nezapisuje (zapisují je jen jejich settery). | Žádný. |
| R2 | `LabelsModel` / `ContactsModel` → `labelChanged()` | Funkce volá `labelsBackup`, který se vytváří později než tyto dvě třídy. Volá se ale jen při akci uživatele nebo po synchronizaci, nikdy během vytváření ViewModelu. Testy, které ViewModel vytvářejí (přes 60), by chybu odhalily. | Žádný; jen poznámka pro budoucí úpravy. |
| R3 | Přepnutí peněženky za běhu | Žádný test nepřepíná peněženku za běhu (`switchWallet` potřebuje odemčená jádra) a pak nezapisuje poznámku nebo značku. Správnost je dána stavbou kódu (funkce čtou aktuální soubor) a nepřímo ji hlídají testy `activeSecondWalletUsesItsOwnFiles` a `removeSecondWalletClearsOnlyItsFiles`, které soubory za běhu mění přes `activate()`. | Doporučení: na S10 ručně ověřit (kontrolní seznam, bod „Více peněženek“). |
| R4 | Zmrazení mincí při importu BIP-329 | Větev, kde import zmrazí mince přes `WalletCore.setFrozen`, nemá test (potřebuje jádro peněženky). Kód je přesunutý doslova (stejné texty, stejný zámek, jen zmrazit, nikdy rozmrazit). | Doporučení: ruční ověření na S10. |
| R5 | Kontrolní skript `step2.sh` | První pokus o krok 2.6 neprošel kompilací, ale skript ho vyhodnotil jako zelený (0 testů = „0 chyb“) a commit vytvořil. Commit byl hned vrácen (`git reset --soft`, nikam neodešel) a skript nově vyžaduje, aby nebyla chyba kompilace a proběhlo aspoň 267 testů. Kroky 2.1–2.5 měly ve výstupu 267 testů a fáze 1 měla navíc bajtkódovou kontrolu, takže chyba nikde jinde nezpůsobila škodu. | Žádný na kód aplikace. |

## Nezávislé code review (skill requesting-code-review)

Samostatný revizor dostal jen rozsah commitů 0430dc1..7b47db4 a pravidla. Každý přesunutý blok porovnal s původním
souborem. **Verdikt: připraveno ke sloučení, 0 kritických, 0 důležitých nálezů.** Potvrdil pořadí zápisů, klíče,
čtení souborů aktivní peněženky, pořadí inicializace, tok potvrzení a odmítnutí certifikátu i viditelnost členů.
Drobnosti: dvě nezapsané odchylky od plánu a skryté riziko pořadí inicializace. Obojí je doplněno v commitu 49ae773
(zápis v plánu a komentář v kódu). Veřejné settery v pomocných třídách a `val ctx = app` v NotifyModel jsou neškodné
a zůstaly beze změny. Doporučení: před sloučením ruční kontrola na telefonu, že se obrazovky po změně překreslují
(viz `REFAKTOR_S10.md`).

## Fáze 3 – jedno místo pro soubor nastavení (`Settings.kt`, commity 3.1–3.7)

Rozsah: dab484a..0cc42ba. Riziko podle obsahu je **vysoké**, protože se mění všechny zápisy do souboru `settings`, včetně seznamu peněženek a otisků certifikátů. Proto jsem prošel celý rozdíl řádek po řádku.

| Kontrola | Výsledek |
|---|---|
| Klíče | Každá konstanta v `Settings` = doslovný řetězec z 1.27.3 (nový test `SettingsKeysTest`, 4 testy). Klíče s předponou se skládají jinak (`"$PIN_PREFIX$hostPort"`, `"ln:${…}"`), ale za běhu z nich vznikne doslova stejný text (`pin:host:port`, `pin:ln:host:port`, `rq:adresa`). Hlídá to SettingsKeysTest i PrefsCharacterizationTest. Žádný jiný text v uvozovkách nepřibyl (`strcheck.py`). |
| `commit()` vs `apply()` | `commit()` zůstal přesně na 3 místech, kde byl: seznam peněženek a dvakrát číslo peněženky. Všude jinde `apply()`. |
| Transakce | Vícenásobné zápisy zůstaly jednou transakcí se stejným pořadím klíčů: záloha kanálů (set + čas), smazání zálohy kanálů, klíče hlavní peněženky (4 klíče), úplné smazání (11 klíčů), smazání všech `rq:`. |
| Výchozí hodnoty | Čtení vrací přesně totéž co SharedPreferences, včetně null. Úpravy u volajícího (`?: DEFAULT_SERVER`, `isNullOrBlank()`, `?: DEFAULT_EXPLORER`) zůstaly beze změny. |
| Pořadí vyhodnocení | U `setLnBackedUp` a `setRequest` se hodnota (otisk kanálů, čas, zkrácený popis) spočítá těsně před `edit()` místo uvnitř něj. `edit()` nemá žádný pozorovatelný účinek, takže výsledek je stejný. |
| Inicializace | `settings` vzniká hned za `prefs`, dřív než cokoli, co ho používá (seznam peněženek, obrazovka, server). |
| Certifikát uzlu | `pins.get/set`, potvrzení, odmítnutí a zapomenutí jen zaměnily volání. Pořadí kroků v `rejectPin` je beze změny. |

**Nálezy:** žádné vysoké ani střední.
- F3-1 (informativní): mimo ViewModel a pomocné třídy čtou soubor `settings` dál přímo `Lang.kt` (`lang`), `Miners.kt` (`miners`), `IncomingNotifier.kt` a `Network.kt` (`server`, `hide_balance`). Plán fáze 3 je mimo svůj rozsah nechává. Konstanty `LANG` a `MINERS` v `Settings` už jsou, takže je půjde přepojit později.
- F3-2 (informativní): soubory jednotlivých peněženek (`w_<id>`, `notes*`, `coin_tags*`) se čtou dál přímo. Nejsou to nastavení aplikace a plán je do fáze 3 nezahrnul. Konstanty pro klíče peněženky (`label_changes`, `labels_backup_at`, `dust_seen`, `dust_ids`) v `Settings` jsou, protože u hlavní peněženky leží v souboru `settings`.

## Fáze 4 – mrtvý kód (commity 4.1, 4.2)

- 4.1: 18 nepoužívaných importů. Bajtkód **bajtově shodný**.
- 4.2: `LightningHomeCard`, karta nepoužívaná od 1.19.1 (commit 7dc9cd2). Není to bezpečnostní kód, nepochází z opravy po auditu a nic ji nevolá.
- Riziko: nízké.

## Závěrečná kontrola celého rozsahu `pred-refaktorem..refaktor` (fáze 5)

Seed, šifrování, podpis, certifikáty a ověřování řetězu:

| Kontrola | Nástroj | Výsledek |
|---|---|---|
| Zakázaná zóna (10 souborů) | `zonecheck.py` (kód bez komentářů a bílých znaků) + `zonediff.py` (rozdíl po tokenech) | `SealBox`, `Bip174`, `DiceCheck` **beze změny**. `Headers`, `ElectrumRaw`, `Passphrase`, `Util`: kód shodný. `WalletCore` (4×), `SecureStore` (7×), `CertPinning` (2×): jediný rozdíl je **středník nahrazený novým řádkem** (`a; b` → dva řádky), což je v Kotlinu totéž. Komentáře všude shodné. Ve fázi 1 navíc ověřeno bajtkódem („CHOVÁNÍ SHODNÉ“). |
| Další soubory citlivé na bezpečnost | totéž | `Lightning` (TLS a otisk uzlu LND), `IncomingNotifier` a `Network` (spojení na pozadí s piny), `Coldcard`, `BackupCheck`, `Wallets`, `Bip329`, `Bip21`, `QrScan`, `Contacts`, `Fees`, `SpendCost`, `MainActivity`: jen bílé znaky a středníky. V `Lightning` navíc smazán nepoužívaný import `HttpURLConnection` (skupina A). |
| Funkce ViewModelu | `funccheck.py` (tělo každé funkce bez bílých znaků, komentářů a `;`) | **93 funkcí beze změny**, mezi nimi odemknutí, založení a obnova, zobrazení a zapečetění slov, příprava, podpis a odeslání platby, RBF, CPFP, ověření řetězu (`verifyChain`), ochrana proti prachu a Lightning platby. 54 změněných a 3 chybějící jsou přesně ty z fází 2 a 3 (přesun do pomocné třídy, přeposlání, přepojení na `Settings`). U citlivých (`activate`, `removeWallet`, `saveAndOpen`, `savePubs`, `unlocked`, `deleteEverything`) jsem rozdíl prošel po tokenech: jen záměna `prefs…` → `settings…` se stejným klíčem a `commit()` u čísla peněženky zachován. |
| Klíče a texty | `strcheck.py` | Žádný klíč nezmizel. Nové jsou jen konstanty v `Settings` se stejným textem a skládání `"pin:"`/`"rq:"` + hodnota, které za běhu dává stejný klíč (SettingsKeysTest). |
| Build a závislosti | `git diff --stat` | `build.gradle.kts`, manifest, `applicationId`, podepisování, verze: **beze změny**. Žádná nová závislost. |
| Testy | `verify.sh` | 271 testů (247 původních + 20 pojistných z fáze 0 + 4 nové pro Settings), 0 skutečných chyb, 66 snímků beze změny. Žádný existující test se neměnil. |

**Závěr celé revize:** v práci se seedem, šifrováním, podpisem, certifikáty a ověřováním řetězu se nezměnilo nic kromě rozložení řádků. Vysoká ani střední rizika nebyla nalezena. Míra jistoty: vysoká.

## Sharp edges – nová rozhraní z refaktoru (fáze 5)

Metoda: skill *sharp-edges* (Trail of Bits). Prošel jsem 9 nových tříd a u každého veřejného vstupu hledal, jak ho budoucí úprava může snadno použít špatně: prázdné nebo null hodnoty, prohozené parametry stejného typu, obejití bezpečnostního kroku. Zkoumané hrozby: líný vývojář, zmatený vývojář a útočník, který ovládá vstup (adresa serveru, soubor zálohy). Útočník nad těmito rozhraními žádnou novou cestu nemá: vstupy ze sítě a ze souborů procházejí stejnými kontrolami jako dřív.

| # | Závažnost | Kde | Ostrá hrana | Dnes | Doporučení (budoucí úprava, mění kód) |
|---|---|---|---|---|---|
| SE1 | Střední | `Settings.setPin()` | Pohodlná veřejná funkce uloží otisk certifikátu **bez potvrzení uživatelem**. Kdo by ji zavolal z místa, kde certifikát přichází ze sítě (např. pro „opravu“ opakovaného dialogu), obejde záměrné `NewCertException` v `pins.set()` (TOFU s potvrzením). Dřív šlo totéž přes `prefs.edit()`, ale méně nápadně. | Volají ji jen `acceptPin` (po potvrzení) a větev `ln:` v `pins.set` (Lightning má potvrzení předem). Správně. | Přejmenovat na `saveConfirmedPin()` a do KDoc dát zákaz volání bez potvrzení; případně zúžit viditelnost. |
| SE2 | Střední | `LabelsModel(...)`, `LabelsBackup(...)` | Parametry stejného typu se předávají pozičně: `notesPrefs`, `tagPrefs` a `wPrefs` jsou všechny `() -> SharedPreferences`. Prohození se přeloží bez chyby a poznámky by se zapisovaly do souboru značek (nebo naopak). | Pořadí je správně; hlídá to PrefsCharacterizationTest (kontroluje konkrétní soubory `notes_w2`, `coin_tags_w2`, `w_w2`). | Pojmenované argumenty při volání (`notesPrefs = { … }`), nebo malé obalové typy (`NotesFile`, `TagsFile`). |
| SE3 | Nízká až střední | `Settings.LABEL_CHANGES`, `LABELS_BACKUP_AT`, `DUST_SEEN`, `DUST_IDS` | Konstanty klíčů **jedné peněženky** stojí ve třídě souboru `settings`. Kdo by je použil přes `settings.prefs`, zapíše počítadlo vždy hlavní peněžence, ne zobrazené. | Používá je jen `removePrimaryWalletKeys` a `removeOnDeleteEverything`, kde je to správně (hlavní peněženka). | Přesunout do vlastního objektu `WalletKeys` a odlišit od nastavení aplikace. |
| SE4 | Nízká | `Settings.prefs` je veřejné `val` | Otevřená cesta k syrovému zápisu s libovolným klíčem a `apply()` / `commit()` mimo jediné místo. | Nikdo ji zvenku nepoužívá (`grep`: 0 výskytů `settings.prefs`). | Změnit na `private val`. |
| SE5 | Nízká | `Settings.setRequest(address, null)` | `null` znamená „smazat“. Zmatený volající může poslat `null` omylem. | Jediný volající převádí prázdný text na `null` (stejně jako dřív). | Samostatná funkce `removeRequest()`. |
| SE6 | Nízká | `Settings.removePin("ln:…")` | Klíč Lightningu vzniká skládáním řetězců. Server Electra pojmenovaný `ln` (`ln:50002`) má podobný tvar; `pins.set` to rozlišuje počtem dvojteček, `removePin` ne. | Volá se jen s `"ln:" + hostPort` z konfigurace LND, tedy správně. Chování je stejné jako před refaktorem. | `removeLnPin(hostPort)` místo skládání u volajícího. |
| SE7 | Nízká | Pořadí vytváření pomocných tříd ve ViewModelu | Funkce volající `labelsBackup` nebo `minersModel` se nesmí volat z inicializace nad jejich deklarací (jinak NullPointerException). | Ošetřeno komentářem (krok 2.9), dnes se tak nevolají. | Případně `by lazy`. |

Kladně: okamžitý zápis (`commit()`) seznamu a čísla peněženek je skrytý uvnitř `Settings`, takže ho volající nemůže omylem změnit na `apply()`. Hromadná mazání jsou jedna funkce, takže se nedá zapomenout klíč.

Všechny body jsou zapsané v `REFAKTOR_NALEZY.md` (7–9). Neopraveno: každá oprava mění kód nad rámec čistého refaktoru.

## Insecure defaults (fáze 5)

**Automatický audit skillu *insecure-defaults:audit* NEPROBĚHL.** Spouští se nástrojem `Workflow`, který v této relaci Claude Code není k dispozici. Audit jsem proto udělal **ručně** podle referenčního korpusu skillu (6 kategorií). Nemá tedy sílu automatického běhu: chybí paralelní průchody a nezávislé vyvracení nálezů.

| Kategorie korpusu | Co jsem prověřil | Výsledek |
|---|---|---|
| Výchozí hodnoty nastavení (dotčené refaktorem) | Všechna čtení `get…(klíč, výchozí)` ve všech souborech: `pred-refaktorem` vs. HEAD (`defaults.sh`) | **Shodné.** Mění se jen zápis klíče (konstanta místo textu). Bezpečné výchozí hodnoty zůstaly: snímky obrazovky zakázané (`false`), žádný přednastavený server ani prohlížeč bloků (`""` → první spuštění se zeptá), otisk certifikátu `null` → potvrzovací dialog (selže bezpečně), práh prachu 1 000 sat, limit Lightningu 100 000 sat. Hlídá SettingsKeysTest `defaultsOnEmptyFile` a PrefsCharacterizationTest. |
| Ladicí funkce | Manifest (`debuggable`), `BuildConfig.DEBUG`, `Log.*`, `printStackTrace`, ladění WebView | Nic. `debuggable` nastavuje jen debug build (standard Androidu). |
| Výchozí přihlašovací údaje | Hesla, klíče a `admin` v kódu | Nic. |
| Záložní tajemství | Tajemství s výchozí hodnotou | Nic. Tajemství jsou jen v SecureStore (Keystore, AES-GCM). |
| Příliš volný přístup | Manifest: `allowBackup="false"`, pravidla zálohy a přenosu dat, `exported` | Exportované jsou jen hlavní aktivita (spouštěč) a přijímač widgetu, což je nutné. Beze změny od 1.27.3. |
| Slabá kryptografie / TLS | MD5, SHA-1, ECB, DES, `Random`, „důvěřuj všemu“, `HostnameVerifier` | Šifrování je všude AES-GCM. Dvě místa „důvěřuj všemu“ jsou záměrná a vyvážená: (1) `DiagnosticOnlyTrust` jen pro krok diagnostiky, posílá jen `server.version` a žádná data peněženky; (2) Lightning bez ověření jména hostitele, ale s **vynuceným připnutým otiskem** (bez něj spojení odmítne). Obě místa jsou refaktorem nedotčená. |

**Závěr:** refaktor nezavedl ani nezměnil žádnou nebezpečnou výchozí hodnotu.

### Rozsah, který revize nepokryla

- Žádný běh na skutečném zařízení ani připojení k uzlu (podle pravidla 6 záměrně nic nesahá na reálné peněženky).
- Mimo `app/src/main` přibyl jen nový test `PrefsCharacterizationTest.kt` (fáze 0, žádný existující test se neměnil) a dokumenty v `docs/`. `build.gradle.kts`, manifest ani závislosti se nezměnily (`git diff --stat pred-refaktorem HEAD`).
