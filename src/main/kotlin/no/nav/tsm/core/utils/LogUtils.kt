package no.nav.tsm.core.utils

import no.nav.tsm.modules.nasjonal.db.models.NasjonalManuellOppgaveDAO
import no.nav.tsm.modules.nasjonal.domain.PapirSmRegistering
import no.nav.tsm.modules.utenlandsk.domain.OppgaveDbModel

fun getLoggingMeta(sykmeldingId: String, oppgave: Any?): LoggingMeta {
    return when (oppgave) {
        is OppgaveDbModel ->
            LoggingMeta(
                mottakId = sykmeldingId,
                dokumentInfoId = oppgave.dokumentInfoId,
                msgId = sykmeldingId,
                sykmeldingId = sykmeldingId,
                journalpostId = oppgave.journalpostId,
            )
        is NasjonalManuellOppgaveDAO ->
            LoggingMeta(
                mottakId = sykmeldingId,
                dokumentInfoId = oppgave.dokumentInfoId,
                msgId = sykmeldingId,
                sykmeldingId = sykmeldingId,
                journalpostId = oppgave.journalpostId,
            )
        is PapirSmRegistering ->
            LoggingMeta(
                mottakId = sykmeldingId,
                dokumentInfoId = oppgave.dokumentInfoId,
                msgId = sykmeldingId,
                sykmeldingId = sykmeldingId,
                journalpostId = oppgave.journalpostId,
            )
        else ->
            LoggingMeta(
                mottakId = sykmeldingId,
                dokumentInfoId = null,
                msgId = sykmeldingId,
                sykmeldingId = sykmeldingId,
                journalpostId = null,
            )
    }
}
