package io.github.milahajek.hayek

import org.bitcoindevkit.Address
import org.bitcoindevkit.Network
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

/**
 * Oficiální testovací vektory adres. Vloženo strojově ze stažených souborů (6. 12. 2026), bez ručního opisování:
 *  - https://github.com/bitcoin/bitcoin/blob/master/src/test/data/key_io_valid.json
 *  - https://github.com/bitcoin/bitcoin/blob/master/src/test/data/key_io_invalid.json
 *  - https://github.com/bitcoin/bips/blob/master/bip-0350.mediawiki („Test vectors for v0-v16 native segregated
 *    witness addresses“; nahrazuje adresní vektory BIP173 pro verze 1+)
 */
private object AddressVectors {
    // bitcoin/bitcoin src/test/data/key_io_valid.json – "chain": "main", isPrivkey=false (adresa, scriptPubKey)
    val coreMainnet = listOf(
        "1FsSia9rv4NeEwvJ2GvXrX7LyxYspbN2mo" to "76a914a31c06bd463e3923bc1aadbde48b16976c08071788ac",
        "36j4NfKv6Akva9amjWrLG6MuSQym1GuEmm" to "a914373b819a068f32b7a6b38b6b38729647cfde01c287",
        "bc1qvyq0cc6rahyvsazfdje0twl7ez82ndmuac2lhv" to "00146100fc6343edc8c874496cb2f5bbfec88ea9b77c",
        "bc1qyucykdlhp62tezs0hagqury402qwhk589q80tqs5myh3rxq34nwqhkdhv7" to "002027304b37f70e94bc8a0fbf500e0c957a80ebda87280ef58214d92f119811acdc",
        "bc1p83n3au0rjylefxq2nc2xh2y4jzz4pm6zxj4mw5pagdjjr2a9f36s6jjnnu" to "51203c671ef1e3913f94980a9e146ba895908550ef4234abb7503d436521aba54c75",
        "bc1z2rksukkjr8" to "520250ed",
        "1FjL87pn8ky6Vbavd1ZHeChRXtoxwRGCRd" to "76a914a19331b7b2627e663e25a7b001e4c0dcc5e21bc788ac",
        "3BZECeAH8gSKkjrTx8PwMrNQBLG18yHpvf" to "a9146c382dcdf5b284760c8e3fead91f7422cd76aa8787",
        "bc1qhxt04s5xnpy0kxw4x99n5hpdf5pmtzpqs52es2" to "0014b996fac2869848fb19d5314b3a5c2d4d03b58820",
        "bc1qgc9ljrvdf2e0zg9rmmq86xklqwfys7r6wptjlacdgrcdc7sa6ggqu4rrxf" to "0020460bf90d8d4ab2f120a3dec07d1adf039248787a70572ff70d40f0dc7a1dd210",
        "bc1pve739yap4uxjvfk0jrey69078u0gasm2nwvv483ec6zkzulgw9xqu4w9fd" to "5120667d1293a1af0d2626cf90f24d15fe3f1e8ec36a9b98ca9e39c6856173e8714c",
        "bc1zmjtqxkzs89" to "5202dc96",
        "1G9A9j6W8TLuh6dEeVwWeyibK1Uc5MfVFV" to "76a914a614da54daacdb8861f451a0b7e3c27cdf8a099e88ac",
        "33GA3ZXbw5o5HeUrBEaqkWXFYYZmdxGRRP" to "a914113ca1afeb49ff3abf176ffa19c2a2b4df19712a87",
    )
    // bitcoin/bitcoin src/test/data/key_io_valid.json – platné adresy jiných sítí (adresa, síť)
    val coreOtherNetworks = listOf(
        "mzK2FFDEhxqHcmrJw1ysqFkVyhUULo45hZ" to "testnet4",
        "2NC2hEhe28ULKAJkW5MjZ3jtTMJdvXmByvK" to "testnet4",
        "mww4LvqtTMKvmeQvizPz2EQv26xTneWrbg" to "signet",
        "2N1r7aC69VHeE7yQJPDLi9T1PYq4wnwvjuT" to "signet",
        "n4fajahJrAuKbN7uNsKjLjQkz9Qn5ewJXQ" to "regtest",
        "2MxFajLApXpYk4VodBSZSt7rw8y4ryABkfA" to "regtest",
        "tb1qcrh3yqn4nlleplcez2yndq2ry8h9ncg3qh7n54" to "testnet4",
        "tb1quyl9ujpgwr2chdzdnnalen48sup245vdfnh2jxhsuq3yx80rrwlq5hqfe4" to "testnet4",
        "tb1p35n52jy6xkm4wd905tdy8qtagrn73kqdz73xe4zxpvq9t3fp50aqk3s6gz" to "testnet4",
        "tb1rgv5m6uvdk3kc7qsuz0c79v88ycr5w4wa" to "testnet4",
        "tb1q3vya2h5435jkugq2few7dmktlrwq4ejmfaw7kr" to "signet",
        "tb1qxkhrl2s6ttrclckldruea0e8anhrehffl8xv7t0pdyrzm08v2hyqy408nf" to "signet",
        "tb1pae5um27ahn8n73pgexe3kcwlp8dhswpn684h2k2w6t9a7w3eq65qephd5y" to "signet",
        "tb1rx9n9g37az8mu236e5jpxdt0m67y4fuq8rhs0ss3djnm0kscfrwvq0ntlyg" to "signet",
        "bcrt1qdavt4j2sd7dlhqsavtnfxvzppw6k7qy97tmnu9" to "regtest",
        "bcrt1qan8gntac7z7me2ejt4hpru42ad2f759fmy0m3ejvs98656znv7eqga4uhv" to "regtest",
        "bcrt1pfwxjqvtt4tcxrtdluukfmy2dv7xd2qzdfy6kajv5nwn4yam3wxkq3553uh" to "regtest",
        "bcrt1sx6p8njlx7h9mc2agz4yg82dzne23050ncq72cneeecez2pst8mahn8xecsf8g6hzx94420" to "regtest",
        "n4YNbYuFdPwFrxSP8sjHFbAhUbLMUiY9jE" to "testnet4",
        "2NAeQVZayzVFAtgeC3iYJsjpjWDmsDph71A" to "testnet4",
        "mnCBpkNMJEJLehgdEkzSo2eioniyJMxLpZ" to "signet",
        "2N5sNHomeNJDZv67AcFx9ES7FBZY4jx9KDA" to "signet",
        "mfhE6jAUwjUDNZhaX1PAsDTKfneQF2Nshc" to "regtest",
        "2MxNm1VHyVU4RuP3u1c1v5aQLk2dQjwy1Qk" to "regtest",
        "tb1ql4k5ayv7p7w0t0ge7tpntgpkgw53g2payxkszr" to "testnet4",
        "tb1q9jx3x2qqdpempxrcfgyrkjd5fzeacaqj4ua7cs7fe2sfd2wdaueq5wn26y" to "testnet4",
        "tb1pdswckwd9ym5yf5eyzg8j4jjwnzla8y0tf9cp7aasfkek0u29sz9qfr00yf" to "testnet4",
        "tb1r0ecpfxg2udhtc556gqrpwwhk4sw3f0kc" to "testnet4",
        "tb1q6mwf89hnqhlu8txjgjfs4s7p93ugffn3k062ll" to "signet",
        "tb1qafrjalu4d73dql0czau9j6z422434kef235mzljf48ckd5xz3sys09jm97" to "signet",
        "tb1pwst9qszjrhuv2e7as0flcq9gm698v6gdxzz9e87p07s8rssdx3zqklm3vf" to "signet",
        "tb1r3ss76jtsuxe8c8c8lxsehnpak55ylrgr345pww076l536ahjr6jsydamx3" to "signet",
        "bcrt1q65nhlm4hf2ptg3t264al57p7wjxj2c3s6kyt83" to "regtest",
        "bcrt1qawvc90lpytw3z3k9etdx54l0exq5f5sqfzu5e45kjnl6slwayeeqx2dyac" to "regtest",
        "bcrt1p39a4s4vdcw9kqa8w2t0rp7aj8kfxyw7mce5sk5d70x6wnnmpvt7skf2kxy" to "regtest",
        "bcrt1s489d9fhmyel0vzfqsrmew4x7r80asuqesm5hgqacy35daflcyufh3j8cgdtflvt99ph05m" to "regtest",
        "mwgS2HRbjyfYxFnR1nF9VKLvmdgMfFBmGq" to "testnet4",
        "2MwBVrJQ76BdaGD76CTmou8cZzQYLpe4NqU" to "testnet4",
        "mfnJ8tEkqKNFE5YaHTXFxyHk2mnDK2fvDh" to "signet",
        "2My83D67ir7K8PPzeT6mE2oth3ZwNTVRS9F" to "signet",
    )
    // bitcoin/bitcoin src/test/data/key_io_valid.json – soukromé klíče (WIF), nejsou to adresy
    val corePrivateKeys = listOf(
        "5JuW2AMDYu4xVwRG9DZW18VbzQrGcd5RCgb99sS6ehJsNQXu5b9",
        "L5nJeqKmpHp4P7F8ZYyjwc5a7P4d8EabuGAzfGJk7yC1BJyzNaEd",
        "92ZdE5HoLafywnTBbzPxbvRmp75pSfzvdU3XaZGh1cToipgdHVh",
        "cV83kKisF3RQSvXbUCm9ox3kaz5JjEUBWcx8tNydfGJcyeUxuH47",
        "92QuSnywrhsV7WPZChTgSQA23uSmj9MCEEno1eRBDG9sg8M29cX",
        "cND53Dhp8eCZqG2ghe8YhSCGesXZ8fE5PGD1khrqNvEi4RBoXhEK",
        "91mn1wYKEB1zyof1VFm8tMtocZx1oBrKKRCu9GCpgZvPmBLEJjp",
        "cPisAUdLvqqAr6MYtXnrWvgvyUAwuNyuTvZkDGw6miPhZdaiSDNH",
        "5HsL2nZuEebU5nM3RxNVQD9GcAnvNMahqQskf4fkqHe54zwd14e",
        "KwuVvu6hsuEMHrfFWJQV64tRrWX3QzqHH18JuAHYqYV6dqBvNKxd",
        "921M1RNxghFcsVGqAJksQVbSgx36Yz4u6vebfz1wDujNvgNt93B",
        "cNEnbfF2fcxmmCLWqMAaq6fxJvVkwMbyU3kCbpQznz4Z1j6TZDGb",
        "93BcpCMKPmFCuY8bqS4k3HFrhJ1Afxi4uSsEeJFvX86GYW7PC7W",
        "cUtwbyxoL1owPxUafgH2meEpydeywjhnTYv2mJaFHHchz39AaEgy",
        "927zPWny2SiNaUmHF5NnGQXQWDwbByfFzXGgu88j91ZoutSosvE",
        "cRez45VGSp5EXNqm89K3NJJPSKKapJg5Kbw3atxr2337x2gtgYed",
    )
    // bitcoin/bitcoin src/test/data/key_io_invalid.json – vše neplatné
    val coreInvalid = listOf(
        "",
        "x",
        "1GAdfviErV2Ew95FPtZyikz2qGP3gyCB6Hyu94sedAkPpA523m3fQwps9YKUZkKgQckGPKhRsFR",
        "37G2kMDLpmWVhimxRdzwNfE8JFvWXnJYnVcXeeGrek2qumdJuK7XArcVVpRtLLjRra3t64BEPF2",
        "giymtio7u7oqWtmC9YnvAEKkLF3JQpAdkEFkVJKYrVDfaLbhaDpX1ihfF2vZmya1i61fwLPC3YQ",
        "8iVk9nLM3nYwRuwypjy9NK5rsuZH7BbrQRZ1pgcQmvMnjAgRXD",
        "cPTVQ1hbo4qdoysf6Jx5GthqucNmdfqt6J2pZRFeXv8Ep7Kmjqud",
        "cQbR2Ny85XFBzUMx3Ed6HsTLw2pVruSgPvt5AofnBUnhiv86gYeW",
        "2UB3iG3VJbX2TRrMwm6ssWskgvU9VjFBYSqCzwqkrihCwo7mg4mtS4WuGZgxTKuxf5A3EcotYEymz",
        "cQe12pqwPR6ExtZKfrKf1q4b3CTh1Qi7MwuvMvzs79nWXDvESfBJ",
        "tc1qeul5g2xfkvdkrhcfmdursv73ad64jnkjl9c40f",
        "bt1pq65rzej5glw3ra79gav6fqnx4haa0z257qr3mc8cggkefahmgvyseufhc0",
        "tb13hty4qmumlwpp6chxjvcyzza4duqgtmxw3xhm3u9ahj4nyhtwz8eq7ynrj4",
        "bcrt1r2qxpwuge",
        "bc10uexgzna2dpfk0vjt35srz6a27ps6m0l89jweznt83n2sqn2fx4hvn9ym5af8wut34sfrqhk3",
        "tb1qum6uh0pt4q253qaf520929737v63w5gf",
        "bcrt1q888ryfgxpvl0k7vum8zpyar2u2sexvdhkf38ue37yknmqq0ycrwpl3w48y",
        "bc1qdsuzmn04k2z8vryw8l4dj8m5ygqgnne5n",
        "tb1qlj8es50nc8j8r8xshrjgzmw5azx89efghmw8ju6zcqla0g6xcnrstsjz7k",
        "bcrt1qzwmyj0z924g7fzs5yvnrkc43y76RVyr2lh5t4r",
        "bc1qpu6d26mrulzetu4jqhd7rsunv9aqru26f5c4j8",
        "tb1qun6d26ufh77ghny6u5u8cwz9da7qwc6k4wkuceae9tth06eqlw0syupl4w",
        "bcrt1qj7g2jps453kj9htk9cxyyc2nxe69x4kzzmth7v",
        "bc1p702xksx4z3uqf0u2phllxkfe5cgu0adxptqs0uelx0tqt8e885sqryes2l",
        "tb1z7gmh0v6pc30z4xum76lmw8w86yswrlmw",
        "bcrt1sjsrw6nun4h502cr97xmnyyuhkr22q0s6efrgtu",
        "2UVPFpGYnLHJezFzjUo42our6PMEoozzRdM",
        "2MygHQjE1U33q3LSC53p69YqFjP8PihumJAF",
        "KzNbAQ4mexfAxa6RKBzHQqfoTycaeWpv2p",
        "2jDPrDfAKihCGPbPD9ztY8TswAia4V8Bc6vx",
        "4VQUNG1hG64QFtaNyQZQWDdwpxB275Pwb3tvyPt2HDxB8Mi2MgH8Tz3AC83YYiz9LydsLNXEZJLHY",
        "39TKsUQ5QpEL1wowc6GMUqak94ijirPuP69ooV3xsFmiKQX2dau",
        "2UEJjT3dSdwc8dAo7oedPzznXceXCEsBbDfAvSymqpqDrkZMv7JBEUpLyhkghioYAWC9W4sKysry",
        "7VmMEkphxCFSV1y659Th4dkk6x6bJS5eQvbt8rzUYKQyd6ACgwQ4vXHtXKFUwP2kW3XULipnHJdZ7",
        "tc1qdlapns4zkn03juf2k9xwwpct209suj6mgcd9gh",
        "bt1psa5eptk29c4jc9yumeseat3a0l5e2fpmw635za2p4gpwdnthueysxga9je",
        "tb13w8c43lykfj3lvm9sgp6dsnfjla3d57cm83seykunf0ltxjc9lt2q4efm4d",
        "bcrt1rjqr2tdkm",
        "bc10lyxwnxa70l270e6fcmxr4x7dtgu2yvy7gzkurwxy4zhdvgaqrrn6pfg2flyhqzy5t5se8yu3",
        "TB1QFDFM763VXVSUNZHQLPWC0Q8FG5LJX6ZN",
        "bcrt1q60chha7wfwlau4kdr4mlvyeyc8mnnh9dhxk05e0hmrxcuhghefj36uwyha",
        "bc1gmk9yu",
        "tb1ly0q7p",
        "bcrt1qdwttaw38uf42wxw40kwk3u8nguyTQH3hx6jmqp",
        "bc1qtsvlht6730n04f2mpaj5vv8hrledn5n5ug8c79",
        "tb1dclvmr",
        "bcrt1q3fqvctqu48wsvggrt09vj0yk2gzzcscdp4h98u",
        "bc1prklpq7tjcawg89cmwwqr3u5apwav36xa4zz56ady7crsllm6mpnqts7p86",
        "tb1zkm58zyhxz3ffkfgsyprflg543slsl4c4",
        "bcrt1snzr5kaypnfhpnjanrhd20fhqcjxm3hfh7dw9fu",
        "2GgnYKqBGuA2Mm5GnrPsMTZR81xPhNtgMYoFUZngZGiobhCuUpCaTriUHRcgFreEekNdPAR17q8d",
        "AZEah8d1EK362okRBS66e8SvdtYkrE8tsX",
        "gep8xr77FyPW6zYP15RiV9W8nL6w2HyHB16cUDakfyDceMA6ZzUdhJjk2LPuLYHnLkBqkRTTi6z",
        "2NDNP7GY59tTJPZTpbkprhM9SR99Nn5rUs7",
        "2Csgzy2T287YAjeU5tFtt1nPshBZAUFQi4WtgaWyZGKSBNnKXHy2Tmxo8QK4Mfdds977ShcDWC5o",
        "Kwjk3Vy6sdXMQDGWJzaWmqFxUNtWZCX1q4F4Kpt8jNNUoWJUUaTY",
        "Svj8kk98bAS9V4L2crmxakbhmnPm3cJ1tJ4Je4yVzDreU8eSTFURS1SPYv5oWEQD8Q9VBDvx5uF",
        "KNYsv6v9GtkGeD4WdQnBEJCrPKQm91PTxAbCfXr66LEd4JDmhPWC",
        "2UJ2H2xvAeXmFKfQwMyDoSdQTTPFMNCT3SsoUafBWKzoGP3NsUK1buEgQZG38viyD53jgMdpqfT7",
        "6aLMfayKF4TW4ecn5SEc8FExpyJA2peKxYRGZhes6tQ4NTTzuGy",
        "7VP4FmcebU2thJns9MnXde7LWfuqR5vMizrAuUoq2GcJjzTyA4RHFcPVdZL8PLg1SbpSFdJrvLXoY5",
        "tc1q5qdvt99uc92jyz663dtdpfpv6nr67ahmgwcpq2",
        "bt1peu3ppd7x796sjjenp09r8cs22rhylqm9lhggk72qp8q22vzft0wq2a0x6j",
        "tb1323z3lnz7dl3kd0nsuh6xy4he9almzl67anxgg3xdzkaxc9rwntlqdhdzd7",
        "bcrt1r2gc42sky",
        "bc10fd889x4hd54tqu2ewg9t4hhft2wl7m6x50av4uswzw46xe6as0xmltfg7vrjfkvm459vld7w",
        "TB1QZY7V0F2AT3308YGGNGN66ULJTCN3RY6F",
        "bcrt1qjg3cwht92znyw0l4r5rtctmls337nrc7g0ry9drjxmlecjd3atl3fake7c",
        "bc1qmgf8xt8xkecl79k04mma3lz34gqep7hg4",
        "TB1Q3F9WGNXE9ZMTTMDN5VKVKHYZ8Y0LCV72YV7V5LSXTJXEYHNHEHASLYL0TZ",
    )
    // bitcoin/bips bip-0350.mediawiki – „valid segwit addresses“ (adresa, scriptPubKey)
    val bip350Valid = listOf(
        "BC1QW508D6QEJXTDG4Y5R3ZARVARY0C5XW7KV8F3T4" to "0014751e76e8199196d454941c45d1b3a323f1433bd6",
        "tb1qrp33g0q5c5txsp9arysrx4k6zdkfs4nce4xj0gdcccefvpysxf3q0sl5k7" to "00201863143c14c5166804bd19203356da136c985678cd4d27a1b8c6329604903262",
        "bc1pw508d6qejxtdg4y5r3zarvary0c5xw7kw508d6qejxtdg4y5r3zarvary0c5xw7kt5nd6y" to "5128751e76e8199196d454941c45d1b3a323f1433bd6751e76e8199196d454941c45d1b3a323f1433bd6",
        "BC1SW50QGDZ25J" to "6002751e",
        "bc1zw508d6qejxtdg4y5r3zarvaryvaxxpcs" to "5210751e76e8199196d454941c45d1b3a323",
        "tb1qqqqqp399et2xygdj5xreqhjjvcmzhxw4aywxecjdzew6hylgvsesrxh6hy" to "0020000000c4a5cad46221b2a187905e5266362b99d5e91c6ce24d165dab93e86433",
        "tb1pqqqqp399et2xygdj5xreqhjjvcmzhxw4aywxecjdzew6hylgvsesf3hn0c" to "5120000000c4a5cad46221b2a187905e5266362b99d5e91c6ce24d165dab93e86433",
        "bc1p0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7vqzk5jj0" to "512079be667ef9dcbbac55a06295ce870b07029bfcdb2dce28d959f2815b16f81798",
    )
    // bitcoin/bips bip-0350.mediawiki – „invalid segwit addresses“ (adresa, důvod)
    val bip350Invalid = listOf(
        "tc1p0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7vq5zuyut" to "Invalid human-readable part",
        "bc1p0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7vqh2y7hd" to "Invalid checksum (Bech32 instead of Bech32m)",
        "tb1z0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7vqglt7rf" to "Invalid checksum (Bech32 instead of Bech32m)",
        "BC1S0XLXVLHEMJA6C4DQV22UAPCTQUPFHLXM9H8Z3K2E72Q4K9HCZ7VQ54WELL" to "Invalid checksum (Bech32 instead of Bech32m)",
        "bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kemeawh" to "Invalid checksum (Bech32m instead of Bech32)",
        "tb1q0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7vq24jc47" to "Invalid checksum (Bech32m instead of Bech32)",
        "bc1p38j9r5y49hruaue7wxjce0updqjuyyx0kh56v8s25huc6995vvpql3jow4" to "Invalid character in checksum",
        "BC130XLXVLHEMJA6C4DQV22UAPCTQUPFHLXM9H8Z3K2E72Q4K9HCZ7VQ7ZWS8R" to "Invalid witness version",
        "bc1pw5dgrnzv" to "Invalid program length (1 byte)",
        "bc1p0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7v8n0nx0muaewav253zgeav" to "Invalid program length (41 bytes)",
        "BC1QR508D6QEJXTDG4Y5R3ZARVARYV98GJ9P" to "Invalid program length for witness version 0 (per BIP141)",
        "tb1p0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7vq47Zagq" to "Mixed case",
        "bc1p0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7v07qwwzcrf" to "zero padding of more than 4 bits",
        "tb1p0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7vpggkg4j" to "Non-zero padding in 8-to-5 conversion",
        "bc1gmk9yu" to "Empty data section",
    )
}

