package no.nav.sykdig.dokarkiv

import io.ktor.client.request.accept
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLPathPart
import java.util.Locale
import no.nav.sykdig.dokarkiv.model.*
import no.nav.sykdig.nasjonal.models.Sykmelder
import no.nav.sykdig.saf.graphql.AvsenderMottaker
import no.nav.sykdig.saf.graphql.AvsenderMottakerIdType
import no.nav.sykdig.saf.graphql.SafQueryJournalpost
import no.nav.sykdig.shared.Periode
import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.config.DownstreamClient
import no.nav.sykdig.shared.config.DownstreamException
import no.nav.sykdig.shared.exceptions.IkkeTilgangException
import no.nav.sykdig.shared.jsonMapper
import no.nav.sykdig.shared.securelog
import no.nav.sykdig.shared.utils.createTitle
import no.nav.sykdig.shared.utils.createTitleNasjonal
import no.nav.sykdig.shared.utils.createTitleNavNo
import no.nav.sykdig.shared.utils.createTitleRina
import tools.jackson.module.kotlin.readValue

class DokarkivClient(private val client: DownstreamClient) {
    val log = applog()
    val securelog = securelog()

    suspend fun updateDocument(journalpostid: String, documentId: String, tittel: String) {
        val oppaterDokumentRequest =
            OppdaterDokumentRequest(
                dokumenter = listOf(DokumentInfo(dokumentInfoId = documentId, tittel = tittel))
            )
        client.request(HttpMethod.Put, "/${journalpostid.encodeURLPathPart()}") {
            setBody(oppaterDokumentRequest)
        }
    }

    suspend fun oppdaterOgFerdigstillUtenlandskJournalpost(
        landAlpha3: String?,
        fnr: String,
        enhet: String,
        dokumentinfoId: String?,
        journalpostId: String,
        sykmeldingId: String,
        perioder: List<Periode>?,
        source: String,
        avvisningsGrunn: String?,
        journalPost: SafQueryJournalpost,
        sykmeldtNavn: String?,
    ) {
        oppdaterUtenlandskJournalpost(
            landAlpha3 = landAlpha3,
            fnr = fnr,
            dokumentinfoId = dokumentinfoId,
            journalpostId = journalpostId,
            sykmeldingId = sykmeldingId,
            perioder = perioder,
            source = source,
            avvisningsGrunn = avvisningsGrunn,
            journalPost = journalPost,
            sykmeldtNavn = sykmeldtNavn,
        )
        ferdigstillJournalpost(
            enhet = enhet,
            journalpostId = journalpostId,
            sykmeldingId = sykmeldingId,
        )
    }

    private suspend fun oppdaterUtenlandskJournalpost(
        landAlpha3: String?,
        fnr: String,
        dokumentinfoId: String?,
        journalpostId: String,
        sykmeldingId: String,
        perioder: List<Periode>?,
        source: String,
        avvisningsGrunn: String?,
        journalPost: SafQueryJournalpost,
        sykmeldtNavn: String?,
    ) {
        val body =
            createOppdaterUtenlandskJournalpostRequest(
                landAlpha3,
                fnr,
                dokumentinfoId,
                perioder,
                source,
                avvisningsGrunn,
                journalPost,
                sykmeldtNavn,
            )
        oppdaterJournalpostRequest(body, sykmeldingId, journalpostId)
    }

    private suspend fun oppdaterJournalpostRequest(
        oppdaterJournalpostRequest: OppdaterJournalpostRequest,
        sykmeldingId: String,
        journalpostId: String,
    ) {
        securelog.info(
            "createOppdaterJournalpostRequest: ${jsonMapper.writeValueAsString(oppdaterJournalpostRequest)}"
        )
        journalpostRequest(
            HttpMethod.Put,
            "/${journalpostId.encodeURLPathPart()}",
            sykmeldingId,
            oppdaterJournalpostRequest,
        )
        log.info("Oppdatert journalpost $journalpostId for sykmelding $sykmeldingId")
    }

