package io.github.milahajek.hayek

/** Test helper: a text the test only needs in Czech and English (the other languages fall back to English). */
fun L2(cs: String, en: String): String = L(cs, en, en, en, en, en, en, en)