/**
 * Kontrola adresy příjemce. Skutečnou kontrolu dělá jen WalletCore.prepare (BDK Address s NETWORK = mainnet);
 * parsePaymentQr / Contacts.normalize ji jen předtřídí podle tvaru (viz poslední testy v souboru).
 */
class AddressValidationTest {
    @get:Rule val tmp = TemporaryFolder()

    private val noPins = object : PinStore {
        override fun get(hostPort: String): String? = null
        override fun set(hostPort: String, fingerprint: String) {}
    }
    private val words = "few educate sugar bless boring random strategy waste mutual cargo type hawk prefer denial scan abstract filter extend dignity balcony dust unusual correct bubble"
    /** BIP84 oficiální první přijímací adresa (bitcoin/bips bip-0084.mediawiki). */
    private val good = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"

    private val invalidMsg get() = L2("Neplatná bitcoinová adresa", "Invalid bitcoin address")
    private val feeMsg get() = L2("Poplatek musí být 1–500 sat/vB", "The fee must be 1–500 sat/vB")
    private val unsupportedMsg get() = L2("Nepodporovaný typ adresy", "Unsupported address type")

    private val empty by lazy { WalletCore(tmp.newFile(), words, "", noPins) }

    private fun le(v: Long, n: Int) = ByteArray(n) { i -> (v shr (8 * i)).toByte() }
    private fun funded(): WalletCore = WalletCore(tmp.newFile(), words, "", noPins).also { w ->
        val script = Address(w.state().address, Network.BITCOIN).scriptPubkey().toBytes()
        w.injectUnconfirmed(ByteArrayOutputStream().apply {
            write(le(2, 4)); write(1)
            write(ByteArray(32) { (it + 7).toByte() }); write(le(0, 4)); write(0); write(le(0xFFFFFFFDL, 4))
            write(1); write(le(5_000_000, 8)); write(script.size); write(script)
            write(le(0, 4))
        }.toByteArray(), sentByUs = true)
    }

