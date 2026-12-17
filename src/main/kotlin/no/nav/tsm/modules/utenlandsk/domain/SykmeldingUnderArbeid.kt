package no.nav.tsm.modules.utenlandsk.domain

import java.time.LocalDateTime
import no.nav.tsm.core.common.UtenlandskSykmelding

data class SykmeldingUnderArbeid(
    val sykmelding: SDSykmelding,
    var fnrPasient: String,
    val fnrLege: String?,
    val legeHprNr: String?,
    val navLogId: String,
    val msgId: String,
    val legekontorOrgNr: String?,
    val legekontorHerId: String?,
    val legekontorOrgName: String?,
    val mottattDato: LocalDateTime?,
    var utenlandskSykmelding: UtenlandskSykmelding?,
)
