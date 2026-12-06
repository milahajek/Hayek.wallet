# Hayek Wallet

[![Testy](https://github.com/milahajek/Hayek.wallet/actions/workflows/testy.yml/badge.svg)](https://github.com/milahajek/Hayek.wallet/actions/workflows/testy.yml)

**Bitcoinová peněženka pro Android, která se připojuje jen k vašemu vlastnímu uzlu a klíče vytváří z hodů kostkou.**
*A Bitcoin wallet for Android that talks only to your own node and creates keys from dice rolls.* ([English below](#english))

🌐 **Oficiální web / Official website:** [hayekwallet.org](https://hayekwallet.org)

> ⚠️ **Experimentální software bez auditu.** Používejte jen na malé částky. Software je poskytován „tak, jak je“, bez jakékoli záruky (viz `LICENSE`).

## Co umí

- **Obnovovací fráze z hodů kostkou** – 24 slov (BIP39) z 99+ hodů šestistěnnou kostkou. Entropie = SHA-256 z textu hodů (znaky `1`–`6`), stejná metoda jako Coldcard a SeedSigner, takže výsledek lze nezávisle ověřit. Jiný způsob vytvoření nové peněženky aplikace nemá.
- **Jen váš uzel** – připojení výhradně k vašemu Electrum serveru (Fulcrum / ElectRS). Žádný výchozí server. Aplikace ověřuje, že server je Bitcoin mainnet, a **připíná jeho certifikát** (při prvním spojení si zapamatuje otisk a jiný certifikát odmítne).
- **Standardní adresy** BIP84 (Native SegWit, `bc1q…`) – peněženku obnovíte v jakékoli běžné peněžence (Sparrow, BlueWallet…).
- **Coin control** – ruční výběr mincí (UTXO) k utracení a jejich trvalé zmrazení.
- **Sledovací režim** (watch-only) – import zpub/ypub/xpub nebo deskriptoru, bez soukromých klíčů v telefonu; export veřejného deskriptoru.
- **Zabezpečení** – fráze zašifrovaná klíčem v Android Keystore, odemykání otiskem/PINem, **odeslání platby, zobrazení slov a smazání jen otiskem prstu**, automatické zamčení na pozadí i po 5 minutách nečinnosti, zákaz snímků obrazovky, vlastní klávesnice aplikace pro slova (klávesnice telefonu je neuvidí), kontrola zálohy.
- **Bez vlastního uzlu?** V Nastavení lze vědomě zvolit veřejný Electrum server (seznam převzatý z peněženky Sparrow). Aplikace předem upozorní, že provozovatel uvidí adresy, zůstatek a IP adresu. U veřejných serverů se certifikát ověřuje certifikační autoritou.
- Odkazy na transakce vedou do **vašeho vlastního Mempoolu** (lze vypnout).
- Tmavý / světlý vzhled.

Aplikace nemá žádnou analytiku, reklamy ani telemetrii a komunikuje jen se serverem, který si sami zadáte.

## Známá omezení

- **Slova jsou zamčená klíčem v čipu telefonu** a rozšifrují se jen na okamžik podpisu nebo zobrazení (od verze 1.22.0; ochranu aplikace nabídne po odemčení, do té doby jsou slova po odemčení v paměti jako dřív). Klíč v čipu přijme otisk i PIN telefonu – pravidlo „jen otiskem“ a kontrolu slov po změně otisků dál vynucuje aplikace, aby přidání otisku nezamklo peněženku navždy. Přístupový klíč k Lightning uzlu zůstává po odemčení v paměti.
- **Potvrzené platby si peněženka ověřuje sama** (od verze 1.23.0): blok s platbou musí navazovat na kontrolní body zabudované v aplikaci a novější bloky musí mít odvedenou práci (proof-of-work) na obtížnosti, kterou si aplikace sama přepočítává. Server tak nemůže ukázat „potvrzenou“ platbu v bloku, který neexistuje. Dál serveru věří u nepotvrzených plateb, odhadu poplatků a v upozorněních na pozadí; server také může platbu zatajit. Proto: vlastní uzel přes `ssl://`.
- **Nešifrované `tcp://`** jde zadat jen pro adresy domácí sítě (192.168…, 10…, 172.16–31…, 100.64–127… kvůli VPN typu Tailscale) a jména `.local`, `.lan`, `.home.arpa`, `.onion`. Na cizí Wi-Fi ale může stejnou adresu nebo jméno mít kdokoli: uvidí pak adresy peněženky a může ukazovat falešné nepotvrzené platby. Aplikace neobsahuje Tor; `.onion` funguje jen s Torem v telefonu (např. Orbot jako VPN). Kde to jde, použijte `ssl://`.
- **Odeslání potvrzuje jen server.** Když peněženka ukáže „Odesláno“, znamená to, že server transakci přijal. Zlý server ji může přijmout a nikam nepředat – příjemce pak nic nedostane, i když peněženka platbu ukazuje. Peníze se tím neztratí (transakci jde odeslat jinudy), ale u důležité platby si TXID ověřte v nezávislém průzkumníku. S vlastním uzlem tohle riziko odpadá.
- **Veřejné servery a TLS:** použitá verze knihovny BDK (3.1.1) důvěřuje u veřejných serverů i několika certifikátům, jejichž klíče unikly (RUSTSEC-2026-0381/0382). Zneužít to může jen útočník v síti, který takový klíč má; potvrzené platby mu podvrhnout nejdou. Vlastního uzlu s potvrzeným certifikátem se to netýká. Oprava přijde s přechodem na BDK 3.2.0, jakmile pro ni bude i testovací knihovna.
- **Lightning:** návod v aplikaci vytváří omezený přístupový klíč (jen platby a faktury), ale aplikace rozsah klíče neumí ověřit a přijme i plný (admin) klíč. Klíč nemá denní limit; limit je jen na jednu platbu v aplikaci.
- **Sledovací peněženka:** při importu veřejného klíče se přísně neověřuje jeho typ ani kontrolní součet deskriptoru. Po importu si vždy porovnejte první adresu s Coldcardem.
- **Místní prostředník pro ověření certifikátu** (běží jen v telefonu na 127.0.0.1) neověřuje, která aplikace se k němu připojuje.
- **Záznamy uložené postaru** (veřejné klíče, sledovací peněženky, přístupový klíč k Lightningu) jsou šifrované klíčem telefonu, ale nejsou svázané s konkrétní peněženkou. Zaměnit je může jen někdo s úplným přístupem k telefonu (root).
- **Hlídání změny otisků** se na některých telefonech nemusí podařit zapnout. Aplikace to pak hlásí na hlavní obrazovce; kdo zná PIN telefonu, si v takovém případě může přidat vlastní otisk.
- Vydání není zmenšené ani zamlžené (R8). Automatické testy na GitHubu zatím neběží – testy (aktuálně přes 500, viz [Testy](#testy)) pouští autor ručně před každým vydáním. Část z nich vznikla tak, že se bezpečnostní kontroly v kódu schválně vypínaly a hledalo se, které vypnutí testy nepoznají.
- Experimentální software bez profesionálního auditu. Jaké kontroly kód prošel, je v oddílu [Kontroly kódu](#kontroly-kódu).

## Kontroly kódu

Peněženka **neprošla profesionálním lidským auditem**. Všechny kontroly níže proběhly pomocí AI nebo automatických nástrojů a žádná z nich není certifikát ani záruka bezpečnosti. Uvádím je, aby bylo vidět, co se zkoumalo a co se opravilo.

| Kdy | Kontrola | Výsledek |
|---|---|---|
| listopad–prosinec 2026 | Hlášení od lidí z komunity (např. chyba v navyšování poplatku RBF) | opraveno ve verzích 1.20.1 a 1.20.2 |
| prosinec 2026 | Nezávislá analýza kódu od člověka z komunity, podle něj provedená modelem **Claude Mythos 5.2** | žádný kritický nález; nálezy opraveny ve verzích 1.21.0–1.23.0 |
| prosinec 2026 | Audit ve třech částech v **Claude Code** s doplňky **Trail of Bits** a metodikou **OWASP MASVS** (architektura a model hrozeb, pokusy obejít opravy, knihovny, tajemství v paměti, souběh, kvalita testů) | žádný kritický ani vysoký nález; nálezy opraveny ve verzích 1.26.1–1.27.2, z návrhů auditu vzniklo 49 testů |
| prosinec 2026 | Dvě dílčí kontroly v **Claude Code** (mazání schránky, ruční výběr mincí) | nálezy opraveny ve verzích 1.29.4 a 1.29.14 |
| prosinec 2026 | Nezávislá kontrola modelem jiného výrobce: **OpenAI Codex (GPT-6.2 Astra)** – seed, platby, data ze serveru, zámek | jeden vysoký, dva střední a tři nízké nálezy; opraveno ve verzi 1.30.1 (opravy ještě jednou prověřil Claude Code), k opravám 8 testů |
| prosinec 2026 | Kontrola s důkazy v **Claude Code**: ke každému podezření test, který chybu předvede, nebo ukáže, že kód drží; poprvé s modelem úložiště klíčů (čip + disk), nad kterým běží skutečný kód ukládání slov včetně pádů a poruch | jeden střední a několik nízkých nálezů; opraveno ve verzích 1.30.6–1.30.11 (opravy prošly třemi ověřovacími kontrolami), 67 nových testů |
| prosinec 2026 | Testy v **Claude Code** podle oficiálních vektorů (BIP39, BIP84, BIP21, Bitcoin Core `key_io`, BIP173/BIP350), fuzzing parseru QR/BIP21 a polí s částkou (Jazzer) a ruční mutační testování oprav | šest nálezů (neúplná kontrola adresy z QR a adresáře, platba na nepodporované segwit adresy, potichu zkrácené nebo přefiltrované číslo v poli, přísná částka v BIP21, rozpůlené emoji); opraveno ve verzi 1.30.13, přes 100 nových testů |
| prosinec 2026 | Statický rozbor vydaného APK 1.30.13 nástrojem **MobSF 4.6.9** (manifest, oprávnění, kód, nativní knihovny, trackery) | žádný závažný nález, 0 trackerů ze 432, skóre 64/100; varování se týkala součástí knihoven AndroidX chráněných systémovými oprávněními; tři body (exportovaný přijímač widgetu, logování, konstanty a IP adresy v kódu) ověřeny ve zdrojovém kódu bez nálezu |
| průběžně | Kontroly a opravy při vývoji (Claude Fable 5.2, Claude Opus 5.5) | – |

Co zůstává otevřené, je popsané výše v oddílu Známá omezení. Bezpečnostní chybu prosím hlaste soukromě (viz `SECURITY.md`).

## Testy

Testy se spouštějí příkazem `./gradlew test`. Běží všechny jednotkové testy (debug i release) a krátce i fuzz testy na uložených vstupech.

- **Seed a adresy:** oficiální vektory BIP39 ([trezor/python-mnemonic](https://github.com/trezor/python-mnemonic/blob/master/vectors.json), všech 24) a BIP84 ([bitcoin/bips](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki)), hody kostkou až po adresy. U každého vektoru je v komentáři zdroj.
- **Adresy:** vektory Bitcoin Core (`key_io_valid.json`, `key_io_invalid.json`), BIP173 a BIP350 – platné, jiné sítě, neplatné, nepodporované segwit verze; QR, vložení i adresář musí rozhodnout stejně jako příprava platby.
- **BIP21, částky, poplatek a zůstatek:** příklady ze specifikace, převody BTC ↔ sat, poplatek = sazba × velikost, „poslat vše“ přesně do posledního satoshi.
- **Fuzzing** ([Jazzer](https://github.com/CodeIntelligenceTesting/jazzer)) parseru QR/BIP21 a polí s částkou. Delší fuzzování jednoho cíle:
  `JAZZER_FUZZ=1 ./gradlew fuzzTest --tests 'io.github.milahajek.hayek.Bip21FuzzTest.qrArbitrary'`

Nezávislá kontrola seedu bez BDK i bez kódu aplikace, jen standardní knihovnou Pythonu (nejdřív se ověří proti oficiálním vektorům, pak spočítá hodnoty použité v testech):

```bash
curl -sSfLo /tmp/vectors.json https://raw.githubusercontent.com/trezor/python-mnemonic/master/vectors.json
python3 -I tools/overeni_seedu.py /tmp/vectors.json
python3 -I tools/overeni_seedu.py /tmp/vectors.json - 3521661452...   # vlastní hody
```

## Testy proti zlému serveru

Součástí testů je falešný Electrum server (`FakeElectrum`), proti kterému běží skutečná knihovna BDK. Testy `ServerAttackTest` hrají útočníka: vymyšlená potvrzená platba v blocích bez práce, jiný řetěz pro peněženku a jiný pro ověřování, falešný důkaz ve skutečném bloku, zadržené hlavičky, nesmyslné výšky, přemrštěné poplatky, podstrčené nepotvrzené platby, podvodné texty v chybách serveru a zahlcení odpověďmi. Spouští se příkazem `./gradlew testDebugUnitTest`; autor je pouští ručně před každým vydáním (sestavení vydání je samo nespouští).

## Architektura

Nákresy součástí, hranic důvěry, stavů aplikace a průběhu platby, spolu s pravidly, kterých se má kód držet, a s poctivým seznamem míst, kde se jich zatím nedrží: [`docs/ARCHITEKTURA.md`](docs/ARCHITEKTURA.md).

## Jak pomoct s testováním

Peněženku vyvíjí jeden člověk s pomocí AI a každá zkušenost z běžného používání pomůže víc než další čtení kódu.

**Pravidla**
- Jen malé částky, jejichž ztrátu unesete.
- Slova si zapište na papír a zálohu hned ověřte (aplikace se zeptá). Slova nefoťte, nekopírujte a nikam je nepište.
- Když se něco zdá divné (zůstatek nesedí, mince nejdou utratit), **nemažte aplikaci ani její data**. Peníze jsou na blockchainu; nejdřív napište.
- Pokud můžete, používejte vlastní uzel přes `ssl://`.

**Co stojí za vyzkoušení**
1. Založit peněženku kostkami, zapsat slova a obnovit ji ze slov na jiném telefonu nebo v jiné peněžence (Sparrow, Electrum) – sedí adresy?
2. Přijmout a odeslat malou platbu; TXID zkontrolovat v nezávislém průzkumníku.
3. Poslat dvě platby za sebou s nízkým poplatkem a zkusit urychlit první (má odmítnout) a pak druhou.
4. Coldcard: sledovací peněženka, podpis přes NFC i soubor; první adresu porovnat s Coldcardem.
5. Víc peněženek: přepínat mezi nimi během načítání a odesílání.
6. Otočit telefon nebo zhasnout displej uprostřed akce (odemykání, odesílání, záloha štítků).
7. Přidat nebo smazat otisk prstu v telefonu – vyžádá si peněženka kontrolu slov?
8. Těžaři (Bitaxe, NerdAxe, Avalon), i přes VPN domů.

**Kam hlásit**
- Běžné chyby a nápady: [Issues](https://github.com/milahajek/Hayek.wallet/issues). Uveďte verzi aplikace, výrobce telefonu a verzi Androidu, typ serveru (vlastní / veřejný) a co přesně jste udělali. Snímky obrazovky vítány – nikdy ne z obrazovek se slovy.
- **Bezpečnostní chyby prosím ne veřejně**, ale soukromě přes [nahlášení zranitelnosti](https://github.com/milahajek/Hayek.wallet/security/advisories/new) (viz `SECURITY.md`).

## Požadavky

- Android 11 nebo novější, nastavený zámek obrazovky (PIN / otisk).
- Ideálně vlastní Bitcoin uzel s Electrum serverem (např. RaspiBlitz, Umbrel, Start9 s Fulcrum nebo ElectRS) dostupný z telefonu (domácí síť nebo VPN). Jinak veřejný server – s nižším soukromím.

## Sestavení

```bash
./gradlew assembleRelease
```

Bez podpisového klíče vznikne nepodepsané APK v `app/build/outputs/apk/release/`.
Pro podepsané sestavení vložte `release.jks` do kořene projektu a nastavte proměnnou `KS_PASS`.

Potřebujete **JDK 21** a Android SDK (platforma 36). Testy (`./gradlew testDebugUnitTest`) potřebují navíc glibc 2.38 nebo novější (nativní knihovna BDK; např. Ubuntu 24.04).
Závislosti i Gradle se při sestavení ověřují kontrolními součty SHA-256 (`gradle/verification-metadata.xml`, `distributionSha256Sum`).

## Ověření APK

Vydání na GitHubu jsou podepsaná certifikátem s tímto otiskem SHA-256:

```
88d92fb9ac3ff8a16eda5d570bf67f8ef88c7a97c2b7b26795c1fe97b9090c5d
```

Před instalací si podpis ověřte nástrojem `apksigner` z Android SDK (build-tools):

```bash
apksigner verify -v --print-certs Hayek_Wallet_X.Y.Z.apk
```

Výstup musí začínat „Verifies“ a obsahovat řádek `Signer #1 certificate SHA-256 digest: 88d92fb9ac3ff8a16eda5d570bf67f8ef88c7a97c2b7b26795c1fe97b9090c5d`. Jiný otisk znamená, že APK nepodepsal autor – neinstalujte ho. Aktualizaci Android stejně nainstaluje jen se stejným podpisem; ověření je důležité hlavně u první instalace.

## Ověření metody kostek

Slova z hodů si můžete ověřit nezávisle, např. v Pythonu (offline!):

```python
import hashlib
from mnemonic import Mnemonic          # pip install mnemonic
rolls = "3521661452..."                 # vaše hody (min. 99)
print(Mnemonic("english").to_mnemonic(hashlib.sha256(rolls.encode()).digest()))
```

## Podpořit vývoj

Pokud je vám Hayek Wallet užitečná, můžete přispět v bitcoinech (adresa je i v aplikaci v Nastavení):

`bc1qwnqafccacrx0cnfuqdr5sr0scjzeacpw8srt8a`

## Licence

GNU General Public License v3.0 nebo novější – viz [`LICENSE`](LICENSE). Licence knihoven viz [`NOTICE.md`](NOTICE.md).

---

## English

> **Want to help test?** Use small amounts only, write the seed words on paper, and never delete the app when something looks wrong – write first. Ordinary bugs go to [Issues](https://github.com/milahajek/Hayek.wallet/issues); security issues please report privately via [Report a vulnerability](https://github.com/milahajek/Hayek.wallet/security/advisories/new) (see `SECURITY.md`).

> ⚠️ **Experimental, unaudited software.** Use with small amounts only. Provided "as is", without any warranty (see `LICENSE`). The app is available in English and Czech.

**Code reviews.** No professional human audit. The code went through AI-assisted reviews and automated tools only: community reports (e.g. an RBF bug, fixed in 1.20.1), an independent analysis by a community member, according to him made with **Claude Mythos 5.2** (no critical findings; fixed in 1.21.0–1.23.0), a three-part audit in **Claude Code** with **Trail of Bits** skills and **OWASP MASVS** (no critical or high findings; fixed in 1.26.1–1.27.2, 49 new tests), and in December 2026 a static analysis of the released APK 1.30.13 with **MobSF 4.6.9** (manifest, permissions, code, native libraries, trackers): no serious findings, 0 of 432 trackers, score 64/100; the warnings concerned AndroidX library components protected by system permissions, and three points (the exported widget receiver, logging, constants and IP addresses in the code) were checked in the source code with no findings. None of this is a certification.

**Features**

- **Seed from dice rolls only** – 24-word BIP39 mnemonic from 99+ rolls of a six-sided die. Entropy = SHA-256 of the roll string (characters `1`–`6`), the same method as Coldcard and SeedSigner, so results can be verified independently.
- **Your node only** – connects exclusively to your own Electrum server (Fulcrum / ElectRS). No default server; verifies the server is Bitcoin mainnet and **pins its TLS certificate** on first use. Optionally, users without a node can deliberately choose a public server (list taken from Sparrow) after a clear privacy warning; public servers are validated against certificate authorities.
- Standard **BIP84** (native SegWit) – restore in any common wallet.
- **Coin control** – pick UTXOs to spend and freeze coins persistently.
- **Watch-only mode** – import zpub/ypub/xpub or a descriptor; export your public descriptor.
- **Security** – seed encrypted with an Android Keystore key, biometric/PIN unlock, **fingerprint-only** confirmation of payments, seed reveal and wallet deletion, auto-lock (background and 5 min idle), screenshots blocked, incognito keyboard for seed words, backup verification.
- Transaction links open in **your own Mempool** instance (optional).
- No analytics, ads or telemetry; talks only to the server you configure.

**Build:** `./gradlew assembleRelease` (unsigned without the author's keystore). Requires JDK 21 and Android SDK platform 36; tests also need glibc 2.38+. Dependencies and the Gradle distribution are verified by SHA-256.

**Verify the APK:** GitHub releases are signed with a certificate whose SHA-256 fingerprint is `88d92fb9ac3ff8a16eda5d570bf67f8ef88c7a97c2b7b26795c1fe97b9090c5d`. Before installing, run `apksigner verify -v --print-certs Hayek_Wallet_X.Y.Z.apk` (Android SDK build-tools): the output must start with "Verifies" and contain `Signer #1 certificate SHA-256 digest: 88d92fb9ac3ff8a16eda5d570bf67f8ef88c7a97c2b7b26795c1fe97b9090c5d`. A different fingerprint means the APK was not signed by the author – don't install it. Android only installs updates with the same signature, so this matters most for the first install.

**Tests:** `./gradlew test` runs all unit tests (500+) and the fuzz tests on stored inputs. Covered: official BIP39 ([trezor/python-mnemonic](https://github.com/trezor/python-mnemonic/blob/master/vectors.json)) and BIP84 vectors, dice rolls to addresses, Bitcoin Core / BIP173 / BIP350 address vectors, BIP21, amounts, fees and balance, and [Jazzer](https://github.com/CodeIntelligenceTesting/jazzer) fuzzing of the QR/BIP21 parser and amount fields (`JAZZER_FUZZ=1 ./gradlew fuzzTest --tests '…Bip21FuzzTest.qrArbitrary'`). An independent check of the seed derivation without BDK or app code, in plain Python: `python3 -I tools/overeni_seedu.py vectors.json [- <rolls>]`.

**Known limitations:** since 1.22.0 the recovery words are sealed with a key in the phone's chip and decrypted only for the moment of signing or showing them (offered after unlock; until accepted they stay in memory while unlocked, as before). The chip key accepts fingerprint or phone PIN; "fingerprint only" is still enforced by the app. Since 1.23.0 the wallet verifies confirmations itself (header chain linked to built-in checkpoints, proof-of-work and difficulty retargeting), so a server can't show a confirmed payment in a block that doesn't exist; it still trusts the server for unconfirmed payments, fee estimates and background notifications – use your own node over `ssl://` for anything that matters.

**Donate (Bitcoin):** `bc1qwnqafccacrx0cnfuqdr5sr0scjzeacpw8srt8a`

**License:** GPL-3.0-or-later. Third-party licenses in [`NOTICE.md`](NOTICE.md).