    /**
     * Projde adresa kontrolou v prepare? Poplatek 0 se kontroluje hned po adrese, takže platná adresa skončí
     * na chybě poplatku a neplatná na chybě adresy – bez výběru mincí a bez sítě.
     */
    private enum class Verdict { OK, INVALID, UNSUPPORTED }

    /**
     * Jak dopadne adresa v prepare? Poplatek 0 se kontroluje hned po adrese, takže použitelná adresa skončí
     * na chybě poplatku, neplatná na chybě adresy a segwit verze 2–16 na „nepodporovaném typu“ – bez sítě.
     */
    private fun verdict(to: String): Verdict = try {
        empty.prepare(to, 10_000, 0, false); fail("poplatek 0 měl být odmítnut"); Verdict.OK
    } catch (e: IllegalArgumentException) {
        when (e.message) {
            feeMsg -> Verdict.OK
            invalidMsg -> Verdict.INVALID
            unsupportedMsg -> Verdict.UNSUPPORTED
            else -> throw AssertionError("'$to': nečekaná chyba ${e.message}", e)
        }
    }

    private fun accepted(to: String) = verdict(to) == Verdict.OK

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    // ------------------------------------------------------------------ platné mainnetové adresy

    private val mainnetValid =
        AddressVectors.coreMainnet + AddressVectors.bip350Valid.filter { it.first.lowercase().startsWith("bc1") }

