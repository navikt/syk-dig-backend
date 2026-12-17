package no.nav.tsm.modules.utenlandsk.api

import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract
import no.nav.sykdig.generated.types.Avvisingsgrunn
import no.nav.sykdig.generated.types.DiagnoseInput
import no.nav.sykdig.generated.types.DigitaliseringsoppgaveResult
import no.nav.sykdig.generated.types.DigitaliseringsoppgaveStatus
import no.nav.sykdig.generated.types.DigitaliseringsoppgaveStatusEnum
import no.nav.sykdig.generated.types.DigitalisertSykmeldingResult
import no.nav.sykdig.generated.types.OppdatertSykmeldingStatus
import no.nav.sykdig.generated.types.OppdatertSykmeldingStatusEnum
import no.nav.sykdig.generated.types.SykmeldingUnderArbeidStatus
import no.nav.sykdig.generated.types.SykmeldingUnderArbeidValues
import no.nav.tsm.core.auth.currentUser
import no.nav.tsm.core.exceptions.ClientException
import no.nav.tsm.core.exceptions.NoOppgaveException
import no.nav.tsm.core.utils.applog
import no.nav.tsm.core.utils.toOffsetDateTimeAtNoon
import no.nav.tsm.core.utils.validateDiagnose
import no.nav.tsm.modules.tilgangskontroll.OppgaveSecurityService
import no.nav.tsm.modules.tilgangskontroll.requireAccess
import no.nav.tsm.modules.utenlandsk.domain.FerdistilltRegisterOppgaveValues
import no.nav.tsm.modules.utenlandsk.domain.RegisterOppgaveValues
import no.nav.tsm.modules.utenlandsk.domain.UferdigRegisterOppgaveValues
import no.nav.tsm.modules.utenlandsk.mapping.mapToDigitaliseringsoppgave
import no.nav.tsm.modules.utenlandsk.mapping.mapToDigitalisertSykmelding
import no.nav.tsm.modules.utenlandsk.services.UtenlandskOppgaveService

