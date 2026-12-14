package io.github.milahajek.hayek

/**
 * Heslo navíc k obnovovací frázi (BIP39 passphrase, „25. slovo“).
 * V zašifrovaném úložišti je uložené spolu se slovy: „slova\nheslo“ (slova nikdy nový řádek neobsahují).
 * Heslo se NIKDY neupravuje (mezery, velká/malá písmena) – každý znak mění peněženku.
 */
object Passphrase {
    const val MAX = 100   // stejný limit jako Coldcard

    fun pack(words: String, passphrase: String?): String =
        if (passphrase.isNullOrEmpty()) words else "$words\n$passphrase"

    fun words(secret: String): String = secret.substringBefore("\n")
    fun of(secret: String): String? = secret.substringAfter("\n", "").ifEmpty { null }

    /** Chybová hláška, nebo null, když je heslo v pořádku. */
    fun problem(p: String): String? = when {
        p.isEmpty() -> L("Zadejte heslo.", "Enter the passphrase.", "Gib die Passphrase ein.", "Introduce la passphrase.", "Digite a passphrase.", "Inserisci la passphrase.", "Wpisz passphrase.", "Saisissez la phrase secrète.")
        p.length > MAX -> L("Heslo může mít nejvýš $MAX znaků.", "The passphrase can have at most $MAX characters.", "Die Passphrase darf höchstens $MAX Zeichen haben.", "La passphrase puede tener como máximo $MAX caracteres.", "A passphrase pode ter no máximo $MAX caracteres.", "La passphrase può avere al massimo $MAX caratteri.", "Passphrase może mieć najwyżej $MAX znaków.", "La phrase secrète peut contenir au maximum $MAX caractères.")
        p.any { it == '\n' || it == '\r' } ->
            L("Heslo nesmí obsahovat nový řádek.", "The passphrase can't contain a line break.", "Die Passphrase darf keinen Zeilenumbruch enthalten.", "La passphrase no puede contener un salto de línea.", "A passphrase não pode conter quebra de linha.", "La passphrase non può contenere un a capo.", "Passphrase nie może zawierać przejścia do nowej linii.", "La phrase secrète ne peut pas contenir de saut de ligne.")
        else -> null
    }

    /** Upozornění (heslo jde použít, ale je dobré o tom vědět). */
    fun warning(p: String): String? = when {
        p.any { it.code > 126 } -> L(
            "Heslo obsahuje diakritiku nebo zvláštní znaky. Některé jiné peněženky je mohou zpracovat jinak – bezpečnější jsou jen písmena bez háčků a čárek, číslice a běžné znaky.",
            "The passphrase contains accents or special characters. Some other wallets may handle them differently – plain letters without accents, digits and common symbols are safer.",
            "Die Passphrase enthält Umlaute, Akzente oder Sonderzeichen. Manche anderen Wallets behandeln sie anders – einfache Buchstaben ohne Akzente, Ziffern und gängige Symbole sind sicherer.",
            "La passphrase contiene acentos o caracteres especiales. Otras billeteras pueden tratarlos de forma distinta: son más seguras las letras sin acentos, las cifras y los símbolos comunes.",
            "A passphrase contém acentos ou caracteres especiais. Outras carteiras podem tratá-los de forma diferente: letras sem acento, dígitos e símbolos comuns são mais seguros.",
            "La passphrase contiene accenti o caratteri speciali. Alcuni altri portafogli potrebbero gestirli in modo diverso – lettere semplici senza accenti, cifre e simboli comuni sono più sicuri.",
            "Passphrase zawiera znaki diakrytyczne lub specjalne. Niektóre inne portfele mogą je obsługiwać inaczej – zwykłe litery bez polskich znaków, cyfry i popularne symbole są bezpieczniejsze.",
            "La phrase secrète contient des accents ou des caractères spéciaux. Certains autres portefeuilles pourraient les traiter différemment – des lettres simples sans accents, des chiffres et des symboles courants sont plus sûrs."
        )
        p != p.trim() -> L(
            "Pozor: heslo začíná nebo končí mezerou. I ta je jeho součástí.",
            "Careful: the passphrase starts or ends with a space. It is part of the passphrase too.",
            "Achtung: Die Passphrase beginnt oder endet mit einem Leerzeichen. Auch das gehört zur Passphrase.",
            "Cuidado: la passphrase empieza o termina con un espacio. También forma parte de la passphrase.",
            "Atenção: a passphrase começa ou termina com um espaço. Ele também faz parte da passphrase.",
            "Attenzione: la passphrase inizia o finisce con uno spazio. Anche quello fa parte della passphrase.",
            "Uwaga: passphrase zaczyna się lub kończy spacją. Ona też jest częścią passphrase.",
            "Attention : la phrase secrète commence ou se termine par une espace. Elle fait aussi partie de la phrase secrète."
        )
        p.length < 6 -> L(
            "Krátké heslo jde snadno uhodnout. Doporučujeme aspoň 12 znaků.",
            "A short passphrase is easy to guess. We recommend at least 12 characters.",
            "Eine kurze Passphrase ist leicht zu erraten. Wir empfehlen mindestens 12 Zeichen.",
            "Una passphrase corta es fácil de adivinar. Recomendamos al menos 12 caracteres.",
            "Uma passphrase curta é fácil de adivinhar. Recomendamos pelo menos 12 caracteres.",
            "Una passphrase corta è facile da indovinare. Consigliamo almeno 12 caratteri.",
            "Krótką passphrase łatwo odgadnąć. Zalecamy co najmniej 12 znaków.",
            "Une phrase secrète courte est facile à deviner. Nous recommandons au moins 12 caractères."
        )
        else -> null
    }

    /** Otisk peněženky (master fingerprint) z veřejného deskriptoru, např. 73c5da0a. */
    fun fingerprint(publicDescriptor: String?): String? =
        publicDescriptor?.let { Regex("\\[([0-9a-fA-F]{8})").find(it)?.groupValues?.get(1)?.lowercase() }
}