    @Test fun vectorsAreLoaded() {
        assertEquals(14, AddressVectors.coreMainnet.size)
        assertEquals(40, AddressVectors.coreOtherNetworks.size)
        assertEquals(70, AddressVectors.coreInvalid.size)
        assertEquals(8, AddressVectors.bip350Valid.size)
        assertEquals(15, AddressVectors.bip350Invalid.size)
        // Pokryté typy: P2PKH (1…), P2SH (3…), segwit v0 (bc1q), v1 taproot (bc1p) i vyšší verze (bc1z, BC1S).
        val kinds = mainnetValid.map { it.second.take(2) }.toSet()
        assertTrue(kinds.toString(), kinds.containsAll(listOf("76", "a9", "00", "51", "52", "60")))
    }

    /** Verze segwit podle prvního bajtu skriptu: 0x00 = v0, 0x51 = v1, 0x52–0x60 = v2–v16 (base58 adresy nejsou segwit). */
    private fun witnessVersion(spk: String): Int? = when (val op = spk.take(2).toInt(16)) {
        0x00 -> 0
        in 0x51..0x60 -> op - 0x50
        else -> null
    }
    /** Platit jde na base58, segwit v0 a taproot (v1 s 32bajtovým programem: skript 0x51 0x20 + 32 B = 68 hex znaků). */
    private fun payableScript(spk: String) = when (witnessVersion(spk)) {
        null, 0 -> true
        1 -> spk.length == 68
        else -> false
    }
    private val payable = mainnetValid.filter { payableScript(it.second) }
    private val future = mainnetValid.filter { !payableScript(it.second) }