    private fun createOppdaterUtenlandskJournalpostRequest(
        landAlpha3: String?,
        fnr: String,
        dokumentinfoId: String?,
        perioder: List<Periode>?,
        source: String,
        avvisningsGrunn: String?,
        journalPost: SafQueryJournalpost,
        sykmeldtNavn: String?,
    ): OppdaterJournalpostRequest {
        when (source) {
            "rina" -> {
                return OppdaterJournalpostRequest(
                    avsenderMottaker =
                        avsenderMottakerRequest(journalPost, landAlpha3, source, sykmeldtNavn, fnr),
                    bruker = DokBruker(id = fnr),
                    tittel = createTitleRina(perioder, avvisningsGrunn),
                    dokumenter =
                        listOf(
                            DokumentInfo(
                                dokumentInfoId = dokumentinfoId,
                                tittel = createTitleRina(perioder, avvisningsGrunn),
                            )
                        ),
                )
            }

            "navno" -> {
                return OppdaterJournalpostRequest(
                    tema = "SYK",
                    avsenderMottaker =
                        avsenderMottakerRequest(journalPost, landAlpha3, source, sykmeldtNavn, fnr),
                    bruker = DokBruker(id = fnr),
                    tittel = createTitleNavNo(perioder, avvisningsGrunn),
                    dokumenter =
                        listOf(
                            DokumentInfo(
                                dokumentInfoId = dokumentinfoId,
                                tittel = createTitleNavNo(perioder, avvisningsGrunn),
                            )
                        ),
                )
            }

            else -> {
                return OppdaterJournalpostRequest(
                    avsenderMottaker =
                        avsenderMottakerRequest(journalPost, landAlpha3, source, sykmeldtNavn, fnr),
                    bruker = DokBruker(id = fnr),
                    tittel = createTitle(perioder, avvisningsGrunn),
                    dokumenter =
                        listOf(
                            DokumentInfo(
                                dokumentInfoId = dokumentinfoId,
                                tittel = createTitle(perioder, avvisningsGrunn),
                            )
                        ),
                )
            }
        }
    }

    private fun avsenderMottakerRequest(
        journalPost: SafQueryJournalpost,
        landAlpha3: String?,
        source: String,
        sykmeldtNavn: String?,
        fnr: String,
    ): AvsenderMottakerRequest? {
        if (journalPost.journalpost?.kanal == "NAV_NO") {
            return null
        }
        return createAvsenderMottaker(
            orginalAvsenderMottaker =
                journalPost.journalpost?.avsenderMottaker
                    ?: throw RuntimeException("AvsenderMottaker er null"),
            land =
                if (landAlpha3 != null) {
                    mapFromAlpha3Toalpha2(landAlpha3)
                } else {
                    null
                },
            source = source,
            sykmeldtNavn = sykmeldtNavn,
            sykmeldtFnr = fnr,
        )
    }

    fun createAvsenderMottaker(
        orginalAvsenderMottaker: AvsenderMottaker?,
        land: String?,
        source: String,
        sykmeldtNavn: String?,
        sykmeldtFnr: String,
    ): AvsenderMottakerRequest {
        return AvsenderMottakerRequest(
            navn = mapNavn(orginalAvsenderMottaker, source, sykmeldtNavn),
            id = mapId(orginalAvsenderMottaker, sykmeldtFnr),
            idType = mapidType(orginalAvsenderMottaker?.type),
            land = land,
        )
    }

    fun mapId(orginalAvsenderMottaker: AvsenderMottaker?, sykmeldtFnr: String): String? {
        return if (
            orginalAvsenderMottaker != null && mapidType(orginalAvsenderMottaker.type) == IdType.FNR
        ) {
            sykmeldtFnr
        } else if (
            orginalAvsenderMottaker != null && mapidType(orginalAvsenderMottaker.type) != IdType.FNR
        ) {
            orginalAvsenderMottaker.id
        } else {
            sykmeldtFnr
        }
    }

    fun mapNavn(
        orginalAvsenderMottaker: AvsenderMottaker?,
        source: String,
        sykmeldtNavn: String?,
    ): String? {
        return if (!orginalAvsenderMottaker?.navn.isNullOrBlank()) {
            orginalAvsenderMottaker.navn
        } else if (
            orginalAvsenderMottaker?.type == AvsenderMottakerIdType.FNR &&
                !sykmeldtNavn.isNullOrBlank()
        ) {
            sykmeldtNavn
        } else if (
            orginalAvsenderMottaker?.type == AvsenderMottakerIdType.FNR &&
                sykmeldtNavn.isNullOrBlank()
        ) {
            null
        } else {
            source
        }
    }

    fun mapidType(orginalAvsenderMottakerIdType: AvsenderMottakerIdType?): IdType {
        return when (orginalAvsenderMottakerIdType) {
            AvsenderMottakerIdType.FNR -> IdType.FNR
            AvsenderMottakerIdType.HPRNR -> IdType.HPRNR
            AvsenderMottakerIdType.ORGNR -> IdType.ORGNR
            AvsenderMottakerIdType.UTL_ORG -> IdType.UTL_ORG
            else -> IdType.FNR
        }
    }

