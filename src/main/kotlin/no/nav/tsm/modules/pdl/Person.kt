package no.nav.tsm.modules.pdl

import java.time.LocalDate
import no.nav.tsm.ktor.core.SimpleNavn

data class Person(
    val fnr: String,
    val navn: Navn,
    val aktorId: String,
    val bostedsadresse: Bostedsadresse?,
    val oppholdsadresse: Oppholdsadresse?,
    val fodselsdato: LocalDate?,
)

typealias Navn = SimpleNavn

data class Bostedsadresse(
    val coAdressenavn: String?,
    val vegadresse: Vegadresse?,
    val matrikkeladresse: Matrikkeladresse?,
    val utenlandskAdresse: UtenlandskAdresse?,
    val ukjentBosted: UkjentBosted?,
)

data class Oppholdsadresse(
    val coAdressenavn: String?,
    val vegadresse: Vegadresse?,
    val matrikkeladresse: Matrikkeladresse?,
    val utenlandskAdresse: UtenlandskAdresse?,
    val oppholdAnnetSted: String?,
)

data class Vegadresse(
    val husnummer: String? = null,
    val husbokstav: String? = null,
    val bruksenhetsnummer: String? = null,
    val adressenavn: String? = null,
    val tilleggsnavn: String? = null,
    val postnummer: String? = null,
)

data class Matrikkeladresse(
    val bruksenhetsnummer: String? = null,
    val tilleggsnavn: String? = null,
    val postnummer: String? = null,
)

data class UtenlandskAdresse(
    val adressenavnNummer: String? = null,
    val bygningEtasjeLeilighet: String? = null,
    val postboksNummerNavn: String? = null,
    val postkode: String? = null,
    val bySted: String? = null,
    val regionDistriktOmraade: String? = null,
    val landkode: String,
)

data class UkjentBosted(val bostedskommune: String? = null)

fun Navn.toFormattedNameString(): String =
    capitalizeFirstLetter(if (mellomnavn == "") "$fornavn $etternavn" else displayName())

private fun capitalizeFirstLetter(string: String): String {
    return string
        .lowercase()
        .split(" ")
        .joinToString(" ") { it.replaceFirstChar(Char::titlecase) }
        .split("-")
        .joinToString("-") { it.replaceFirstChar(Char::titlecase) }
        .trimEnd()
}