    @Test fun officialMainnetAddressesAreAccepted() {
        assertEquals(14, payable.size)
        for ((a, _) in payable) assertEquals(a, Verdict.OK, verdict(a))
    }

    /**
     * Oprava 4: oficiální adresy segwit verze 2–16 a verze 1 se 40bajtovým programem (BIP350, Bitcoin Core) jsou
     * platné, ale platba na ně se zablokuje.
     */
    @Test fun officialUnprotectedWitnessAddressesAreBlocked() {
        assertEquals(setOf(1, 2, 16), future.map { witnessVersion(it.second) }.toSet())
        for ((a, _) in future) assertEquals(a, Verdict.UNSUPPORTED, verdict(a))
    }

    /** Platba jde přesně na skript z vektoru (ne jen „adresa prošla“). */
    @Test fun paymentGoesToExactScriptOfOfficialAddress() {
        val w = funded()
        for ((a, spk) in payable) {
            val p = try { w.prepare(a, 10_000, 2, false) } catch (e: Exception) {
                throw AssertionError("$a ($spk): ${e.javaClass.simpleName}: ${e.message}", e)
            }
            val outs = p.psbt.extractTxUncheckedFeeRate().output().map { hex(it.scriptPubkey.toBytes()) to it.value.toSat().toLong() }
            assertTrue("$a → $outs", outs.contains(spk to 10_000L))
            assertEquals(a, 10_000L, p.amountSat)
        }
    }

