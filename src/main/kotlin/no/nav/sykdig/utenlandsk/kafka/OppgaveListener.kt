package no.nav.sykdig.utenlandsk.kafka

import no.nav.sykdig.shared.applog
import no.nav.sykdig.shared.jsonMapper
import org.apache.kafka.clients.consumer.ConsumerRecord
import tools.jackson.module.kotlin.readValue

class OppgaveListener(val mottaOppgaverFraKafka: MottaOppgaverFraKafka) {
    val logger = applog()

    suspend fun listen(cr: ConsumerRecord<String, String>) {
        val oppgaveRecord: OppgaveKafkaAivenRecord = jsonMapper.readValue(cr.value())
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
            logger.error(
                "Feil ved oppretting av oppgave med oppgaveId: ${oppgaveRecord.oppgave.oppgaveId}",
                e,
            )
            throw e
        }
    }
}
