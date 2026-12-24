package no.nav.tsm.modules.utenlandsk.kafka

import no.nav.tsm.ktor.logger

class OppgaveListener(private val mottaOppgaverFraKafka: MottaOppgaverFraKafka) {
    private val log = logger()

    suspend fun onRecord(oppgaveRecord: OppgaveKafkaAivenRecord) {
        try {
            val isOppgaveOpprettet =
                oppgaveRecord.hendelse.hendelsestype == Hendelsestype.OPPGAVE_OPPRETTET
            val isValidTema = oppgaveRecord.oppgave.kategorisering.tema in listOf("SYM", "SYK")
            val isCorrectBehandlingstype =
                oppgaveRecord.oppgave.kategorisering.behandlingstype == "ae0106"
            val isCorrectOppgavetype = oppgaveRecord.oppgave.kategorisering.oppgavetype == "JFR"
            val hasValidBruker =
                oppgaveRecord.oppgave.bruker != null &&
                    oppgaveRecord.oppgave.bruker.identType == IdentType.FOLKEREGISTERIDENT

            val isValidOppgave =
                isOppgaveOpprettet &&
                    isValidTema &&
                    isCorrectBehandlingstype &&
                    isCorrectOppgavetype &&
                    hasValidBruker

            if (isValidOppgave) {
                mottaOppgaverFraKafka.behandleOppgave(oppgaveRecord)
            }
        } catch (e: Exception) {
            log.error(
                "Feil ved oppretting av oppgave med oppgaveId: ${oppgaveRecord.oppgave.oppgaveId}",
                e,
            )
            throw e
        }
    }
}