    // ------------------------------------------------------------------ jiné sítě, neplatné, soukromé klíče

    @Test fun testnetSignetRegtestAddressesAreRejectedOnMainnet() {
        val other = AddressVectors.coreOtherNetworks.map { it.first } +
            AddressVectors.bip350Valid.map { it.first }.filter { it.lowercase().startsWith("tb1") }
        for (a in other) assertFalse(a, accepted(a))
    }

    @Test fun officialInvalidStringsAreRejected() {
        for (a in AddressVectors.coreInvalid) assertFalse("key_io_invalid: '$a'", accepted(a))
        for ((a, why) in AddressVectors.bip350Invalid) assertFalse("BIP350 ($why): $a", accepted(a))
    }

    @Test fun privateKeysAreNotAddresses() {
        for (k in AddressVectors.corePrivateKeys) assertFalse(k, accepted(k))
    }

    // ------------------------------------------------------------------ překlepy

    /** Bech32 zaručeně odhalí každou záměnu jednoho znaku: zkusí se všechny pozice a všechny znaky abecedy. */
    @Test fun everySingleCharTypoInBech32IsRejected() {
        val charset = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"
        for (i in 4 until good.length) for (c in charset) {
            if (c == good[i]) continue
            val typo = good.substring(0, i) + c + good.substring(i + 1)
            assertFalse(typo, accepted(typo))
        }
    }

    @Test fun swappedNeighboursAreRejected() {
        val all = mainnetValid.map { it.first }.filter { it.length >= 26 }
        for (a in all) for (i in 0 until a.length - 1) {
            if (a[i].equals(a[i + 1], ignoreCase = true)) continue
            val t = a.substring(0, i) + a[i + 1] + a[i] + a.substring(i + 2)
            assertFalse("$a ↔ $i", accepted(t))
        }
    }