class UtenlandskOppgaveDataFetcher(
    private val utenlandskOppgaveService: UtenlandskOppgaveService,
    private val security: OppgaveSecurityService,
) {
    companion object {
        private val log = applog()
    }

    suspend fun getDigitalisertSykmelding(sykmeldingId: String): DigitalisertSykmeldingResult {
        requireAccess(security.hasAccessToUtenlandskSykmelding(sykmeldingId))
        val oppgave = utenlandskOppgaveService.getDigitalisertSykmelding(sykmeldingId)
        val state = utenlandskOppgaveService.checkOppgaveState(oppgave.oppgaveDbModel)
        if (state != OppdatertSykmeldingStatusEnum.FERDIGSTILT) {
            return OppdatertSykmeldingStatus(sykmeldingId, state)
        }
        return mapToDigitalisertSykmelding(oppgave)
    }

    suspend fun getOppgave(oppgaveId: String): DigitaliseringsoppgaveResult {
        try {
            requireAccess(security.hasAccessToUtenlandskOppgave(oppgaveId, "/oppgave"))
            val oppgave = utenlandskOppgaveService.getDigitaiseringsoppgave(oppgaveId)

            if (oppgave.oppgaveDbModel.tilbakeTilGosys) {
                log.info(
                    "Oppgave med $oppgaveId er markert som tilbake til Gosys, returnerer status IKKE_EN_SYKMELDING"
                )

                return DigitaliseringsoppgaveStatus(
                    oppgaveId = oppgaveId,
                    status = DigitaliseringsoppgaveStatusEnum.IKKE_EN_SYKMELDING,
                )
            } else if (oppgave.oppgaveDbModel.ferdigstilt != null) {
                log.info(
                    "Oppgave med $oppgaveId er markert som ferdigstilt, returnerer status FERDIGSTILT"
                )

                return DigitaliseringsoppgaveStatus(
                    oppgaveId = oppgaveId,
                    status = DigitaliseringsoppgaveStatusEnum.FERDIGSTILT,
                )
            }

            log.info("Oppgave med $oppgaveId er ikke ferdigstilt, returnerer oppgave")
            return mapToDigitaliseringsoppgave(oppgave)
        } catch (error: NoOppgaveException) {
            log.info("Fant ikke oppgave med id $oppgaveId", error)
            return DigitaliseringsoppgaveStatus(
                oppgaveId = oppgaveId,
                status = DigitaliseringsoppgaveStatusEnum.FINNES_IKKE,
            )
        }
    }

    suspend fun oppdaterSykmelding(
        sykmeldingId: String,
        values: SykmeldingUnderArbeidValues,
    ): OppdatertSykmeldingStatus {
        requireAccess(security.hasAccessToUtenlandskSykmelding(sykmeldingId))
        log.info("update sykmelding $sykmeldingId")
        val navEmail = currentUser().username
        val ferdistilltRegisterOppgaveValues = validateRegisterOppgaveValues(values)
        return utenlandskOppgaveService.oppdaterDigitalisertSykmelding(
            sykmeldingId = sykmeldingId,
            values = ferdistilltRegisterOppgaveValues,
            navEmail = navEmail,
        )
    }

    suspend fun lagreOppgave(
        oppgaveId: String,
        enhetId: String,
        values: SykmeldingUnderArbeidValues,
        status: SykmeldingUnderArbeidStatus,
    ): DigitaliseringsoppgaveResult {
        requireAccess(security.hasAccessToUtenlandskOppgave(oppgaveId, "/lagre"))
        val navEmail = currentUser().username
        when (status) {
            SykmeldingUnderArbeidStatus.FERDIGSTILT -> {
                val ferdistilltRegisterOppgaveValues = validateRegisterOppgaveValues(values)
                utenlandskOppgaveService
                    .ferdigstillOppgave(
                        oppgaveId = oppgaveId,
                        navEpost = navEmail,
                        values = ferdistilltRegisterOppgaveValues,
                        enhetId = enhetId,
                    )
                    .also { log.info("Ferdigstilt oppgave med id $oppgaveId") }

                return DigitaliseringsoppgaveStatus(
                    oppgaveId = oppgaveId,
                    status = DigitaliseringsoppgaveStatusEnum.FERDIGSTILT,
                )
            }

            SykmeldingUnderArbeidStatus.UNDER_ARBEID -> {
                val uferdigRegisterOppgaveValues = uferdigRegisterOppgaveValues(values)
                utenlandskOppgaveService
                    .updateOppgave(
                        oppgaveId = oppgaveId,
                        values = uferdigRegisterOppgaveValues,
                        navEpost = navEmail,
                    )
                    .also { log.info("Lagret oppgave med id $oppgaveId") }

                return mapToDigitaliseringsoppgave(
                    utenlandskOppgaveService.getDigitaiseringsoppgave(oppgaveId)
                )
            }
        }
    }

    suspend fun oppgaveTilbakeTilGosys(
        oppgaveId: String,
        navEnhet: String,
    ): DigitaliseringsoppgaveStatus {
        requireAccess(security.hasAccessToUtenlandskOppgave(oppgaveId, "/oppgaveTilbakeTilGosys"))
        val user = currentUser()
        utenlandskOppgaveService.ferdigstillOppgaveSendTilGosys(
            oppgaveId = oppgaveId,
            navEnhet = navEnhet,
            navIdent = user.navIdent,
            navEpost = user.username,
        )

        return DigitaliseringsoppgaveStatus(
            oppgaveId = oppgaveId,
            status = DigitaliseringsoppgaveStatusEnum.IKKE_EN_SYKMELDING,
        )
    }

    suspend fun avvis(
        oppgaveId: String,
        avvisningsgrunn: Avvisingsgrunn,
        enhetId: String,
        avvisningsgrunnAnnet: String?,
    ): DigitaliseringsoppgaveStatus {
        requireAccess(security.hasAccessToUtenlandskOppgave(oppgaveId, "/avist"))
        val user = currentUser()

        utenlandskOppgaveService.avvisOppgave(
            oppgaveId = oppgaveId,
            navIdent = user.navIdent,
            navEpost = user.username,
            enhetId = enhetId,
            avvisningsgrunn = avvisningsgrunn,
            avvisningsgrunnAnnet = avvisningsgrunnAnnet,
        )

        return DigitaliseringsoppgaveStatus(
            oppgaveId = oppgaveId,
            status = DigitaliseringsoppgaveStatusEnum.AVVIST,
        )
    }
}

