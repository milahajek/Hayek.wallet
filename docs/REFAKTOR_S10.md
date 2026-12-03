# Ruční kontrola na Galaxy S10 po refaktoru (fáze 1 a 2)

Debug APK: `app/build/outputs/apk/debug/app-debug.apk` (ve Windows i ve WSL),
SHA-256 `3de2320ba7a0adcd1be8490ab57527bf437837984e5127dcd86eb6ef5921cd4e` (sestaveno z commitu 49ae773).

> ⚠ **POZOR – debug verze má stejné `applicationId` jako ostrá (`io.github.milahajek.hayek`), ale je podepsaná
> ladicím klíčem.** Na telefonu, kde je nainstalovaná ostrá Hayek Wallet se skutečnými penězi:
> - `adb install -r` skončí chybou `INSTALL_FAILED_UPDATE_INCOMPATIBLE` – to je v pořádku, nic se nestane;
> - **NIKDY kvůli tomu ostrou aplikaci neodinstalovávejte** – smazala by se data peněženky v telefonu
>   (poznámky, značky, kontakty, zapečetěná slova). Peníze zůstávají na slovech, ale bez zálohy by se to ostatní ztratilo.
>
> Zkoušejte proto na telefonu (nebo v profilu / druhém uživateli Androidu), kde ostrá aplikace **není**,
> a s **testovací** peněženkou (nová, nebo sledovací bez peněz). Pravidla refaktoru zakazují měnit nastavení buildu,
> proto jsem odlišné `applicationId` pro debug nepřidal; je to v nálezech jako bod 5.

Instalace z Windows (telefon připojený kabelem, ladění USB zapnuté, ostrá aplikace na něm není):
`adb install app\build\outputs\apk\debug\app-debug.apk`

U každého bodu: ✅ funguje jako dřív / ❌ jinak (napište, co přesně).

## A. Spuštění a vzhled (krok 2.7)
- [ ] Aplikace se spustí a ukáže zamčenou / uvítací obrazovku jako dřív.
- [ ] Nastavení → Motiv: přepnout Světlý → Tmavý → Podle telefonu. Po zavření a novém otevření aplikace zůstane poslední volba.
- [ ] Skrytí zůstatku (oko na hlavní obrazovce): částky se změní na „••••• sat“; po restartu aplikace zůstanou skryté.
- [ ] Nastavení → Snímky obrazovky: zapnout, udělat snímek obrazovky na hlavní obrazovce (jde); na obrazovce se slovy jde dál **zakázat**.
- [ ] Nastavení → Prohlížeč bloků: zadat adresu s lomítkem na konci; u transakce odkaz „otevřít v prohlížeči“ vede na `…/tx/<txid>`.

## B. Certifikát uzlu (krok 2.8)
- [ ] Připojení k vlastnímu uzlu poprvé: objeví se dialog s otiskem certifikátu. **Odmítnout** → hláška „Nepřipojeno…“ a aplikace se nepřipojí.
- [ ] Znovu se připojit → dialog se objeví znovu. **Potvrdit** → připojí se a synchronizuje.
- [ ] Nastavení → Zapomenout certifikát → při dalším připojení se dialog ukáže znovu.

## C. Stav sítě a těžaři (kroky 2.1, 2.2)
- [ ] Obrazovka Stav sítě se otevře, ukáže bloky, poplatky a obtížnost; tlačítko obnovit funguje. Zpět vede tam, odkud jste přišli.
- [ ] (Máte-li domácího těžaře) Nastavení → Těžaři: přidat adresu v domácí síti, objeví se ve Stavu sítě; odebrat → zmizí. Adresa mimo domácí síť se nepřijme.
- [ ] Widget na ploše se po obnovení stavu sítě aktualizuje.

## D. Poznámky, značky KYC a adresář (kroky 2.3, 2.4)
- [ ] U transakce napsat poznámku → zobrazí se v historii; smazat ji → zmizí.
- [ ] V Mincích označit minci KYC / Bez KYC → historie i filtr podle značky ukazují správně; připravená platba se zahodí (jako dřív).
- [ ] Adresář: přidat kontakt; zkusit stejné jméno s jinou adresou → odmítnuto; zkusit vlastní adresu → odmítnuto; smazat kontakt.
- [ ] Přijmout → žádost o platbu s popisem; až peníze přijdou, popis se sám zapíše jako poznámka.

## E. Záloha štítků BIP-329 (krok 2.6)
- [ ] Nastavení → Záloha štítků: počítadlo změn ukazuje počet změn z bodu D.
- [ ] Uložit zálohu **bez hesla** → hláška „Štítky uloženy ✔ … není šifrovaný“; počítadlo se vynuluje a ukáže datum zálohy.
- [ ] Uložit zálohu **s heslem** → hláška o zašifrování.
- [ ] Smazat jednu poznámku, načíst zálohu bez hesla → poznámka se vrátí, ostatní se nepřepíšou; hláška ukáže počty.
- [ ] Načíst šifrovanou zálohu → aplikace si řekne o heslo; špatné heslo → chybová hláška.
- [ ] (Volitelně, záloha s minci označenou jako zmrazenou) Načtení zálohy minci zmrazí, ale nikdy nerozmrazí.

## F. Upozornění na příchozí platby (krok 2.5)
- [ ] Zapnout upozornění → telefon se zeptá na povolení; hláška „Upozornění zapnuta ✔ …“. Vypnout → přepínač zhasne.
- [ ] Po přidání / přejmenování peněženky upozornění dál běží (bez nové otázky).

## G. Více peněženek (nepřesouvalo se, ale pomocné části na tom závisejí)
- [ ] Mít dvě peněženky; v každé jiná poznámka a značka. **Přepnout** peněženku → poznámky, značky, počítadlo zálohy štítků patří té zobrazené.
- [ ] V druhé peněžence napsat poznámku, přepnout zpět → v první se neobjeví.
- [ ] Smazat druhou peněženku → první zůstane i se svými poznámkami a značkami.

## H. Beze změny (rychlá kontrola, že nic nespadne)
- [ ] Odemknutí PINem / otiskem, zobrazení slov, odeslání malé platby na vlastní adresu (testovací peněženka), urychlení RBF, Lightning obrazovka (máte-li uzel).
