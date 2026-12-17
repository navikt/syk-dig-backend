package no.nav.tsm.core.utils

import no.nav.tsm.core.common.JournalpostReferanse

fun getLoggingMeta(sykmeldingId: String, oppgave: JournalpostReferanse?) =
    LoggingMeta(
        mottakId = sykmeldingId,
        journalpostId = oppgave?.journalpostId,
        dokumentInfoId = oppgave?.dokumentInfoId,
        msgId = sykmeldingId,
        sykmeldingId = sykmeldingId,
    )