    @Test fun base58TyposAreRejected() {
        val alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
        for ((a, _) in AddressVectors.coreMainnet.filter { it.first[0] in "13" }) for (i in 1 until a.length) {
            val c = alphabet[(alphabet.indexOf(a[i]) + 1) % alphabet.length]
            val typo = a.substring(0, i) + c + a.substring(i + 1)
            assertFalse(typo, accepted(typo))
        }
    }

    @Test fun truncatedOrExtendedAddressIsRejected() {
        assertFalse(accepted(good.dropLast(1)))
        assertFalse(accepted(good + "q"))
        assertFalse(accepted(good.drop(1)))
        assertFalse(accepted("bc1"))
        assertFalse(accepted("bc1q"))
    }

    // ------------------------------------------------------------------ velikost písmen, mezery, prázdný vstup

    @Test fun caseHandling() {
        assertTrue(accepted(good.uppercase()))
        assertFalse(accepted(good.substring(0, 10) + good.substring(10).uppercase()))   // smíšené = neplatné (BIP173)
        assertFalse(accepted("BC1" + good.substring(3)))
    }

    @Test fun surroundingAndInnerWhitespaceIsIgnored() {
        for (t in listOf(" $good", "$good ", "\t$good\n", "\n\n$good\r\n", good.chunked(4).joinToString(" "),
                         good.chunked(4).joinToString("\n"), " $good ", " $good")) {
            assertTrue("'$t'", accepted(t))
        }
    }

    /** Neviditelné znaky, které nejsou mezera, se nesmí potichu zahodit – adresa se odmítne. */
    @Test fun invisibleCharactersAreRejected() {
        for (z in listOf("​", "﻿", "‎", "‮", "\u0000")) {
            assertFalse("U+%04X".format(z[0].code), accepted(good.substring(0, 10) + z + good.substring(10)))
        }
    }

    @Test fun emptyAndGarbageInputIsRejected() {
        for (t in listOf("", " ", "\n\t", "bitcoin:$good", "$good?amount=1", "https://example.com", "0", "bc1",
                         "lnbc1pvjluezpp5qqqsyqcyq5rqwzqfqqqsyqcyq5rqwzqfqqqsyqcyq5rqwzqfqypq")) {
            assertFalse("'$t'", accepted(t))
        }
    }

    // ------------------------------------------------------------------ předtřídění v QR / kontaktech

    @Test fun qrParserKeepsOfficialMainnetAddresses() {
        for ((a, _) in payable.filter { it.first.length >= 26 }) {
            val r = parsePaymentQr(a)
            assertNotNull(a, r)
            val expected = if (a.lowercase().startsWith("bc1")) a.lowercase() else a
            assertEquals(expected, r!!.address)
            assertTrue(accepted(r.address))
            assertEquals(expected, Contacts.normalize(" $a "))
        }
    }

    /**
     * Oprava 1: QR kód, vložená platební žádost i kontakty kontrolují adresu stejně jako příprava platby
     * (kontrolní součet, síť). Adresa s překlepem nebo z testnetu se nepřečte ani neuloží do kontaktů.
     */
    @Test fun qrParserRejectsTyposAndOtherNetworks() {
        val typo = good.dropLast(1) + "v"
        assertFalse(accepted(typo))
        for (t in listOf(typo, "bitcoin:$typo", "bitcoin:$typo?amount=0.001")) assertNull(t, parsePaymentQr(t))
        assertNull(Contacts.normalize(typo))
        assertNull(bareAddressFromPaste("bitcoin:$typo"))
        for ((a, net) in AddressVectors.coreOtherNetworks) {
            assertNull("$net: $a", parsePaymentQr(a))
            assertNull("$net: $a", parsePaymentQr("bitcoin:$a?amount=0.001"))
            assertNull("$net: $a", Contacts.normalize(a))
        }
    }

    /** Oprava 1: žádný řetězec, který příprava platby odmítne jako neplatnou adresu, QR parser nepustí. */
    @Test fun qrParserAgreesWithPrepareOnOfficialVectors() {
        val all = AddressVectors.coreMainnet.map { it.first } + AddressVectors.coreOtherNetworks.map { it.first } +
            AddressVectors.coreInvalid + AddressVectors.corePrivateKeys +
            AddressVectors.bip350Valid.map { it.first } + AddressVectors.bip350Invalid.map { it.first }
        for (a in all) {
            val r = parsePaymentQr(a) ?: continue
            assertNotEquals("QR přečetl '$a', prepare ho odmítá jako neplatný", Verdict.INVALID, verdict(r.address))
        }
    }

    /** Oprava 1: každý překlep (záměna jednoho znaku) v adrese z QR se odmítne už při čtení. */
    @Test fun qrParserRejectsEverySingleCharTypo() {
        val charset = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"
        for (i in 4 until good.length) for (c in charset) {
            if (c == good[i]) continue
            val typo = good.substring(0, i) + c + good.substring(i + 1)
            assertNull(typo, parsePaymentQr("bitcoin:$typo"))
        }
    }

    // ------------------------------------------------------------------ oprava 4: segwit verze 2–16

