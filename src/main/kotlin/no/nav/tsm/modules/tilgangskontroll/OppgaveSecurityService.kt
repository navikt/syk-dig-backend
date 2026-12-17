package no.nav.tsm.modules.tilgangskontroll

import no.nav.sykdig.generated.types.Journalpost
import no.nav.sykdig.generated.types.JournalpostResult
import no.nav.sykdig.generated.types.JournalpostStatus
import no.nav.tsm.core.auth.currentUser
import no.nav.tsm.core.exceptions.IkkeTilgangException
import no.nav.tsm.core.utils.AuditLogger
import no.nav.tsm.core.utils.auditlog
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.core.utils.securelog
import no.nav.tsm.modules.nasjonal.db.models.NasjonalManuellOppgaveDAO
import no.nav.tsm.modules.nasjonal.services.NasjonalDbService
import no.nav.tsm.modules.pdl.PersonService
import no.nav.tsm.modules.saf.SafJournalpostGraphQlClient
import no.nav.tsm.modules.saf.graphql.Type
import no.nav.tsm.modules.utenlandsk.services.SykDigOppgaveService
import no.nav.tsm.modules.utenlandsk.services.UtenlandskOppgaveService

fun requireAccess(granted: Boolean) {
    if (!granted) throw IkkeTilgangException("Innlogget bruker har ikke tilgang")
}

