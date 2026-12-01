# Hayek Wallet

**Bitcoinová peněženka pro Android, která se připojuje jen k vašemu vlastnímu uzlu a klíče vytváří z hodů kostkou.**
*A Bitcoin wallet for Android that talks only to your own node and creates keys from dice rolls.* ([English below](#english))

> ⚠️ **Experimentální software bez auditu.** Používejte jen na malé částky. Software je poskytován „tak, jak je“, bez jakékoli záruky (viz `LICENSE`).

## Co umí

- **Obnovovací fráze z hodů kostkou** – 24 slov (BIP39) z 99+ hodů šestistěnnou kostkou. Entropie = SHA-256 z textu hodů (znaky `1`–`6`), stejná metoda jako Coldcard a SeedSigner, takže výsledek lze nezávisle ověřit. Jiný způsob vytvoření nové peněženky aplikace nemá.
- **Jen váš uzel** – připojení výhradně k vašemu Electrum serveru (Fulcrum / ElectRS). Žádný výchozí server. Aplikace ověřuje, že server je Bitcoin mainnet, a **připíná jeho certifikát** (při prvním spojení si zapamatuje otisk a jiný certifikát odmítne).
- **Standardní adresy** BIP84 (Native SegWit, `bc1q…`) – peněženku obnovíte v jakékoli běžné peněžence (Sparrow, BlueWallet…).
- **Coin control** – ruční výběr mincí (UTXO) k utracení a jejich trvalé zmrazení.
- **Sledovací režim** (watch-only) – import zpub/ypub/xpub nebo deskriptoru, bez soukromých klíčů v telefonu; export veřejného deskriptoru.
- **Zabezpečení** – fráze zašifrovaná klíčem v Android Keystore, odemykání otiskem/PINem, **odeslání platby, zobrazení slov a smazání jen otiskem prstu**, automatické zamčení na pozadí i po 5 minutách nečinnosti, zákaz snímků obrazovky, anonymní klávesnice pro slova, kontrola zálohy.
- **Bez vlastního uzlu?** V Nastavení lze vědomě zvolit veřejný Electrum server (seznam převzatý z peněženky Sparrow). Aplikace předem upozorní, že provozovatel uvidí adresy, zůstatek a IP adresu. U veřejných serverů se certifikát ověřuje certifikační autoritou.
- Odkazy na transakce vedou do **vašeho vlastního Mempoolu** (lze vypnout).
- Tmavý / světlý vzhled.

Aplikace nemá žádnou analytiku, reklamy ani telemetrii a komunikuje jen se serverem, který si sami zadáte.

## Známá omezení

- **Slova jsou po odemčení v paměti telefonu**, dokud se peněženka nezamkne (30 s na pozadí, zhasnutí displeje, 5 minut nečinnosti). Pravidlo „odeslání jen otiskem“ vynucuje aplikace, ne bezpečnostní čip – kdo by ovládl telefon (root, exploit), po odemčení PINem se ke slovům dostane. Přestavba na klíč vázaný na otisk je v plánu.
- **Stavu blockchainu peněženka věří serveru** (Electrum protokol, bez ověřování proof-of-work). Vlastnímu uzlu přes `ssl://` s potvrzeným certifikátem se věří záměrně; cizí server může ukázat platbu, která neexistuje. Velké příchozí platby proto ověřujte na vlastním uzlu.
- Experimentální software bez profesionálního auditu. Nezávislá analýza (prosinec 2026) nenašla kritickou ani vysokou chybu; její nálezy střední a nízké závažnosti řeší verze 1.21.0 a další.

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

> ⚠️ **Experimental, unaudited software.** Use with small amounts only. Provided "as is", without any warranty (see `LICENSE`). The app is available in English and Czech.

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

**Known limitations:** after unlocking, the recovery words stay in the phone's memory until the wallet locks (30 s in background, screen off, 5 min idle); "send only with fingerprint" is enforced by the app, not by hardware. The wallet trusts its Electrum server about chain state (no proof-of-work verification) – use your own node over `ssl://` for anything that matters.

**Donate (Bitcoin):** `bc1qwnqafccacrx0cnfuqdr5sr0scjzeacpw8srt8a`

**License:** GPL-3.0-or-later. Third-party licenses in [`NOTICE.md`](NOTICE.md).
