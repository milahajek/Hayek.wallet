# Fáze 4 – seznam mrtvého kódu

**Výsledek:** autor schválil skupiny A a B (3. 12. 2026), skupinu C ne.
- A → commit 666e74d `refaktor 4.1`: 18 importů. Bajtkód bajtově shodný.
- B → commit 1b5a0a1 `refaktor 4.2`: `LightningHomeCard`, 35 řádků.
- C (importy v testech) zůstává beze změny.

Po obou krocích: build, 271 testů bez skutečné chyby, 66 snímků beze změny.

Jak se hledalo (3. 12. 2026, stav `c3128aa`):
- **Kompilátor:** `./gradlew compileDebugKotlin --rerun-tasks` nevypsal žádné varování. Kompilátor Kotlinu 2 (K2) nepoužívané deklarace ani importy nehlásí, to umí jen IDE.
- **Vlastní skener** `~/refaktor-shots/deadscan.py`:
  - odstraní komentáře a hledá jména jako celá slova v `app/src/main`, `app/src/test`, `AndroidManifest.xml` a `res/`;
  - jméno, které se vyskytne i v textu nebo řetězci, se počítá jako použité, takže se raději něco přehlédne, než aby se smazal živý kód.
- **Ruční kontrola:** každý kandidát ověřen přes `grep` a historii v gitu.
- **Android lint** (`./gradlew lintDebug`, součást stávajícího buildu, nic nového se nepřidávalo): nenašel žádné nepoužívané zdroje (texty, obrázky, barvy, rozvržení).
- **Kontroly verze Androidu v kódu** (`SDK_INT >= 31 / 33`): všechny jsou potřebné, protože minimální verze je 30.

## Návrh ke smazání (po skupinách, po každé build + testy + snímky + commit)

### Skupina A – nepoužívané importy v aplikaci (18 řádků v 8 souborech, žádný v zakázané zóně)
| Soubor | Import |
|---|---|
| ColdcardUi.kt | `android.app.Activity`, `androidx.compose.ui.Alignment`, `androidx.compose.ui.text.font.FontFamily` |
| Design.kt | `androidx.compose.animation.core.animateDpAsState`, `androidx.compose.foundation.isSystemInDarkTheme` |
| Lightning.kt | `java.net.HttpURLConnection` |
| Motion.kt | `androidx.compose.ui.geometry.Offset` |
| SettingsScreen.kt | `androidx.compose.foundation.clickable` |
| SetupScreens.kt | `androidx.compose.foundation.horizontalScroll`, `androidx.compose.ui.focus.focusRequester` |
| TxDetail.kt | `KeyboardOptions`, `KeyboardType`, `java.text.SimpleDateFormat`, `java.util.Date`, `java.util.Locale` |
| WalletScreens.kt | `android.graphics.Bitmap`, `com.google.zxing.BarcodeFormat`, `com.google.zxing.qrcode.QRCodeWriter` |

Riziko: žádné. Import, který se nepoužívá, nemá vliv na přeložený program, a kdyby přece chyběl, překlad selže.

### Skupina B – nepoužívaná funkce `LightningHomeCard` (LightningUi.kt:44–76, asi 33 řádků)
- Karta Lightningu pro hlavní obrazovku. Naposledy se volala před verzí **1.19.1** („ergonomie hlavní obrazovky“), od té doby ji nic nevolá: ani obrazovky, ani testy, ani snímky.
- Po smazání znovu ověřím, jestli tím nezůstal nepoužitý import nebo barva. Případně je smažu ve stejném kroku.

### Skupina C – nepoužívané importy v testech (12 řádků v 5 souborech) – **jen s vaším výslovným souhlasem**
| Soubor | Import |
|---|---|
| BumpChildTest.kt | `Dispatchers`, `delay`, `launch`, `runBlocking`, `withContext`, `ServerSocket`, `CountDownLatch`, `thread` |
| CertPinningLocalTlsTest.kt | `javax.net.ssl.SSLServerSocket` |
| FeeAndBoundaryMutationTest.kt | `org.bitcoindevkit.Transaction` |
| IncognitoTest.kt | `android.text.InputType` |
| SignedTxShapeTest.kt | `org.bitcoindevkit.Transaction` |

- Pravidlo zadání zakazuje měnit existující testy „jen aby prošly“. Tohle by testy nijak neměnilo, ale pořád jde o zásah do testů.
- `PrefsCharacterizationTest` se nedotýká.

## NEMAZAT (a proč)
| Co | Kde | Důvod |
|---|---|---|
| `extraNames()`, `signKeyLevel()` | SecureStore.kt:53, :337 | Nikdo je nevolá, ale `SecureStore.kt` je **zakázaná zóna**. Zapsáno do nálezů jako bod 6. |
| `matchesSeed`, `injectUnconfirmed` | WalletCore.kt | Používají je jen testy (kontrola slov, testy odeslání a RBF). Navíc zakázaná zóna. |
| `previewLnBackedUp`, `previewWallets` | WalletViewModel.kt | Používají je jen testy snímků obrazovek (`internal`, záměrně). |
| `Bip39Words.SHA256` | BackupCheck.kt | Test jím ověřuje, že se seznam 2048 slov nezměnil. |
| `Settings.LANG`, `Settings.MINERS` | Settings.kt | Popis klíčů souboru `settings` (hlídá je SettingsKeysTest). Zapisují je `Lang.kt` a `Miners.kt`, které fáze 3 nepřepojovala. |
| `HayekWidgetReceiver`, `provideGlance`, `onAction`, `onReceive`, `sizeMode` | HayekWidget.kt, MainActivity.kt | Volá je Android (widget, přijímač z manifestu). |
| `@Suppress("UNUSED_VARIABLE") val … = vm.…Version` (13×) | obrazovky | Záměrné čtení stavu, aby se obrazovka po změně překreslila. |
| `targetCellWidth/Height` | res/xml/hayek_widget_info.xml | Lint je hlásí jako nevyužité pod Androidem 12, ale od Androidu 12 (API 31) se používají. |
| složka `mipmap-anydpi-v26` | res | Lint radí sloučit ji s `mipmap-anydpi`. Není to mrtvý kód a týká se to ikony aplikace, proto nechávám beze změny. |
