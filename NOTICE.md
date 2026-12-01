# Licence použitých knihoven / Third-party licenses

Hayek Wallet je šířen pod licencí **GNU GPL verze 3 nebo novější** (viz `LICENSE`).
Hayek Wallet is distributed under the **GNU GPL version 3 or later** (see `LICENSE`).

Aplikace používá tyto otevřené knihovny / The app uses these open-source libraries:

| Knihovna / Library | Licence / License |
|---|---|
| [Bitcoin Dev Kit – bdk-android](https://github.com/bitcoindevkit/bdk-ffi) | MIT nebo/or Apache-2.0 |
| [JNA – Java Native Access](https://github.com/java-native-access/jna) | Apache-2.0 nebo/or LGPL-2.1 |
| [ZXing core](https://github.com/zxing/zxing) (QR kódy / QR codes) | Apache-2.0 |
| [AndroidX, Jetpack Compose, Material 3](https://developer.android.com/jetpack/androidx) | Apache-2.0 |
| [Kotlin, kotlinx.coroutines](https://kotlinlang.org) | Apache-2.0 |

Všechny uvedené licence jsou slučitelné s GPLv3. / All listed licenses are compatible with GPLv3.

## Kontrolní body řetězu bloků / Block chain checkpoints

`app/src/main/resources/checkpoints.txt` – hashe posledního bloku každých 2016 bloků a obtížnost následujícího období, převzato z projektu Electrum (`electrum/chains/mainnet/checkpoints.json`, licence MIT, © Electrum Technologies GmbH). Jde o veřejná data bitcoinového blockchainu; kdokoli je může ověřit vlastním uzlem.
