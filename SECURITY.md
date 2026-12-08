# Bezpečnost / Security

## Česky

Hayek Wallet je experimentální software bez profesionálního auditu. Používejte ho jen na malé částky.

**Našli jste bezpečnostní chybu?** Nepište ji prosím do veřejných Issues. Nahlaste ji soukromě:

- na GitHubu: záložka **Security → Report a vulnerability**
  (<https://github.com/milahajek/Hayek.wallet/security/advisories/new>).

Do hlášení napište verzi aplikace, co je potřeba k zneužití (zlý server, přístup k telefonu, jiná aplikace…) a
postup krok za krokem. Podrobnosti zveřejním až po vydání opravy a rád uvedu, kdo chybu našel.

**Co je v rozsahu:** aplikace a její zdrojový kód na vašem vlastním zařízení a s vašimi vlastními testovacími
prostředky. **Co v rozsahu není:** cizí telefony, uzly, sítě a účty – ani autorovy.

Nikdy nikomu neposílejte svá obnovovací slova. Autor ani nikdo jiný je k řešení chyby nepotřebuje.

### Odměny za nalezené chyby (bug bounty)

Za bezpečnostní chybu nahlášenou podle těchto pravidel vyplatím odměnu v bitcoinu (Lightning nebo on-chain).

| Závažnost | Co to znamená (příklady) | Odměna |
|---|---|---|
| **Kritická** | Ztráta nebo krádež peněz bez spolupráce uživatele: únik slov nebo soukromého klíče, platba na jinou adresu nebo v jiné částce, než uživatel potvrdil, slabá náhodnost klíčů, podepsání transakce bez ověření | **125 000 sats** |
| **Vysoká** | Ztráta peněz za běžně dosažitelných podmínek: útok zlého serveru, který vede k dvojí nebo nechtěné platbě, obejití zámku aplikace bez otisku či PINu, jiná aplikace v telefonu získá tajné údaje, peněženku nejde otevřít a slova nestačí k obnově | **50 000 sats** |
| **Střední** | Únik soukromých údajů (adresy, zůstatky, historie) jiné aplikaci nebo serveru, který je dostat nemá; obejití ochrany proti snímkům obrazovky u obrazovky se slovy; chyba, která trvale znemožní používání bez ztráty peněz | **12 500 sats** |
| **Nízká** | Bezpečnostní slabina s malým dopadem nebo jen za nepravděpodobných podmínek | **2 500 sats** nebo poděkování |

O závažnosti rozhoduje autor podle skutečného dopadu, ne podle názvu chyby. Za stejnou chybu dostane odměnu jen
první, kdo ji nahlásí.

**Podmínky**

- Chyba musí jít zopakovat na **poslední vydané verzi** z GitHubu.
- Hlášení musí obsahovat postup krok za krokem; ideálně test nebo ukázku, která chybu předvede.
- Chybu nezveřejňujte, dokud nevyjde oprava. Na opravu si vyhrazuji 90 dní.
- Zkoušejte jen na vlastním zařízení, s vlastními prostředky (nejlépe na testnetu nebo s drobnými částkami).

**Za chybu se nepovažuje (bez odměny)**

- útoky, které vyžadují odemčený telefon v cizích rukou, root, upravený systém nebo Android bez bezpečnostních aktualizací,
- podvody na uživatele (phishing, falešné weby a aplikace, sociální inženýrství),
- chyby v knihovnách třetích stran (např. BDK), které se nedají zneužít přes Hayek Wallet – ty prosím nahlaste jejich autorům,
- teoretické úvahy bez ukázky reálného dopadu, výstupy automatických skenerů nebo AI bez ověření,
- chybějící „doporučená nastavení“ bez konkrétního útoku, zahlcení vlastního zařízení,
- web hayekwallet.org, autorovy účty a zařízení (útoky na ně jsou mimo rozsah a mohou být trestné).

**Bezpečný přístav:** kdo v dobré víře hledá chyby podle těchto pravidel, toho nebudu stíhat ani na něj podávat
oznámení. Pravidla nemohou povolit útoky na cizí zařízení, účty nebo servery.

Odměny jsou dobrovolné, vyplácí je autor ze svého a celkový rozpočet je omezený. Program může kdykoli skončit;
chyby nahlášené před koncem se ještě vyřídí.


## English

Hayek Wallet is experimental software without a professional audit. Use small amounts only.

**Found a security issue?** Please do not open a public issue. Report it privately via
**Security → Report a vulnerability**
(<https://github.com/milahajek/Hayek.wallet/security/advisories/new>).

Include the app version, what an attacker needs (malicious server, access to the phone, another app…) and
step-by-step reproduction. Details are published after a fix is released, with credit if you wish.

**In scope:** the app and its source code on your own device with your own test funds.
**Out of scope:** other people's phones, nodes, networks and accounts – including the author's.

Never send your recovery words to anyone. Nobody needs them to fix a bug.

### Bug bounty

Security issues reported under these rules are rewarded in bitcoin (Lightning or on-chain).

| Severity | Meaning (examples) | Reward |
|---|---|---|
| **Critical** | Loss or theft of funds without user cooperation: leak of the recovery words or a private key, payment to a different address or amount than confirmed, weak key randomness, signing without verification | **125,000 sats** |
| **High** | Loss of funds under realistic conditions: a malicious server causing a double or unintended payment, bypassing the app lock without fingerprint/PIN, another app on the phone obtaining secrets, a wallet that cannot be opened and cannot be restored from the words | **50,000 sats** |
| **Medium** | Leak of private data (addresses, balances, history) to an app or server that should not get it; bypassing screenshot protection on the recovery-words screen; a bug that permanently prevents use without loss of funds | **12,500 sats** |
| **Low** | Security weakness with small impact or only under unlikely conditions | **2,500 sats** or credit |

Severity is decided by the author based on real impact. Only the first reporter of a given issue is rewarded.

**Conditions:** reproducible on the **latest release** on GitHub; step-by-step reproduction (a test or proof of
concept is ideal); no public disclosure until a fix is released (up to 90 days); test only on your own device with
your own funds (testnet or tiny amounts preferred).

**Out of scope (no reward):** attacks requiring an unlocked phone in the attacker's hands, root, a modified system
or an unpatched Android; phishing, fake sites/apps and social engineering; bugs in third-party libraries (e.g. BDK)
not exploitable through Hayek Wallet – please report those upstream; theoretical reports without real impact,
unverified scanner or AI output; missing "best practices" without a concrete attack, denial of service on your own
device; the website hayekwallet.org and the author's accounts and devices.

**Safe harbor:** good-faith research under these rules will not be pursued legally. These rules cannot authorize
attacks on other people's devices, accounts or servers.

Rewards are voluntary, paid by the author personally, and the total budget is limited. The program may end at any
time; reports received before that will still be handled.

