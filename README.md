# Hayek Wallet

[![Tests](https://github.com/milahajek/Hayek.wallet/actions/workflows/testy.yml/badge.svg)](https://github.com/milahajek/Hayek.wallet/actions/workflows/testy.yml)

**A Bitcoin wallet for Android that talks only to your own node and creates keys from dice rolls.**

🌐 **Official website:** [hayekwallet.org](https://hayekwallet.org) · 🇨🇿 [Česky](README.cs.md)

> ⚠️ **Experimental, unaudited software.** Use with small amounts only. Provided "as is", without any warranty (see `LICENSE`). The app is available in English, German, Spanish, Portuguese, Italian, Polish, French and Czech (the translations are not yet checked by native speakers).

## Features

- **Seed from dice rolls** – 24-word BIP39 mnemonic from 99+ rolls of a six-sided die. Entropy = SHA-256 of the roll string (characters `1`–`6`), the same method as Coldcard and SeedSigner, so the result can be verified independently. There is no other way to create a new wallet in the app.
- **Your node only** – connects exclusively to your own Electrum server (Fulcrum / ElectRS). No default server. The app checks that the server is Bitcoin mainnet and **pins its certificate** (remembers the fingerprint on first connection and rejects any other certificate).
- **Standard addresses** BIP84 (native SegWit, `bc1q…`) – restore the wallet in any common wallet (Sparrow, BlueWallet…).
- **Coin control** – pick the coins (UTXOs) to spend and freeze coins permanently. Every coin can carry a No-KYC / KYC label.
- **Watch-only mode** – import zpub/ypub/xpub or a descriptor, no private keys on the phone; export of the public descriptor.
- **Lightning** – payments and invoices through your own LND node.
- **Security** – seed encrypted with a key in the Android Keystore, fingerprint/PIN unlock, **sending, showing the words and deleting the wallet require a fingerprint**, auto-lock in the background and after 5 minutes of inactivity, screenshots blocked, the app's own keyboard for the words (the phone's keyboard never sees them), backup check.
- **No node of your own?** In Settings you can deliberately choose a public Electrum server (list taken from Sparrow). The app warns first that the operator will see your addresses, balance and IP address. Public servers are validated against certificate authorities.
- Transaction links open in **your own Mempool** (can be turned off).
- Dark / light theme. Languages: English, Czech, German (since 1.31.0), Spanish and Portuguese (since 1.32.0), Italian, Polish and French (since 1.33.0); translations not yet reviewed by native speakers.

No analytics, ads or telemetry. The app talks only to the server you configure.

## Known limitations

- **The recovery words are sealed with a key in the phone's chip** and decrypted only for the moment of signing or showing them (since 1.22.0; the app offers this protection after unlock, until then the words stay in memory while unlocked, as before). The chip key accepts the fingerprint or the phone PIN – the "fingerprint only" rule and the word check after a fingerprint change are still enforced by the app, so that adding a fingerprint can't lock the wallet forever. The access key to the Lightning node stays in memory after unlock.
- **The wallet verifies confirmed payments itself** (since 1.23.0): the block with the payment must link to checkpoints built into the app, and newer blocks must carry proof-of-work at a difficulty the app recalculates itself. A server therefore can't show a "confirmed" payment in a block that doesn't exist. The server is still trusted for unconfirmed payments, fee estimates and background notifications; a server can also hide a payment. So: your own node over `ssl://`.
- **Unencrypted `tcp://`** is allowed only for home-network addresses (192.168…, 10…, 172.16–31…, 100.64–127… for VPNs like Tailscale) and names `.local`, `.lan`, `.home.arpa`, `.onion`. On someone else's Wi-Fi, though, anyone can have the same address or name: they would see your wallet addresses and could show fake unconfirmed payments. The app has no built-in Tor; `.onion` works only with Tor on the phone (e.g. Orbot as a VPN). Use `ssl://` wherever possible.
- **Sending is confirmed only by the server.** When the wallet shows "Sent", it means the server accepted the transaction. A malicious server could accept it and never relay it – the recipient gets nothing even though the wallet shows the payment. No money is lost (the transaction can be broadcast elsewhere), but for an important payment check the TXID in an independent explorer. With your own node this risk goes away.
- **Public servers and TLS:** the BDK version used (3.1.1) also trusts a few certificates with leaked keys for public servers (RUSTSEC-2026-0381/0382). Only a network attacker holding such a key could abuse it, and they still can't fake confirmed payments. Your own node with a pinned certificate is not affected. The fix comes with the move to BDK 3.2.0, once its test library is available too.
- **Lightning:** the in-app guide creates a restricted access key (payments and invoices only), but the app can't verify the key's scope and will also accept a full (admin) key. The key has no daily limit; the only limit is per payment in the app.
- **Watch-only wallet:** on import, the key type and descriptor checksum are not strictly verified. After import, always compare the first address with your Coldcard.
- **The local helper for certificate checking** (runs only on the phone at 127.0.0.1) does not verify which app connects to it.
- **Records stored the old way** (public keys, watch-only wallets, Lightning access key) are encrypted with the phone's key but not bound to a specific wallet. Swapping them requires full access to the phone (root).
- **Fingerprint-change detection** may fail to turn on with some phones. The app then shows it on the main screen; in that case anyone who knows the phone PIN can add their own fingerprint.
- Release builds are not shrunk or obfuscated (R8). All 500+ tests (see [Tests](#tests)) run automatically on GitHub after every change, and the author also runs them before each release. Some of them were created by deliberately switching off security checks in the code and looking for switches the tests didn't catch (mutation testing).
- Experimental software without a professional audit. The reviews the code went through are listed in [Code reviews](#code-reviews).

## Code reviews

The wallet **has not had a professional human audit**. All the reviews below were done with AI or automated tools, and none of them is a certification or a guarantee of security. They are listed so you can see what was examined and what was fixed.

| When | Review | Result |
|---|---|---|
| Nov–Dec 2026 | Reports from the community (e.g. a bug in RBF fee bumping) | fixed in 1.20.1 and 1.20.2 |
| Dec 2026 | Independent code analysis by a community member, according to him made with **Claude Mythos 5.2** | no critical findings; fixed in 1.21.0–1.23.0 |
| Dec 2026 | Three-part audit in **Claude Code** with **Trail of Bits** skills and the **OWASP MASVS** methodology (architecture and threat model, attempts to bypass fixes, libraries, secrets in memory, concurrency, test quality) | no critical or high findings; fixed in 1.26.1–1.27.2, 49 tests created from the audit's suggestions |
| Dec 2026 | Two focused reviews in **Claude Code** (clipboard wiping, manual coin selection) | fixed in 1.29.4 and 1.29.14 |
| Dec 2026 | Independent review by another vendor's model: **OpenAI Codex (GPT-6.2 Astra)** – seed, payments, server data, lock | one high, two medium and three low findings; fixed in 1.30.1 (fixes re-checked in Claude Code), 8 tests for the fixes |
| Dec 2026 | Evidence-based review in **Claude Code**: every suspicion gets a test that either demonstrates the bug or shows the code holds; for the first time with a model of the key storage (chip + disk) running the real seed-storage code, including crashes and faults | one medium and several low findings; fixed in 1.30.6–1.30.11 (fixes passed three verification rounds), 67 new tests |
| Dec 2026 | Tests in **Claude Code** against official vectors (BIP39, BIP84, BIP21, Bitcoin Core `key_io`, BIP173/BIP350), fuzzing of the QR/BIP21 parser and amount fields (Jazzer), manual mutation testing of the fixes | six findings (incomplete address check from QR and address book, payments to unsupported segwit addresses, silently truncated or filtered numbers in a field, strict amount in BIP21, split emoji); fixed in 1.30.13, 100+ new tests |
| Dec 2026 | Static analysis of the released APK 1.30.13 with **MobSF 4.6.9** (manifest, permissions, code, native libraries, trackers) | no serious findings, 0 of 432 trackers, score 64/100; the warnings concerned AndroidX library components protected by system permissions; three points (exported widget receiver, logging, constants and IP addresses in code) checked in the source with no findings |
| ongoing | Reviews and fixes during development (Claude Fable 5.2, Claude Opus 5.5) | – |

What remains open is described above in Known limitations. Please report security bugs privately (see [`SECURITY.md`](SECURITY.md)) – there is a [bug bounty](SECURITY.md#bug-bounty).

## Tests

Run `./gradlew test`. It runs all unit tests (debug and release) and a short fuzz run on stored inputs. GitHub Actions runs the debug unit tests (`./gradlew testDebugUnitTest`) automatically after every push.

- **Seed and addresses:** official BIP39 vectors ([trezor/python-mnemonic](https://github.com/trezor/python-mnemonic/blob/master/vectors.json), all 24) and BIP84 ([bitcoin/bips](https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki)), dice rolls all the way to addresses. Each vector has its source in a comment.
- **Addresses:** Bitcoin Core vectors (`key_io_valid.json`, `key_io_invalid.json`), BIP173 and BIP350 – valid, other networks, invalid, unsupported segwit versions; QR, paste and address book must decide the same way as payment preparation.
- **BIP21, amounts, fees and balance:** examples from the spec, BTC ↔ sat conversions, fee = rate × size, "send all" exact to the last satoshi.
- **Fuzzing** ([Jazzer](https://github.com/CodeIntelligenceTesting/jazzer)) of the QR/BIP21 parser and amount fields. Longer fuzzing of one target:
  `JAZZER_FUZZ=1 ./gradlew fuzzTest --tests 'io.github.milahajek.hayek.Bip21FuzzTest.qrArbitrary'`

Independent check of the seed derivation without BDK or app code, using only the Python standard library (first verified against the official vectors, then computes the values used in the tests):

```bash
curl -sSfLo /tmp/vectors.json https://raw.githubusercontent.com/trezor/python-mnemonic/master/vectors.json
python3 -I tools/overeni_seedu.py /tmp/vectors.json
python3 -I tools/overeni_seedu.py /tmp/vectors.json - 3521661452...   # your own rolls
```

## Tests against a malicious server

The tests include a fake Electrum server (`FakeElectrum`) running against the real BDK library. The `ServerAttackTest` tests play the attacker: an invented confirmed payment in blocks without work, one chain for the wallet and another for verification, a fake proof in a real block, withheld headers, nonsense heights, excessive fees, injected unconfirmed payments, deceptive text in server errors and response flooding. Run with `./gradlew testDebugUnitTest`.

## Architecture

Diagrams of components, trust boundaries, app states and the payment flow, together with the rules the code should follow and an honest list of where it doesn't yet: [`docs/ARCHITEKTURA.md`](docs/ARCHITEKTURA.md) (in Czech).

## How to help with testing

The wallet is developed by one person with AI help, and every real-use experience helps more than another code read.

**Rules**
- Small amounts only, that you can afford to lose.
- Write the words on paper and verify the backup right away (the app asks). Don't photograph, copy or type the words anywhere.
- If something looks wrong (balance doesn't match, coins can't be spent), **don't delete the app or its data**. The money is on the blockchain; write first.
- If you can, use your own node over `ssl://`.

**Worth trying**
1. Create a wallet with dice, write down the words and restore them on another phone or in another wallet (Sparrow, Electrum) – do the addresses match?
2. Receive and send a small payment; check the TXID in an independent explorer.
3. Send two payments in a row with a low fee and try to bump the first one (should be refused), then the second.
4. Coldcard: watch-only wallet, signing over NFC and via file; compare the first address with the Coldcard.
5. Multiple wallets: switch between them while loading and sending.
6. Rotate the phone or turn off the screen in the middle of an action (unlock, send, label backup).
7. Add or remove a fingerprint on the phone – does the wallet ask for a word check?
8. Miners (Bitaxe, NerdAxe, Avalon), also over a VPN home.

**Where to report**
- Ordinary bugs and ideas: [Issues](https://github.com/milahajek/Hayek.wallet/issues) (English or Czech). Include the app version, phone maker and Android version, server type (own / public) and exactly what you did. Screenshots welcome – never of screens with the words.
- **Security bugs please not in public**, but privately via [Report a vulnerability](https://github.com/milahajek/Hayek.wallet/security/advisories/new) (see [`SECURITY.md`](SECURITY.md)).

## Installation and updates

Download the APK from [Releases](https://github.com/milahajek/Hayek.wallet/releases/latest), or add the repository to [Obtainium](https://github.com/ImranR98/Obtainium) to get updates automatically (instructions on [hayekwallet.org](https://hayekwallet.org)). The wallet is also on [Zapstore](https://zapstore.dev/apps/io.github.milahajek.hayek). These two, the author's GitHub and Zapstore, are the only official sources.

## Requirements

- Android 11 or newer, with a screen lock set (PIN / fingerprint).
- Ideally your own Bitcoin node with an Electrum server (e.g. RaspiBlitz, Umbrel, Start9 with Fulcrum or ElectRS) reachable from the phone (home network or VPN). Otherwise a public server – with less privacy.

## Build

```bash
./gradlew clean assembleRelease
```

Without the signing key this produces an unsigned APK in `app/build/outputs/apk/release/`.
For a signed build put `release.jks` in the project root and set the `KS_PASS` variable.

You need **JDK 21** and the Android SDK (platform 36). Tests (`./gradlew testDebugUnitTest`) also need glibc 2.38 or newer (BDK native library; e.g. Ubuntu 24.04).
Dependencies and Gradle are verified by SHA-256 checksums during the build (`gradle/verification-metadata.xml`, `distributionSha256Sum`).

## Verify the APK

GitHub releases are signed with a certificate with this SHA-256 fingerprint:

```
88d92fb9ac3ff8a16eda5d570bf67f8ef88c7a97c2b7b26795c1fe97b9090c5d
```

Before installing, verify the signature with `apksigner` from the Android SDK (build-tools):

```bash
apksigner verify -v --print-certs Hayek_Wallet_X.Y.Z.apk
```

The output must start with "Verifies" and contain the line `Signer #1 certificate SHA-256 digest: 88d92fb9ac3ff8a16eda5d570bf67f8ef88c7a97c2b7b26795c1fe97b9090c5d`. A different fingerprint means the APK was not signed by the author – don't install it. Android installs updates only with the same signature anyway; verification matters most for the first install.

## Reproducible build

Releases after 1.31.1 are built from a clean checkout (`./gradlew clean assembleRelease`), so anyone can rebuild the APK from the tagged source and get the same file. Only the signature differs. Two clean builds in different folders give a byte-identical APK.

```bash
git clone https://github.com/milahajek/Hayek.wallet && cd Hayek.wallet
git checkout vX.Y.Z
./gradlew clean assembleRelease
```

Same toolchain as above: JDK 21, Android SDK platform 36, Gradle from the wrapper. Then compare your unsigned build with the release APK, ignoring the signature, e.g. with [apksigcopier](https://github.com/obfusk/apksigcopier) (used by F-Droid):

```bash
apksigcopier compare Hayek_Wallet_X.Y.Z.apk --unsigned app/build/outputs/apk/release/app-release-unsigned.apk && echo identical
```

The SHA-256 of every release APK is listed in its release notes.

## Verify the dice method

You can verify the words from your rolls independently, e.g. in Python (offline!):

```python
import hashlib
from mnemonic import Mnemonic          # pip install mnemonic
rolls = "3521661452..."                 # your rolls (min. 99)
print(Mnemonic("english").to_mnemonic(hashlib.sha256(rolls.encode()).digest()))
```

## Support development

If Hayek Wallet is useful to you, you can donate in bitcoin (the address is also in the app under Settings):

`bc1qwnqafccacrx0cnfuqdr5sr0scjzeacpw8srt8a`

## License

GNU General Public License v3.0 or later – see [`LICENSE`](LICENSE). Third-party licenses in [`NOTICE.md`](NOTICE.md).