    /** Kodér bech32 / bech32m (BIP173, BIP350) jen pro testy – ověřený proti oficiálním vektorům níže. */
    private fun segwitAddress(version: Int, program: ByteArray, hrp: String = "bc"): String {
        val charset = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"
        val gen = intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3)
        fun polymod(v: List<Int>): Int {
            var c = 1
            for (x in v) { val b = c ushr 25; c = ((c and 0x1ffffff) shl 5) xor x; for (i in 0..4) if ((b shr i) and 1 == 1) c = c xor gen[i] }
            return c
        }
        val data = mutableListOf(version); var acc = 0; var bits = 0
        for (b in program) {
            acc = ((acc shl 8) or (b.toInt() and 0xff)) and 0xffff; bits += 8
            while (bits >= 5) { bits -= 5; data += (acc shr bits) and 31 }
        }
        if (bits > 0) data += (acc shl (5 - bits)) and 31
        val hrpExpanded = hrp.map { it.code shr 5 } + 0 + hrp.map { it.code and 31 }
        val pm = polymod(hrpExpanded + data + List(6) { 0 }) xor (if (version == 0) 1 else 0x2bc830a3)
        return hrp + "1" + (data + List(6) { i -> (pm shr (5 * (5 - i))) and 31 }).joinToString("") { charset[it].toString() }
    }

    private fun unhex(h: String) = ByteArray(h.length / 2) { h.substring(2 * it, 2 * it + 2).toInt(16).toByte() }

    /** Testovací kodér musí dát přesně oficiální adresy z BIP350 (scriptPubKey = verze, délka, program). */
    @Test fun testEncoderMatchesOfficialVectors() {
        for ((a, spk) in AddressVectors.bip350Valid.filter { it.first.lowercase().startsWith("bc1") }) {
            val version = witnessVersion(spk)!!
            assertEquals(a.lowercase(), segwitAddress(version, unhex(spk.substring(4))))
        }
    }

    /** Oprava 4: každá verze 2–16 se zablokuje – pro krátký, běžný (32 B) i nejdelší (40 B) program, i při „poslat vše“. */
    @Test fun everyWitnessVersionFrom2To16IsBlocked() {
        val w = funded()
        for (v in 2..16) for (len in listOf(2, 20, 32, 40)) {
            val a = segwitAddress(v, ByteArray(len) { (it * 7 + v).toByte() })
            assertEquals("v$v/$len B: $a", Verdict.UNSUPPORTED, verdict(a))
            assertEquals("v$v velkými písmeny", Verdict.UNSUPPORTED, verdict(a.uppercase()))
            val e1 = assertThrows(IllegalArgumentException::class.java) { w.prepare(a, 10_000, 2, false) }
            assertEquals(unsupportedMsg, e1.message)
            val e2 = assertThrows(IllegalArgumentException::class.java) { w.prepare(a, 0, 2, true) }
            assertEquals(unsupportedMsg, e2.message)
        }
    }

    /** Oprava 4: verze 1 s programem jiné délky než 32 B není taproot – zablokuje se (i při „poslat vše“). */
    @Test fun witnessVersion1WithOtherThan32BytesIsBlocked() {
        val w = funded()
        for (len in listOf(2, 20, 31, 33, 40)) {
            val a = segwitAddress(1, ByteArray(len) { (it + 3).toByte() })
            assertEquals("v1/$len B: $a", Verdict.UNSUPPORTED, verdict(a))
            assertEquals(unsupportedMsg, assertThrows(IllegalArgumentException::class.java) { w.prepare(a, 10_000, 2, false) }.message)
            assertEquals(unsupportedMsg, assertThrows(IllegalArgumentException::class.java) { w.prepare(a, 0, 2, true) }.message)
        }
        assertEquals(Verdict.OK, verdict(segwitAddress(1, ByteArray(32) { (it + 3).toByte() })))
    }

    /** Verze 0 (P2WPKH 20 B, P2WSH 32 B) a 1 (taproot 32 B) zůstávají povolené. */
    @Test fun witnessVersions0And1StayPayable() {
        val w = funded()
        for ((v, len) in listOf(0 to 20, 0 to 32, 1 to 32)) {
            val program = ByteArray(len) { (it + 1).toByte() }
            val a = segwitAddress(v, program)
            assertEquals(a, Verdict.OK, verdict(a))
            val spk = (if (v == 0) "00" else "51") + "%02x".format(len) + hex(program)
            val outs = w.prepare(a, 10_000, 2, false).psbt.extractTxUncheckedFeeRate().output().map { hex(it.scriptPubkey.toBytes()) }
            assertTrue(a, outs.contains(spk))
        }
    }

    /** QR parser adresy verzí 2–16 dál předtřídí jako adresu; blokace platí až při přípravě platby (jasná hláška). */
    @Test fun futureWitnessAddressFromQrIsBlockedAtPrepare() {
        val a = segwitAddress(2, ByteArray(32) { it.toByte() })
        assertEquals(a, parsePaymentQr("bitcoin:$a?amount=0.001")?.address)
        assertEquals(Verdict.UNSUPPORTED, verdict(a))
        // Krátké oficiální adresy (BC1SW50QGDZ25J, bc1z2rksukkjr8) QR parser nepřečte vůbec (méně než 26 znaků).
        for (short in future.map { it.first }.filter { it.length < 26 }) assertNull(short, parsePaymentQr(short))
    }
}
