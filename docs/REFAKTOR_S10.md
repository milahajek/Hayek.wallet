# Ruční kontrola na Galaxy S10 po refaktoru (fáze 1–5)

Dva debug APK ve složce `C:\Users\milah\Desktop\zdrojaky\`, oba podepsané **stejným** ladicím klíčem
(certifikát „Android Debug“, SHA-256 otisku `2cc7da2293fdec5d8c9151242cea4c73c6c4ed9665e4b47f669c8e3c585d8a8d`),
oba `io.github.milahajek.hayek`, versionCode 66, versionName 1.27.3:

| Soubor | Z čeho | SHA-256 |
|---|---|---|
| `hayek-pred-debug.apk` | tag `pred-refaktorem` (a9cac17) | `a72005ee8dd856e760a944bf895a38b867e1b30263912191b0429f9d1c939e7d` |
| `hayek-refaktor-debug.apk` | větev `refaktor` (f1d6d86, fáze 1–5, finální) | `55c39e91379e1b940281ef99e644e657b593f8362d0c98a7243959055485f6b9` |

> ⚠ **POZOR – debug verze má stejné `applicationId` jako ostrá (`io.github.milahajek.hayek`), ale je podepsaná
> ladicím klíčem.** Na telefonu, kde je nainstalovaná ostrá Hayek Wallet se skutečnými penězi:
> - `adb install -r` skončí chybou `INSTALL_FAILED_UPDATE_INCOMPATIBLE` – to je v pořádku, nic se nestane;
> - **NIKDY kvůli tomu ostrou aplikaci neodinstalovávejte** – smazala by se data peněženky v telefonu
>   (poznámky, značky, kontakty, zapečetěná slova). Peníze zůstávají na slovech, ale bez zálohy by se to ostatní ztratilo.
>
> Zkoušejte proto na telefonu (nebo v profilu / druhém uživateli Androidu), kde ostrá aplikace **není**,
> a s **testovací** peněženkou (nová, nebo sledovací bez peněz). Pravidla refaktoru zakazují měnit nastavení buildu,
> proto jsem odlišné `applicationId` pro debug nepřidal; je to v nálezech jako bod 5.

U každého bodu: ✅ funguje jako dřív / ❌ jinak (napište, co přesně).

## 0. Aktualizace ze staré verze na novou (hlavní test fáze 3: data musí zůstat čitelná)

Příkazy z PowerShellu ve složce `C:\Users\milah\Desktop\zdrojaky` (telefon připojený kabelem, ladění USB zapnuté,
ostrá aplikace na telefonu **není**).

1. [ ] Nainstalovat starou verzi: `adb install hayek-pred-debug.apk`
2. [ ] Ve staré verzi nastavit co nejvíc věcí (a zapsat si je):
   - testovací peněženka (nová; nebo sledovací bez peněz) a **druhá** peněženka, druhá ať je zobrazená;
   - vlastní server a **potvrzený** otisk certifikátu;
   - tmavý motiv, skrytý zůstatek, povolené snímky obrazovky, vlastní prohlížeč bloků;
   - práh ochrany proti prachu jiný než 1 000 sat; (máte-li Lightning) limit a záloha kanálů;
   - 2 kontakty v adresáři, žádost o platbu s popisem;
   - poznámka k transakci a značka KYC v obou peněženkách;
   - uložit zálohu štítků (počítadlo změn se vynuluje), pak udělat ještě 1 změnu (počítadlo = 1);
   - upozornění na příchozí platby zapnutá; (máte-li) domácí těžař; jazyk aplikace jiný než podle telefonu.
3. [ ] Aplikaci zavřít a **přeinstalovat novou verzí přes starou** (data zůstávají):
   `adb install -r hayek-refaktor-debug.apk`
   (stejný podpis a stejná verze 66 → Android to vezme jako aktualizaci; nic neodinstalovávejte).
4. [ ] Otevřít novou verzi. Odemknout. **Všechno z bodu 2 musí zůstat:**
   - [ ] obě peněženky, zobrazená je ta druhá, jména sedí;
   - [ ] server stejný a **neptá se znovu** na otisk certifikátu;
   - [ ] motiv, skrytý zůstatek, snímky obrazovky, prohlížeč bloků, jazyk;
   - [ ] práh prachu, limit a datum zálohy Lightningu;
   - [ ] kontakty, poznámky a značky v obou peněženkách; popis žádosti o platbu;
   - [ ] počítadlo změn štítků = 1 a datum poslední zálohy štítků;
   - [ ] upozornění zapnutá, těžař v seznamu.
5. [ ] Přidat třetí peněženku → dostane nové číslo (nesmí převzít data smazané nebo existující peněženky).
6. [ ] Pak projít body A–H níže.

Kdyby cokoli z bodu 4 chybělo, **nic dalšího nedělejte**, napište mi, co chybí. Starou verzi lze vrátit
`adb install -r hayek-pred-debug.apk` (stejná verze 66, takže to není „downgrade“; data zůstanou).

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
