# Nálezy během refaktoringu (neopravené)

Podle pravidla 1 zadání se chyby nalezené po cestě neopravují, jen zapisují. Opraví se zvlášť.

| # | Fáze | Kde | Co | Dopad |
|---|---|---|---|---|
| 1 | 0 | `LabelsUiTest.paymentRequest` (snímek `build/promo/request.png`) | Snímek se občas pořídí dřív, než `setContent` překreslí obsah – místo obrazovky „Přijmout“ je na něm uvítací obrazovka. | Jen test (propagační snímek), aplikace v pořádku. Při porovnávání snímků se vynechává. |
| 2 | 0 | `PromoTest.p16_verify` | Kontrola zálohy se ptá na slova v náhodném pořadí, takže snímek je pokaždé jiný. Je to záměr aplikace, ne chyba. | Při porovnávání snímků se vynechává. |
| 3 | 1 | `PromoTest.p5_pay` | Faktura v testu má platnost počítanou od `System.currentTimeMillis()`, takže snímek ukazuje „ještě 60 min“ nebo „ještě 59 min“ podle toho, kolik vteřin uběhne do vykreslení. | Jen test, aplikace v pořádku. Při porovnávání snímků se vynechává. |
| 4 | 2 | `PromoTest.p2_ln`, `PromoTest.p22_network` | Snímky ukazují dnešní datum („Aktuální · 2. 12. 2026“ u zálohy kanálů, datum přepočtu obtížnosti), protože test počítá s `System.currentTimeMillis()`. Po půlnoci se proto liší od reference. | Jen test, aplikace v pořádku. Reference snímků se 3. 12. 2026 znovu nahrála na posledním ověřeném commitu (0430dc1); změnily se jen tyto dva snímky (a náhodný `p16_verify`). Při běhu přes půlnoc je třeba referenci nahrát znovu stejným postupem. |
| 5 | 2 | `app/build.gradle.kts` (debug build) | Debug verze nemá `applicationIdSuffix`, takže má stejné `applicationId` jako ostrá aplikace, ale jiný podpis. Na telefonu s ostrou aplikací ji nejde nainstalovat a svádí to k odinstalování ostré aplikace (= ztráta dat v telefonu). | Jen sestavení pro testování. Neopraveno (pravidlo 2 zakazuje měnit nastavení buildu); případná oprava = `debug { applicationIdSuffix = ".debug" }` až po vašem souhlasu. |
| 6 | 4 | `SecureStore.kt:53` `extraNames()`, `SecureStore.kt:337` `signKeyLevel()` | Funkce nikdo nevolá (ani testy). | Žádný na chování. Nesmazáno – `SecureStore.kt` je zakázaná zóna (pravidlo 4). Smazat jen po vašem výslovném souhlasu. |
| 7 | 5 | `Settings.setPin()` (sharp edges SE1) | Veřejná funkce uloží otisk certifikátu bez potvrzení uživatelem; budoucí úprava ji může zavolat z místa, kde certifikát přichází ze sítě, a obejít potvrzovací dialog. | Dnes žádný (volá ji jen `acceptPin` a větev Lightningu). Doporučení: přejmenovat na `saveConfirmedPin`, zúžit viditelnost. |
| 8 | 5 | Konstruktory `LabelsModel` / `LabelsBackup` (SE2), konstanty klíčů peněženky v `Settings` (SE3) | Několik parametrů stejného typu `() -> SharedPreferences` předávaných pozičně; klíče jedné peněženky leží ve třídě nastavení aplikace. Prohození nebo záměna souboru se přeloží bez chyby. | Dnes žádný (hlídají testy). Doporučení: pojmenované argumenty / obalové typy, `WalletKeys` zvlášť. |
| 9 | 5 | `Settings.prefs` veřejné, `setRequest(…, null)` = smazat, `removePin("ln:…")` skládané (SE4–SE6) | Drobné ostré hrany nových rozhraní. | Dnes žádný. Doporučení v `REFAKTOR_REVIEW.md`, oddíl Sharp edges. |

## Nápady na příští verzi

Nejsou to chyby, ale úpravy chování. Do refaktoru proto nepatří.

| # | Odkud | Nápad | Proč |
|---|---|---|---|
| N1 | test na S10 po refaktoru (3. 12. 2026) | U urychlené transakce zobrazit „urychleno“ místo „lze urychlit“. V detailu transakce ukázat její aktuální poplatek (sat/vB) proti doporučení sítě. | Aby lidé neurychlovali zbytečně a opakovaně transakci, jejíž poplatek už doporučení sítě odpovídá. Každé další urychlení stojí další poplatek. |
