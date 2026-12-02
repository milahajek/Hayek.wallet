# Nálezy během refaktoringu (neopravené)

Podle pravidla 1 zadání se chyby nalezené po cestě neopravují, jen zapisují. Opraví se zvlášť.

| # | Fáze | Kde | Co | Dopad |
|---|---|---|---|---|
| 1 | 0 | `LabelsUiTest.paymentRequest` (snímek `build/promo/request.png`) | Snímek se občas pořídí dřív, než `setContent` překreslí obsah – místo obrazovky „Přijmout“ je na něm uvítací obrazovka. | Jen test (propagační snímek), aplikace v pořádku. Při porovnávání snímků se vynechává. |
| 2 | 0 | `PromoTest.p16_verify` | Kontrola zálohy se ptá na slova v náhodném pořadí, takže snímek je pokaždé jiný. Je to záměr aplikace, ne chyba. | Při porovnávání snímků se vynechává. |
| 3 | 1 | `PromoTest.p5_pay` | Faktura v testu má platnost počítanou od `System.currentTimeMillis()`, takže snímek ukazuje „ještě 60 min“ nebo „ještě 59 min“ podle toho, kolik vteřin uběhne do vykreslení. | Jen test, aplikace v pořádku. Při porovnávání snímků se vynechává. |
