# Architektura Hayek Wallet

Stav k verzi **1.28.0** (vnitřní úklid kódu z větve `refaktor`, prosinec 2026). Diagramy popisují, jak je aplikace postavená a jakých pravidel se má kód držet.
Slouží jako mapa pro úpravy, pro kontrolu cizíma očima a jako měřítko: změna, která do nákresu nezapadá,
potřebuje buď lepší důvod, nebo opravu nákresu.

> **Jak moc se tomu dá věřit:** diagramy psal autor s pomocí AI a nezávislý průchod AI je porovnal s kódem
> (viz [Kontrola proti kódu](#kontrola-proti-kódu)). Není to profesionální audit.

Zkratka `K/` = `app/src/main/java/io/github/milahajek/hayek/`.

## 1. Součásti

Celá aplikace je jedna aktivita s obrazovkami v Jetpack Compose. Peněženkovou logiku dělá knihovna BDK.

```mermaid
flowchart TB
  subgraph UI["Obrazovky (Compose)"]
    S1["SetupScreens, WalletScreens, TxDetail,<br/>SettingsScreen, LightningUi, NetworkUi,<br/>ColdcardUi, LabelsUi, SecurityUi"]
    KB["WordKeyboard<br/>(vlastní klávesnice na slova)"]
  end
  MA["MainActivity<br/>zámky, ověření otiskem, ochrana obrazovky"]
  VM["WalletViewModel<br/>stav aplikace a všechny akce"]
  subgraph PARTS["Části ViewModelu (vytaženo refaktorem)"]
    PM["Appearance, ContactsModel, LabelsModel,<br/>LabelsBackup, NotifyModel, NetworkModel,<br/>MinersModel, PinsModel"]
    ST["Settings<br/>jediný přístup k souboru „settings“"]
  end

  subgraph CORE["Jádro"]
    WC["WalletCore<br/>příprava, podpis, odeslání, RBF"]
    HD["Headers + ChainVerifier<br/>vlastní ověření řetězu bloků"]
    CP["CertPinning<br/>certifikáty, adresy serverů, relé"]
    ER["ElectrumRaw<br/>stahování hlaviček"]
  end

  subgraph SECRETS["Tajemství"]
    SS["SecureStore<br/>šifrované úložiště, hlídač otisků"]
    SB["SealBox<br/>AES-256-GCM se vazbou na slot"]
  end

  subgraph EDGE["Okraje"]
    LN["Lightning<br/>REST k vlastnímu LND"]
    MI["Miners<br/>čtení těžařů"]
    CC["Coldcard, Bip174<br/>PSBT přes NFC / soubor"]
    IN["Bip21, Bip329, Contacts, QrScan<br/>vstupy od uživatele"]
    BG["IncomingNotifier, HayekWidget<br/>práce na pozadí"]
  end

  U["Util.untrusted()<br/>čištění cizích textů"]
  BDK[("BDK<br/>nativní knihovna")]
  KS[("Android Keystore<br/>čip telefonu")]

  UI --> MA --> VM
  UI --> VM
  VM --> WC & HD & SS & LN & MI & CC & IN & BG
  VM --> PM
  VM & PM --> ST
  WC --> BDK
  WC --> CP
  HD --> ER --> CP
  SS --> SB
  SS --> KS
  BG --> WC
  LN & MI & IN & WC -.cizí text.-> U
```

| Součást | Soubory | Odpovědnost |
|---|---|---|
| Obrazovky | `K/*Screens.kt`, `K/*Ui.kt`, `K/TxDetail.kt` | Jen zobrazení a sběr vstupu. Nerozhodují o bezpečnosti. |
| Aktivita | `K/MainActivity.kt` | Zámky (zhasnutí displeje, 30 s na pozadí, 5 min nečinnosti), dialog ověření, zákaz snímků. |
| Stav a akce | `K/WalletViewModel.kt` | Jediný držitel stavu. Volá jádro, hlídá souběh zámkem `lock`. Funkce vytažené do částí jen přeposílá dál, takže zvenku (pro obrazovky a testy) vypadá stejně jako dřív. |
| Části ViewModelu | `K/Appearance.kt` (vzhled, skrytí zůstatku, prohlížeč, snímky), `K/ContactsModel.kt` (kontakty, žádosti o platbu), `K/LabelsModel.kt` (poznámky a značky), `K/LabelsBackup.kt` (export a import štítků BIP-329, počítadlo změn), `K/NotifyModel.kt` (upozornění na příchozí platby), `K/NetworkModel.kt` (stav sítě), `K/MinersModel.kt` (domácí těžaři), `K/PinsModel.kt` (potvrzení a odmítnutí certifikátu), `K/Bumped.kt` (urychlené transakce a rada k poplatku, od 1.29.0) | Nedrží vlastní soubory. Soubory **zobrazené** peněženky dostávají jako funkci, takže čtou vždy správnou peněženku. Spojení, zámky a příznak `busy` zůstaly ve ViewModelu. |
| Nastavení | `K/Settings.kt` | Jediné místo, které zná klíče souboru „settings“, jejich výchozí hodnoty a způsob uložení (`commit()` u seznamu a čísla peněženky, jinak `apply()`). Klíče se nesmí měnit (jsou v nich data uživatelů), hlídá je `SettingsKeysTest`. Soubory jednotlivých peněženek (`w_…`, `notes_…`, `coin_tags_…`) refaktor nezměnil. Stejně tak čtení „settings“ v `Lang`, `Miners`, `IncomingNotifier` a `Network`. |
| Jádro peněženky | `K/WalletCore.kt` | Vše kolem transakcí. **Bezpečnostní pravidla plateb patří sem.** |
| Ověření bloků | `K/Headers.kt`, `resources/checkpoints.txt` | Kontrolní body, proof-of-work, přepočet obtížnosti. |
| Certifikáty | `K/CertPinning.kt` | Potvrzení certifikátu uživatelem, místní relé, co je „domácí“ adresa. |
| Tajemství | `K/SecureStore.kt`, `K/SealBox.kt` | Slova, klíče, makarón. Jediné místo, které mluví s Keystore. |
| Okraje | viz diagram | Vše, co čte data zvenku. |

## 2. Hranice důvěry

Co aplikace považuje za své a co za cizí. Vše, co přichází přes přerušovanou čáru, je nedůvěryhodné,
dokud to neprojde kontrolou uvedenou u šipky.

```mermaid
flowchart LR
  subgraph TRUSTED["Důvěryhodné"]
    APP["Kód aplikace + BDK"]
    KS["Keystore (čip)"]
    USER["Uživatel<br/>otisk, slova na papíře"]
    CK["Kontrolní body<br/>zabudované v aplikaci"]
  end

  SRV["Electrum server<br/>vlastní i veřejný"]
  NET["Síť mezi telefonem a serverem"]
  LND["LND uzel"]
  MIN["Těžaři v místní síti"]
  QR["QR kódy, odkazy bitcoin:,<br/>schránka, soubory štítků"]
  HW["Coldcard<br/>podepsaná transakce"]
  OTHER["Jiné aplikace v telefonu"]

  SRV -. "potvrzení: jen s důkazem práce<br/>navazujícím na kontrolní body" .-> APP
  SRV -. "nepotvrzené platby: sama je neutratí" .-> APP
  SRV -. "odhad poplatku: 1–500 sat/vB,<br/>nad 100 odkliknout" .-> APP
  SRV -. "texty: untrusted()" .-> APP
  NET -. "TLS + certifikát potvrzený uživatelem,<br/>tcp:// jen domácí adresy" .-> APP
  LND -. "texty: untrusted(), limit na platbu" .-> APP
  MIN -. "jen čtení, jen soukromé adresy,<br/>texty: untrusted()" .-> APP
  QR -. "kontrola adresy a částky,<br/>popis: untrusted()" .-> APP
  HW -. "musí být přesně připravená transakce,<br/>podpis SIGHASH_ALL" .-> APP
  OTHER -. "zákaz snímků a překryvů,<br/>vlastní klávesnice na slova" .-> APP
```

**Čemu aplikace serveru věří i tak** (známá omezení, viz README): že transakci po přijetí opravdu předal dál,
že nezatajuje platby, a v upozorněních na pozadí.

## 3. Stavy aplikace

```mermaid
stateDiagram-v2
  [*] --> Uvod: žádná peněženka
  [*] --> Zamceno: peněženka existuje
  Uvod --> Zakladani: kostky / obnova / sledovací import
  Zakladani --> Odemceno: uloženo po ověření
  Zamceno --> Odemceno: otisk nebo PIN telefonu
  Odemceno --> Zamceno: zhasnutí displeje,<br/>30 s na pozadí,<br/>5 min nečinnosti,<br/>„Zamknout teď“
  Odemceno --> KontrolaSlov: citlivá akce<br/>a změnily se otisky
  KontrolaSlov --> Odemceno: 3 slova ze zálohy sedí
  Odemceno --> Podpis: platba / urychlení / zobrazení slov
  Podpis --> Odemceno: otisk → slova rozbalena<br/>jen na okamžik
```

- **Odemčeno** znamená: aplikace zná veřejné klíče (zůstatek, adresy). Slova zapečetěné peněženky v paměti nejsou.
- **Citlivé akce** (platba, zobrazení slov, změna serveru, export, import štítků, smazání) chtějí silné ověření.
- Na telefonu bez otisku je silné ověření PIN telefonu.

## 4. Odeslání platby

```mermaid
sequenceDiagram
  actor U as Uživatel
  participant UI as Obrazovka Odeslat
  participant VM as WalletViewModel
  participant WC as WalletCore
  participant SS as SecureStore + Keystore
  participant S as Electrum server

  U->>UI: adresa, částka, poplatek
  UI->>VM: prepare()
  VM->>WC: prepare(…, distrusted, unverified)
  Note over WC: vynechá mince: zmrazené,<br/>nepotvrzené cizí,<br/>z bloku, který neprošel ověřením,<br/>bez dokončeného ověření
  WC-->>UI: připravená transakce (PSBT)
  UI-->>U: komu, kolik, poplatek, varování
  U->>UI: Podepsat a odeslat
  UI->>SS: ověření otiskem (klíč v čipu)
  SS-->>VM: slova (jen pro tento podpis)
  VM->>WC: signAndBroadcast(psbt, slova)
  Note over WC: slova musí patřit k peněžence,<br/>podepsaná transakce = připravená
  WC->>S: transaction.broadcast
  S-->>WC: TXID
  Note over WC: TXID musí být naše,<br/>jinak dotaz „znáš ji?“ a porovnání
  WC-->>VM: zapsáno jako vlastní odeslaná
  VM-->>U: Odesláno ✔
```

U sledovací peněženky krok s otiskem nahrazuje Coldcard: PSBT ven (NFC / soubor), podepsaná transakce zpět
a `broadcastSigned` zkontroluje, že je to přesně připravená platba se podpisem typu SIGHASH_ALL.

## 5. Slova: zapečetění a použití

```mermaid
sequenceDiagram
  participant VM as WalletViewModel
  participant SS as SecureStore
  participant SB as SealBox
  participant KS as Keystore (čip)

  Note over VM,KS: Zapečetění (jednou, po odemčení)
  VM->>SS: sealSeeds(DEK, slova)
  SS->>KS: zabal DEK klíčem sign_key_v1<br/>(vyžaduje ověření při každém použití)
  SS->>SB: zašifruj slova DEKem, AAD = slot
  SS-->>SS: zpětná kontrola: jdou slova přečíst?
  Note over SS: pak se smažou slova uložená postaru

  Note over VM,KS: Podpis nebo zobrazení slov
  VM->>KS: otisk → odemkni sign_key_v1
  KS-->>SS: rozbalený DEK
  SS->>SB: rozšifruj slova pro daný slot
  SB-->>VM: slova
  Note over VM: použít a zahodit
```

Hlídač otisků (`bio_canary_v1`) je samostatný klíč, který Android zneplatní při změně otisků. Když se to stane
(nebo když otisky zmizí úplně), chce aplikace před první citlivou akcí tři slova ze zálohy.

## 6. Ověření potvrzené platby

```mermaid
flowchart TB
  A["Server: platba je potvrzená v bloku H"] --> B{"H je před posledním<br/>kontrolním bodem?"}
  B -- ano --> C["Stáhnout celé období (2016 hlaviček)"]
  C --> D{"Navazují na sebe<br/>a končí kontrolním bodem?"}
  B -- ne --> E["Dotáhnout hlavičky od kontrolního bodu po H"]
  E --> F{"Každá navazuje, má odvedenou práci<br/>a správnou obtížnost?"}
  D -- ano --> G{"Hash bloku od serveru =<br/>hash v našem řetězu?"}
  F -- ano --> G
  D -- ne --> X["✗ neodpovídá"]
  F -- ne --> X
  G -- ano --> OK["✓ ověřeno"]
  G -- ne --> X
  E -. "server neodpoví / chyba" .-> N["? neověřeno"]
  C -. "server neodpoví / chyba" .-> N
  X --> R1["červené varování,<br/>mince nejde použít vůbec"]
  N --> R2["oranžové varování,<br/>mince se sama nepoužije"]
```

## 7. Urychlení poplatku (RBF)

```mermaid
flowchart TB
  A["Nepotvrzená odchozí platba"] --> B{"Odeslala ji tahle peněženka?"}
  B -- ne --> X1["Nejde urychlit<br/>(mohl ji podstrčit server)"]
  B -- ano --> C{"Navazuje na ni pozdější<br/>naše platba?"}
  C -- ano --> X2["Nejde urychlit – urychlete poslední"]
  C -- ne --> D["Sestavit náhradu"]
  D --> E{"Platí jen na původní adresy?"}
  E -- ne --> X3["Odmítnout"]
  E -- ano --> F{"Sazba nad 100 sat/vB,<br/>vysoký poplatek,<br/>nebo míchá skupiny KYC?"}
  F -- ano --> G["Zobrazit varování,<br/>vyžádat odkliknutí"]
  F -- ne --> H["Zobrazit příjemce,<br/>starý a nový poplatek"]
  G --> H
  H --> I["Podpis otiskem → odeslání"]
```

**„Urychleno“ a rada k poplatku (od verze 1.29.0, `K/Bumped.kt`).**
- Po úspěšném urychlení si peněženka uloží txid nové transakce do svého nastavení pod klíčem `bumped_txids`. U první peněženky je to soubor „settings“, u ostatních `w_<id>`.
- Dokud transakce čeká na potvrzení, seznam u ní ukáže „Čeká na potvrzení · urychleno“ místo „· lze urychlit“.
- Po každé úspěšné synchronizaci zobrazené peněženky se ze záznamu smažou transakce, které už nejsou nepotvrzené: potvrzené a ty, které ze seznamu zmizely (znovu urychlené nebo vyhozené z mempoolu). Záznam tak neroste. Výjimka: čerstvě urychlenou transakci, kterou seznam ještě neukázal, úklid nesmaže. Sync hned po urychlení může od serveru dostat ještě původní transakci. Tahle ochrana je jen v paměti a po restartu aplikace platí běžné pravidlo.
- Detail nepotvrzené odeslané platby (kromě té, na kterou navazuje další platba) ukáže doporučení sítě pro rychlé potvrzení (odhad „Rychle“ z uzlu) a jednu větu:
  - když poplatek doporučení stačí (je stejný nebo vyšší), „urychlovat není potřeba“;
  - jinak „urychlení může pomoct“.
- Bez odhadu nebo bez známé sazby zůstane jen řádek s poplatkem. Za „bez odhadu“ se bere i 1/1/1 sat/vB: tuto náhradní hodnotu dosadí `WalletCore.feeEstimates()`, když server odhad nemá. Při otevření detailu se starý odhad zahodí a načte se nový. Tlačítko Urychlit se řídí stejnými pravidly jako dřív (diagram výše), rada ho nikdy neskryje.

**Známé omezení (v pořádku, záměrně):** záznam „urychleno“ je jen v telefonu. Po obnově peněženky ze slov nebo na jiném telefonu se ztratí. Stejně se ztratí i záznam o tom, které platby odeslal tento telefon (`<db>.sent` ve `WalletCore`). Nepotvrzená urychlená platba se proto po obnově ukáže jako cizí:
- v seznamu jen „Čeká na potvrzení“, bez „urychleno“ i bez „lze urychlit“;
- v detailu upozornění, že ji tento telefon neodeslal, a bez tlačítka Urychlit (bezpečnostní pravidlo „Odeslala ji tahle peněženka?“).

Rada k poplatku se v detailu ukáže i tak. Po potvrzení platby už informace není potřeba.

## Pravidla formy

Pravidla, která má každá úprava dodržet. Kdo některé poruší, napíše proč.

1. **O bezpečnosti platby rozhoduje jádro, ne obrazovka.** Obrazovka smí varovat a ptát se, ale pravidlo
   (kterou minci nepoužít, kterou transakci neurychlit) vynucuje `WalletCore`.
2. **Cizí text jde na obrazovku jen přes `untrusted()`.** Cizí je vše od serveru, uzlu, těžaře, z QR kódu,
   schránky a souboru.
3. **Server nikdy nerozhoduje o potvrzení.** Potvrzeno je jen to, co projde vlastním ověřením řetězu.
4. **Co není ověřené, není povolené.** Chyba nebo chybějící výsledek kontroly znamená „ne“, ne „ano“.
5. **Slova opouštějí čip jen na dobu jedné akce** a jen po ověření otiskem.
6. **Citlivá akce = silné ověření.** Seznam je v oddíle 3.
7. **S Keystore mluví jen `SecureStore`, se sítí jen `WalletCore`, `ElectrumRaw`, `CertPinning`, `Lightning`
   a `Miners`.**
8. **Každé bezpečnostní pravidlo má test, který selže, když pravidlo někdo vypne.**

## Kde kód formu zatím nedrží

Poctivý seznam odchylek. Jsou to úkoly, ne tajemství.

| Odchylka | Kde | Důsledek |
|---|---|---|
| `WalletViewModel` je pořád velký (1 640 řádků po rozdělení dlouhých řádků): peněženky, platby, Lightning, zámky | `K/WalletViewModel.kt` | Refaktor z něj vytáhl 8 částí a nastavení. Platby, odemykání a Lightning v něm zůstaly záměrně, protože přímo pracují se slovy a se zámkem `lock`. |
| Jediný příznak `busy` pro všechny souběžné akce | `K/WalletViewModel.kt` | Akce se mohou překrýt (nález P3-25). |
| Zamčení neruší rozběhnuté akce | `lockApp` | Dokončená akce může přepnout obrazovku po zamčení (P3-06, zčásti opraveno). |
| Odkliknutí vysokého poplatku a míchání skupin vynucuje obrazovka | `K/WalletScreens.kt`, `K/TxDetail.kt` | Porušuje pravidlo 1. |
| Import štítků a limit Lightning plateb jsou ve ViewModelu bez testu | `K/WalletViewModel.kt` | Porušuje pravidlo 8. |
| Druh klíče v úložišti certifikátů se pozná podle textového prefixu `ln:` | `K/WalletViewModel.kt`, `K/Settings.kt`, `K/CertPinning.kt` | Křehké, už jednou vedlo k chybě. |
| Záznamy uložené postaru nejsou svázané se slotem | `K/SecureStore.kt` | Viz README, známá omezení. |
| Upozornění na pozadí neověřují řetěz bloků | `K/IncomingNotifier.kt` | Porušuje pravidlo 3, proto upozornění netvrdí „potvrzeno“. |

## Kontrola proti kódu

Diagramy mají smysl jen tehdy, když odpovídají kódu. Postup kontroly:

1. Nezávislý průchod (AI bez přístupu k autorovým poznámkám) projde každý uzel a každou šipku a dohledá
   k nim místo v kódu.
2. Výsledek zapíše do tabulky níže: sedí / nesedí / v kódu navíc.
3. Neshody se opraví buď v kódu, nebo v diagramu.

| Datum | Verze | Kdo | Výsledek |
|---|---|---|---|
| – | 1.27.3 | – | čeká na první kontrolu |
