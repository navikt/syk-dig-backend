package no.nav.tsm.modules.nasjonal.api

import io.opentelemetry.instrumentation.annotations.WithSpan
import java.util.UUID
import no.nav.sykdig.generated.types.*
import no.nav.tsm.core.exceptions.ClientException
import no.nav.tsm.core.exceptions.IkkeTilgangException
import no.nav.tsm.core.exceptions.SykmelderNotFoundException
import no.nav.tsm.core.utils.applog
import no.nav.tsm.core.utils.securelog
import no.nav.tsm.modules.nasjonal.helsenett.SykmelderService
import no.nav.tsm.modules.nasjonal.mapping.mapSykmelder
import no.nav.tsm.modules.nasjonal.mapping.mapToNasjonalOppgave
import no.nav.tsm.modules.nasjonal.mapping.mapToSmRegistreringManuell
import no.nav.tsm.modules.nasjonal.services.NasjonalDbService
import no.nav.tsm.modules.nasjonal.services.NasjonalOppgaveService
import no.nav.tsm.modules.nasjonal.services.PasientNavnService
import no.nav.tsm.modules.tilgangskontroll.OppgaveSecurityService
import no.nav.tsm.modules.tilgangskontroll.requireAccess

class NasjonalOppgaveDataFetcher(
    private val nasjonalDbService: NasjonalDbService,
    private val nasjonalOppgaveService: NasjonalOppgaveService,
    private val oppgaveSecurityService: OppgaveSecurityService,
    private val pasientNavnService: PasientNavnService,
    private val sykmelderService: SykmelderService,
) {

    companion object {
        val log = applog()
        val securelog = securelog()
    }

    @WithSpan
    suspend fun getNasjonalOppgave(oppgaveId: String): NasjonalOppgaveResult {
        requireAccess(
            oppgaveSecurityService.hasAccessToNasjonalOppgave(
                oppgaveId,
                "/dgs/nasjonal/oppgave/{oppgaveId}",
            )
        )
        log.info("Henter najsonal oppgave med id $oppgaveId")
        val oppgave = nasjonalDbService.getOppgaveByOppgaveId(oppgaveId)
        if (oppgave != null) {
            if (oppgave.ferdigstilt) {
                log.info("Oppgave med id $oppgaveId er allerede ferdigstilt")
                return NasjonalOppgaveStatus(oppgaveId, NasjonalOppgaveStatusEnum.FERDIGSTILT)
            }
            requireNotNull(oppgave.fnr)
            val sykmelderFnr = oppgave.papirSmRegistrering.behandler?.fnr
            requireNotNull(sykmelderFnr)
            return mapToNasjonalOppgave(oppgave)
        }
        return NasjonalOppgaveStatus(oppgaveId, NasjonalOppgaveStatusEnum.FINNES_IKKE)
    }

    @WithSpan
    suspend fun getFerdigstiltNasjonalOppgave(sykmeldingId: String): NasjonalSykmeldingResult {
        requireAccess(
            oppgaveSecurityService.hasAccessToNasjonalSykmelding(
                sykmeldingId,
                "/dgs/nasjonal/sykmelding/{sykmeldingId}/ferdigstilt",
            )
        )
        val oppgave = nasjonalDbService.getOppgaveBySykmeldingId(sykmeldingId)
        if (oppgave != null) {
            if (!oppgave.ferdigstilt) {
                log.info("Oppgave med sykmeldingId $sykmeldingId er ikke ferdigstilt")
                return NasjonalSykmeldingStatus(
                    sykmeldingId,
                    NasjonalOppdatertSykmeldingStatusEnum.IKKE_FERDIGSTILT,
                )
            }
            requireNotNull(oppgave.fnr)
            val sykmelderFnr = oppgave.papirSmRegistrering.behandler?.fnr
            requireNotNull(sykmelderFnr)
            return mapToNasjonalOppgave(oppgave)
        }
        return NasjonalSykmeldingStatus(
            sykmeldingId,
            NasjonalOppdatertSykmeldingStatusEnum.FINNES_IKKE,
        )
    }

    @WithSpan
    suspend fun lagreNasjonalOppgave(
        oppgaveId: String,
        navEnhet: String,
        sykmeldingValues: NasjonalSykmeldingValues,
        status: SykmeldingUnderArbeidStatus,
    ): LagreOppgaveResult {
        val callId = UUID.randomUUID().toString()

        when (status) {
            SykmeldingUnderArbeidStatus.UNDER_ARBEID -> {
                if (
                    (oppgaveSecurityService.hasAccessToNasjonalOppgave(
                        oppgaveId,
                        "/dgs/nasjonal/oppgave/{oppgaveId}/send",
                    )) &&
                        (oppgaveSecurityService.hasSykmeldingNasjonalGroupIdAccess(
                            oppgaveId,
                            "/dgs/nasjonal/oppgave/{oppgaveId}/send",
                        ))
                ) {
                    val ferdigstiltSykmeldingValues = mapToSmRegistreringManuell(sykmeldingValues)
                    return nasjonalOppgaveService
                        .sendOppgave(ferdigstiltSykmeldingValues, navEnhet, callId, oppgaveId)
                        .also {
                            log.info("Registrert nasjonal sykmelding med oppgaveId $oppgaveId")
                        }
                } else {
                    log.warn(
                        "Veileder har ikke tilgang til å registrere oppgave med oppgaveId $oppgaveId"
                    )
                    throw IkkeTilgangException(
                        "Veileder har ikke tilgang til å registrere oppgave med oppgaveId $oppgaveId, status: $status"
                    )
                }
            }

            SykmeldingUnderArbeidStatus.FERDIGSTILT -> {
                if (
                    oppgaveSecurityService.hasSykmeldingKorrigeringGroupIdAccess(
                        oppgaveId,
                        "/dgs/nasjonal/sykmelding/korriger",
                    )
                ) {
                    val oppdatertSykmeldingValues = mapToSmRegistreringManuell(sykmeldingValues)
                    return nasjonalOppgaveService
                        .korrigerSykmeldingMedOppgaveId(
                            oppgaveId,
                            navEnhet,
                            callId,
                            oppdatertSykmeldingValues,
                        )
                        .also { log.info("Korrigert nasjonal sykmelding med oppgaveId $oppgaveId") }
                } else {
                    log.warn(
                        "Veileder har ikke tilgang til å korriger sykmelding med oppgaveId $oppgaveId"
                    )
                    throw IkkeTilgangException(
                        "Veileder har ikke tilgang til å korriger sykmelding med oppgaveId $oppgaveId"
                    )
                }
            }
        }
    }

    suspend fun getPasientNavn(fnr: String): Navn {
        val callId = UUID.randomUUID().toString()
        log.info("Henter person med callId $callId")

        val personNavn = pasientNavnService.getPersonNavn(id = fnr, callId = callId)
        return personNavn
    }

    suspend fun getSykmelder(hprNummer: String): Sykmelder? {
        val hpr = hprNummer.trim()
        if (hpr.isBlank() || !hpr.all { it.isDigit() }) {
            log.info("Ugyldig path parameter: hprNummer")
            securelog.info("Ugyldig path parameter: hprNummer: $hpr")
            throw ClientException("Ugyldig path parameter: hprNummer")
        }
        val callId = UUID.randomUUID().toString()
        securelog.info("Henter sykmelder med callId $callId and hprNummer = $hpr")
        try {
            val sykmelder = sykmelderService.getSykmelder(hpr, callId)
            return mapSykmelder(sykmelder)
        } catch (_: SykmelderNotFoundException) {
            return null
        }
    }

    @WithSpan
    suspend fun sendOppgaveTilGosys(
        oppgaveId: String,
        navEnhet: String,
    ): LagreNasjonalOppgaveStatus {
        if (oppgaveId.isBlank()) {
            log.info("Mangler oppgaveId for å kunne sende nasjonal oppgave til Gosys")
            throw ClientException("Mangler oppgaveId for å kunne sende nasjonal oppgave til Gosys")
        }
        requireAccess(
            oppgaveSecurityService.hasAccessToNasjonalOppgave(
                oppgaveId,
                "/dgs/oppgave/{oppgaveId}/tilgosys",
            )
        )
        log.info("Sender nasjonal oppgave med id $oppgaveId fra $navEnhet til Gosys")
        nasjonalOppgaveService.oppgaveTilGosys(oppgaveId, navEnhet)
        return LagreNasjonalOppgaveStatus(
            oppgaveId = oppgaveId,
            status = LagreNasjonalOppgaveStatusEnum.IKKE_EN_SYKMELDING,
        )
    }

    @WithSpan
    suspend fun avvisOppgave(
        oppgaveId: String,
        avvisningsgrunn: String?,
        navEnhet: String,
    ): LagreNasjonalOppgaveStatus {
        requireAccess(
            oppgaveSecurityService.hasAccessToNasjonalOppgave(
                oppgaveId,
                "/dgs/oppgave/{oppgaveId}/avvis",
            )
        )
        log.info("Forsøker å avvise nasjonal oppgave med oppgaveId: $oppgaveId")
        return nasjonalOppgaveService.avvisOppgave(oppgaveId, avvisningsgrunn, navEnhet)
    }
}