private fun validateRegisterOppgaveValues(
    values: SykmeldingUnderArbeidValues
): FerdistilltRegisterOppgaveValues {
    val behandletTidspunkt = values.behandletTidspunkt.toOffsetDateTimeAtNoon()
    requireNotEmptyOrNull(values.fnrPasient) { "Fødselsnummer til pasient må være satt" }
    requireNotEmptyOrNull(behandletTidspunkt) { "Tidspunkt for behandling må være satt" }
    requireNotEmptyOrNull(values.skrevetLand) { "Landet sykmeldingen er skrevet må være satt" }
    requireNotEmptyOrNull(values.perioder) { "Sykmeldingsperioder må være satt" }
    requireNotEmptyOrNull(values.hovedDiagnose) { "Hoveddiagnose må være satt" }
    requireNotEmptyOrNull(values.biDiagnoser) { "Bidiagnoser må være satt" }

    validateHovedDiagnose(values.hovedDiagnose)
    validateBiDiagnoser(values.biDiagnoser)

    return FerdistilltRegisterOppgaveValues(
        fnrPasient = values.fnrPasient,
        behandletTidspunkt = behandletTidspunkt,
        skrevetLand = values.skrevetLand,
        perioder = values.perioder,
        hovedDiagnose = values.hovedDiagnose,
        biDiagnoser = values.biDiagnoser,
        folkeRegistertAdresseErBrakkeEllerTilsvarende =
            values.folkeRegistertAdresseErBrakkeEllerTilsvarende,
        erAdresseUtland = values.erAdresseUtland,
    )
}

private fun validateHovedDiagnose(hovedDiagnose: DiagnoseInput?) {
    if (hovedDiagnose != null) {
        validateDiagnose(hovedDiagnose)
    }
}

private fun validateBiDiagnoser(biDiagnoser: List<DiagnoseInput>?) {
    if (!biDiagnoser.isNullOrEmpty()) {
        biDiagnoser.forEach { biDiagnose -> validateDiagnose(biDiagnose) }
    }
}

private fun uferdigRegisterOppgaveValues(
    sykmeldingUnderArbeidValues: SykmeldingUnderArbeidValues
): RegisterOppgaveValues {
    return UferdigRegisterOppgaveValues(
        fnrPasient = sykmeldingUnderArbeidValues.fnrPasient,
        behandletTidspunkt =
            sykmeldingUnderArbeidValues.behandletTidspunkt.toOffsetDateTimeAtNoon(),
        skrevetLand = sykmeldingUnderArbeidValues.skrevetLand,
        perioder = sykmeldingUnderArbeidValues.perioder,
        hovedDiagnose = sykmeldingUnderArbeidValues.hovedDiagnose,
        biDiagnoser = sykmeldingUnderArbeidValues.biDiagnoser,
        folkeRegistertAdresseErBrakkeEllerTilsvarende =
            sykmeldingUnderArbeidValues.folkeRegistertAdresseErBrakkeEllerTilsvarende,
        erAdresseUtland = sykmeldingUnderArbeidValues.erAdresseUtland,
    )
}

@OptIn(ExperimentalContracts::class)
inline fun <T : Any> requireNotEmptyOrNull(value: T?, lazyMessage: () -> Any): T {
    contract { returns() implies (value != null) }

    when {
        value is String && value.isEmpty() -> {
            throw ClientException(lazyMessage().toString())
        }

        value == null -> {
            val message = lazyMessage()
            throw ClientException(message.toString())
        }

        else -> {
            return value
        }
    }
}