    fun findCountryName(landAlpha3: String): String {
        val countries: List<Country> =
            jsonMapper.readValue<List<Country>>(
                DokarkivClient::class
                    .java
                    .getResourceAsStream("/country/countries-norwegian.json")!!
            )
        return countries.first { it.alpha3 == landAlpha3.lowercase(Locale.getDefault()) }.name
    }

    fun mapFromAlpha3Toalpha2(landAlpha3: String): String {
        val countries: List<Country> =
            jsonMapper.readValue<List<Country>>(
                DokarkivClient::class
                    .java
                    .getResourceAsStream("/country/countries-norwegian.json")!!
            )
        return countries.first { it.alpha3 == landAlpha3.lowercase(Locale.getDefault()) }.alpha2
    }

    private suspend fun ferdigstillJournalpost(
        enhet: String,
        journalpostId: String,
        sykmeldingId: String,
    ): String? {
        val response =
            journalpostRequest(
                HttpMethod.Patch,
                "/${journalpostId.encodeURLPathPart()}/ferdigstill",
                sykmeldingId,
                FerdigstillJournalpostRequest(journalfoerendeEnhet = enhet),
            )
        log.info("Ferdigstilt journalpost $journalpostId for sykmelding $sykmeldingId")
        return response.bodyAsText().ifEmpty { null }
    }

    private suspend inline fun <reified T> journalpostRequest(
        method: HttpMethod,
        path: String,
        sykmeldingId: String,
        body: T,
    ) =
        try {
            client.request(method, path) {
                accept(ContentType.Application.Json)
                header("Nav-Callid", sykmeldingId)
                setBody(body)
            }
        } catch (e: DownstreamException) {
            if (e.accessDenied)
                throw IkkeTilgangException("Veileder har ikke tilgang til journalpost")
            log.error("Dokarkiv $method feilet med ${e.status} for sykmelding $sykmeldingId")
            throw e
        }

    suspend fun oppdaterOgFerdigstillNasjonalJournalpost(
        journalpostId: String,
        dokumentInfoId: String? = null,
        pasientFnr: String,
        sykmeldingId: String,
        sykmelder: Sykmelder,
        navEnhet: String,
        avvist: Boolean,
        perioder: List<Periode>?,
    ): String? {
        val oppdaterJournalpostRequest =
            createOppdaterJournalpostNasjonalRequest(
                dokumentInfoId,
                pasientFnr,
                sykmelder,
                avvist,
                perioder,
            )
        oppdaterJournalpostRequest(oppdaterJournalpostRequest, sykmeldingId, journalpostId)

        return ferdigstillJournalpost(
            enhet = navEnhet,
            journalpostId = journalpostId,
            sykmeldingId = sykmeldingId,
        )
    }

    private fun createOppdaterJournalpostNasjonalRequest(
        dokumentInfoId: String?,
        pasientFnr: String,
        sykmelder: Sykmelder,
        avvist: Boolean,
        perioder: List<Periode>?,
    ): OppdaterJournalpostRequest {
        val oppdaterJournalpostRequest =
            OppdaterJournalpostRequest(
                avsenderMottaker = getAvsenderMottakerRequest(sykmelder),
                bruker = DokBruker(id = pasientFnr),
                sak = Sak(),
                tittel = createTitleNasjonal(perioder, avvist),
                dokumenter =
                    if (dokumentInfoId != null) {
                        listOf(
                            DokumentInfo(
                                dokumentInfoId = dokumentInfoId,
                                tittel = createTitleNasjonal(perioder, avvist),
                            )
                        )
                    } else {
                        null
                    },
            )
        return oppdaterJournalpostRequest
    }

    private fun padHpr(hprnummer: String?): String? {
        if (hprnummer?.length != null && hprnummer.length < 9) {
            return hprnummer.padStart(9, '0')
        }
        return hprnummer
    }

    private fun getAvsenderMottakerRequest(sykmelder: Sykmelder): AvsenderMottakerRequest {
        val hprNummer = sykmelder.hprNummer?.trimEnd()
        return AvsenderMottakerRequest(
            id = padHpr(hprNummer) ?: " ",
            navn = finnNavn(sykmelder),
            land = null,
            idType = IdType.HPRNR,
        )
    }
}

fun finnNavn(sykmelder: Sykmelder): String {
    return "${sykmelder.fornavn} ${sykmelder.etternavn}"
}

data class Country(val id: Int, val alpha2: String, val alpha3: String, val name: String)