class OppgaveSecurityService(
    private val tilgangskontrollOboClient: TilgangskontrollOboClient,
    private val sykDigOppgaveService: SykDigOppgaveService,
    private val safGraphQlClient: SafJournalpostGraphQlClient,
    private val personService: PersonService,
    private val nasjonalDbService: NasjonalDbService,
    private val sykmeldingKorrigeringGroupId: String,
    private val sykmeldingNasjonalGroupId: String,
    private val sykmeldingUtlandGroupId: String,
    private val utenlandskOppgaveService: UtenlandskOppgaveService,
) {
    companion object {
        private val securelog = securelog()
        private val auditlog = auditlog()
    }

    suspend fun hasAccessToOppgave(oppgaveId: String): Boolean {
        securelog.info("sjekker om bruker har tilgang via tilgangsmaskin på oppgave $oppgaveId")
        val oppgave = sykDigOppgaveService.getOppgave(oppgaveId)
        val navEmail = currentUser().username
        val tilgang = hasAccess(fnr = oppgave.fnr, navEmail = navEmail)
        return tilgang
    }

    suspend fun hasAccessToNasjonalOppgave(oppgaveId: String, requestPath: String): Boolean {
        val oppgave = nasjonalDbService.getOppgaveByOppgaveId(oppgaveId)
        return validateAccess(oppgave, requestPath)
    }

    suspend fun hasAccessToUtenlandskOppgave(oppgaveId: String, requestPath: String): Boolean {
        val oppgave = utenlandskOppgaveService.getDigitaiseringsoppgave((oppgaveId))
        val navEmail = currentUser().username
        val tilgang =
            (hasAccess(fnr = oppgave.oppgaveDbModel.fnr, navEmail = navEmail) &&
                hasSykmeldingUtenlandskGroupIdAccess(
                    oppgaveId = oppgaveId,
                    requestPath = requestPath,
                ))

        return tilgang
    }

    suspend fun hasAccessToNasjonalSykmelding(sykmeldingId: String, requestPath: String): Boolean {
        val oppgave = nasjonalDbService.getOppgaveBySykmeldingId(sykmeldingId)
        return sykmeldingNasjonalGroupId in currentUser().groups &&
            validateAccess(oppgave, requestPath)
    }

    private suspend fun validateAccess(
        oppgave: NasjonalManuellOppgaveDAO?,
        requestPath: String,
    ): Boolean {
        val navEmail = currentUser().username
        val fnr = oppgave?.fnr
        if (oppgave != null && fnr != null) {
            val tilgang = hasAccess(fnr = fnr, navEmail = navEmail, requestPath = requestPath)
            securelog.info(
                "Innlogget bruker: $navEmail har${if (!tilgang) " ikke" else ""} tilgang til oppgave med id ${oppgave.oppgaveId}"
            )
            auditlog.info(
                AuditLogger()
                    .createcCefMessage(
                        fnr = fnr,
                        navEmail = navEmail,
                        operation = AuditLogger.Operation.READ,
                        requestPath = requestPath,
                        permit =
                            when (tilgang) {
                                true -> AuditLogger.Permit.PERMIT
                                false -> AuditLogger.Permit.DENY
                            },
                    )
            )
            return tilgang
        }
        return false
    }

    suspend fun hasSykmeldingKorrigeringGroupIdAccess(
        oppgaveId: String,
        requestPath: String,
    ): Boolean {
        val oppgave = nasjonalDbService.getOppgaveByOppgaveId(oppgaveId)
        val navEmail = currentUser().username
        val fnr = oppgave?.fnr
        if (oppgave != null && fnr != null) {
            val tilgang =
                sykmeldingKorrigeringGroupId in currentUser().groups &&
                    hasAccess(fnr, navEmail, requestPath)
            securelog.info(
                "Innlogget bruker: $navEmail har${if (!tilgang) " ikke" else ""} tilgang korrigering tilgang til oppgave med id $oppgaveId"
            )
            if (tilgang) {
                auditlog.info(
                    AuditLogger()
                        .createcCefMessage(
                            fnr = fnr,
                            navEmail = navEmail,
                            operation = AuditLogger.Operation.READ,
                            requestPath = requestPath,
                            permit = AuditLogger.Permit.PERMIT,
                        )
                )
            }
            return tilgang
        }
        return false
    }

    suspend fun hasSykmeldingNasjonalGroupIdAccess(
        oppgaveId: String,
        requestPath: String,
    ): Boolean {
        val oppgave = nasjonalDbService.getOppgaveByOppgaveId(oppgaveId)
        val navEmail = currentUser().username
        val fnr = oppgave?.fnr

        if (oppgave != null && fnr != null) {
            val tilgang =
                sykmeldingNasjonalGroupId in currentUser().groups &&
                    hasAccess(fnr, navEmail, requestPath)
            securelog.info(
                "Innlogget bruker: $navEmail har${if (!tilgang) " ikke" else ""} tilgang til nasjonal sykmelding med oppgave id $oppgaveId"
            )
            if (tilgang) {
                auditlog.info(
                    AuditLogger()
                        .createcCefMessage(
                            fnr = fnr,
                            navEmail = navEmail,
                            operation = AuditLogger.Operation.READ,
                            requestPath = requestPath,
                            permit = AuditLogger.Permit.PERMIT,
                        )
                )
            }
            return tilgang
        }
        return false
    }

    suspend fun hasSykmeldingUtenlandskGroupIdAccess(
        oppgaveId: String,
        requestPath: String,
    ): Boolean {
        securelog.info("oppgaveId er: $oppgaveId")
        val oppgave = utenlandskOppgaveService.getDigitaiseringsoppgave(oppgaveId)
        val navEmail = currentUser().username
        val fnr = oppgave.oppgaveDbModel.fnr

        val tilgang = sykmeldingUtlandGroupId in currentUser().groups

        securelog.info(
            "Innlogget bruker: $navEmail har${if (!tilgang) " ikke" else ""} tilgang til utenlandsk oppgave med id $oppgaveId"
        )
        if (tilgang) {
            auditlog.info(
                AuditLogger()
                    .createcCefMessage(
                        fnr = fnr,
                        navEmail = navEmail,
                        operation = AuditLogger.Operation.READ,
                        requestPath = requestPath,
                        permit = AuditLogger.Permit.PERMIT,
                    )
            )
        }
        return tilgang
    }

    suspend fun hasAccessToUtenlandskSykmelding(sykmeldingId: String): Boolean {
        val navEmail = currentUser().username
        val tilgang = sykmeldingUtlandGroupId in currentUser().groups
        securelog.info(
            "Innlogget bruker: $navEmail har${if (!tilgang) "  ikke" else ""} tilgang til utenlandsk sykmelding med id $sykmeldingId"
        )
        return tilgang
    }

    suspend fun hasAccessToJournalpost(journalpostResult: JournalpostResult): Boolean {
        return when (journalpostResult) {
            is Journalpost ->
                hasAccess(fnr = journalpostResult.fnr, navEmail = currentUser().username)
            is JournalpostStatus -> true
            else -> false
        }
    }

    suspend fun hasAccessToJournalpostId(journalpostId: String): Boolean {
        val journalpost = safGraphQlClient.getJournalpost(journalpostId)
        securelog.info(
            "journalpostid $journalpostId ble hentet: ${jsonMapper.writeValueAsString(journalpost)}"
        )

        val id =
            when (journalpost.journalpost?.bruker?.type) {
                Type.ORGNR -> null
                else -> journalpost.journalpost?.bruker?.id
            }

        if (id == null) {
            securelog.info("Fant ikke id i journalpost: $journalpostId")
            return false
        }

        val fnr = personService.getPerson(id, journalpostId).fnr

        val navEmail = currentUser().username
        val tilgang = hasAccess(fnr = fnr, navEmail = navEmail)
        securelog.info(
            "Innlogget bruker: $navEmail har${if (!tilgang) " ikke" else ""} til journalpost med id $journalpostId"
        )
        return tilgang
    }

    private suspend fun hasAccess(
        fnr: String,
        navEmail: String,
        requestPath: String = "/api/graphql",
    ): Boolean {
        val tilgang = tilgangskontrollOboClient.sjekkTilgangVeileder(fnr)

        securelog.info(
            "sjekker tilgang via tilgangskontroll bruker: $navEmail har${if (!tilgang) " ikke" else ""} tilgang til requestPath med id $requestPath"
        )

        if (tilgang) {
            auditlog.info(
                AuditLogger()
                    .createcCefMessage(
                        fnr = fnr,
                        navEmail = navEmail,
                        operation = AuditLogger.Operation.READ,
                        requestPath = requestPath,
                        permit = AuditLogger.Permit.PERMIT,
                    )
            )
        }

        return tilgang
    }
}
