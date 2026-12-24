package no.nav.tsm.modules.utenlandsk.db

import java.sql.ResultSet
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import no.nav.sykdig.generated.types.Avvisingsgrunn
import no.nav.sykdig.generated.types.PeriodeInput
import no.nav.sykdig.generated.types.PeriodeType
import no.nav.tsm.core.common.AktivitetIkkeMulig
import no.nav.tsm.core.common.Diagnose
import no.nav.tsm.core.common.Gradert
import no.nav.tsm.core.common.MedisinskVurdering
import no.nav.tsm.core.common.Periode
import no.nav.tsm.core.common.UtenlandskSykmelding
import no.nav.tsm.core.db.Database
import no.nav.tsm.core.db.toPGObject
import no.nav.tsm.core.utils.applog
import no.nav.tsm.core.utils.getDiagnoseText
import no.nav.tsm.core.utils.jsonMapper
import no.nav.tsm.modules.utenlandsk.domain.DokumentDbModel
import no.nav.tsm.modules.utenlandsk.domain.OppgaveDbModel
import no.nav.tsm.modules.utenlandsk.domain.RegisterOppgaveValues
import no.nav.tsm.modules.utenlandsk.domain.SDSykmelding
import no.nav.tsm.modules.utenlandsk.domain.SykmeldingUnderArbeid
import tools.jackson.module.kotlin.readValue

class OppgaveRepository(private val db: Database) {
    suspend fun lagreOppgave(digitaliseringsoppgave: OppgaveDbModel) =
        db.transaction {
            db.update(
                """
            INSERT INTO oppgave(oppgave_id, fnr, journalpost_id, dokumentinfo_id, opprettet, ferdigstilt, dokumenter, source)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (oppgave_id) DO NOTHING
            """,
                digitaliseringsoppgave.oppgaveId,
                digitaliseringsoppgave.fnr,
                digitaliseringsoppgave.journalpostId,
                digitaliseringsoppgave.dokumentInfoId,
                digitaliseringsoppgave.opprettet,
                digitaliseringsoppgave.ferdigstilt,
                digitaliseringsoppgave.dokumenter.toPGObject(),
                digitaliseringsoppgave.source,
            )
            db.update(
                """
            INSERT INTO sykmelding(sykmelding_id, oppgave_id, type, sykmelding, endret_av, timestamp)
            VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (sykmelding_id, timestamp) DO NOTHING
            """,
                digitaliseringsoppgave.sykmeldingId.toString(),
                digitaliseringsoppgave.oppgaveId,
                digitaliseringsoppgave.type,
                digitaliseringsoppgave.sykmelding?.toPGObject(),
                digitaliseringsoppgave.endretAv,
                digitaliseringsoppgave.timestamp,
            )
        }

    private val selectOppgave =
        """
        SELECT o.*, s.sykmelding_id, s.type, s.sykmelding, s.endret_av, s.timestamp
        FROM oppgave o INNER JOIN sykmelding s ON o.oppgave_id = s.oppgave_id
    """

    suspend fun getOppgaveBySykmeldingId(sykmeldingId: String): OppgaveDbModel? =
        db.query(
                "$selectOppgave WHERE s.sykmelding_id = ? ORDER BY s.timestamp DESC LIMIT 1",
                sykmeldingId,
            ) {
                it.toDigitaliseringsoppgave()
            }
            .firstOrNull()

    suspend fun getOppgave(oppgaveId: String): OppgaveDbModel? =
        db.query(
                "$selectOppgave WHERE o.oppgave_id = ? ORDER BY s.timestamp DESC LIMIT 1",
                oppgaveId,
            ) {
                it.toDigitaliseringsoppgave()
            }
            .firstOrNull()

    suspend fun updateOppgave(
        oppgave: OppgaveDbModel,
        sykmelding: SykmeldingUnderArbeid,
        navEpost: String,
        ferdigstilles: Boolean,
    ) =
        db.transaction {
            if (ferdigstilles) {
                db.update(
                    "UPDATE oppgave SET ferdigstilt = ? WHERE oppgave_id = ?",
                    OffsetDateTime.now(),
                    oppgave.oppgaveId,
                )
            }
            updateSykmelding(oppgave, navEpost, sykmelding)
        }

    suspend fun updateSykmelding(
        oppgave: OppgaveDbModel,
        navEpost: String,
        sykmelding: SykmeldingUnderArbeid?,
    ) {
        db.update(
            """
            INSERT INTO sykmelding(sykmelding_id, oppgave_id, type, sykmelding, endret_av, timestamp)
            VALUES (?, ?, ?, ?, ?, ?)
            """,
            oppgave.sykmeldingId.toString(),
            oppgave.oppgaveId,
            oppgave.type,
            sykmelding?.toPGObject(),
            navEpost,
            OffsetDateTime.now(),
        )
    }

    suspend fun ferdigstillOppgaveGosys(
        oppgave: OppgaveDbModel,
        navEpost: String,
        sykmelding: SykmeldingUnderArbeid?,
    ) =
        db.transaction {
            updateSykmelding(oppgave, navEpost, sykmelding)
            db.update(
                "UPDATE oppgave SET ferdigstilt = ?, tilbake_til_gosys = true WHERE oppgave_id = ?",
                OffsetDateTime.now(),
                oppgave.oppgaveId,
            )
        }

    suspend fun ferdigstillAvvistOppgave(
        oppgave: OppgaveDbModel,
        navEpost: String,
        sykmelding: SykmeldingUnderArbeid?,
        avvisningsgrunn: Avvisingsgrunn,
    ) =
        db.transaction {
            updateSykmelding(oppgave, navEpost, sykmelding)
            db.update(
                "UPDATE oppgave SET ferdigstilt = ?, avvisings_grunn = ? WHERE oppgave_id = ?",
                OffsetDateTime.now(),
                avvisningsgrunn.name,
                oppgave.oppgaveId,
            )
        }

    suspend fun getLastSykmelding(oppgaveId: String): SykmeldingUnderArbeid? =
        db.query(
                "SELECT sykmelding FROM sykmelding WHERE oppgave_id = ? ORDER BY timestamp DESC LIMIT 1",
                oppgaveId,
            ) {
                it.toSykmeldingUnderArbeid()
            }
            .firstOrNull()

    suspend fun updateDocuments(oppgaveId: String, dokumenter: List<DokumentDbModel>) {
        db.update(
            "UPDATE oppgave SET dokumenter = ? WHERE oppgave_id = ?",
            dokumenter.toPGObject(),
            oppgaveId,
        )
    }
}

fun toSykmelding(oppgave: OppgaveDbModel, values: RegisterOppgaveValues): SykmeldingUnderArbeid {
    val sykmeldingsId = oppgave.sykmeldingId.toString()
    if (oppgave.sykmelding == null) {
        val msgId = UUID.randomUUID().toString()
        return SykmeldingUnderArbeid(
            sykmelding =
                SDSykmelding(
                    id = sykmeldingsId,
                    msgId = msgId,
                    medisinskVurdering = values.mapToMedisinskVurdering(),
                    arbeidsgiver = null,
                    perioder = values.perioder.mapToPerioder(),
                    prognose = null,
                    utdypendeOpplysninger = null,
                    tiltakArbeidsplassen = null,
                    tiltakNAV = null,
                    andreTiltak = null,
                    meldingTilNAV = null,
                    meldingTilArbeidsgiver = null,
                    kontaktMedPasient = null,
                    behandletTidspunkt = values.behandletTidspunkt,
                    behandler = null,
                    syketilfelleStartDato = null,
                ),
            fnrPasient = values.fnrPasient,
            fnrLege = null,
            legeHprNr = null,
            navLogId = UUID.randomUUID().toString(),
            msgId = msgId,
            legekontorOrgNr = null,
            legekontorHerId = null,
            legekontorOrgName = null,
            mottattDato = null,
            utenlandskSykmelding = toUtenlandskSykmelding(values, sykmeldingsId),
        )
    } else {
        val sykmelding: SykmeldingUnderArbeid = oppgave.sykmelding
        sykmelding.sykmelding.medisinskVurdering = values.mapToMedisinskVurdering()
        sykmelding.sykmelding.perioder = values.perioder.mapToPerioder()
        sykmelding.sykmelding.behandletTidspunkt = values.behandletTidspunkt
        sykmelding.fnrPasient = values.fnrPasient
        sykmelding.utenlandskSykmelding = toUtenlandskSykmelding(values, sykmeldingsId)
        return sykmelding
    }
}

private fun toUtenlandskSykmelding(
    values: RegisterOppgaveValues,
    sykmeldingsId: String,
): UtenlandskSykmelding? {
    val log = applog(OppgaveRepository::class.java.toString())
    log.info(
        "folkeRegistertAdresseErBrakkeEllerTilsvarende: {}, og skrevetLand {}, og erAdresseUtland: {} \n med sykmeldingsId={}",
        values.folkeRegistertAdresseErBrakkeEllerTilsvarende,
        values.skrevetLand,
        values.erAdresseUtland,
        sykmeldingsId,
    )
    return values.skrevetLand?.let { skrevetLand ->
        UtenlandskSykmelding(
            land = skrevetLand,
            folkeRegistertAdresseErBrakkeEllerTilsvarende =
                values.folkeRegistertAdresseErBrakkeEllerTilsvarende ?: false,
            erAdresseUtland = values.erAdresseUtland ?: false,
        )
    }
}

private fun List<PeriodeInput>?.mapToPerioder(): List<Periode>? =
    this?.map {
        Periode(
            fom = it.fom,
            tom = it.tom,
            aktivitetIkkeMulig =
                if (it.type == PeriodeType.AKTIVITET_IKKE_MULIG) {
                    AktivitetIkkeMulig(medisinskArsak = null, arbeidsrelatertArsak = null)
                } else {
                    null
                },
            behandlingsdager = null,
            gradert =
                if (it.type == PeriodeType.GRADERT) {
                    Gradert(
                        grad =
                            it.grad
                                ?: throw IllegalStateException("Gradert periode must have grad"),
                        reisetilskudd = false,
                    )
                } else {
                    null
                },
            reisetilskudd = false,
            avventendeInnspillTilArbeidsgiver = null,
        )
    }

private fun RegisterOppgaveValues.mapToMedisinskVurdering() =
    MedisinskVurdering(
        hovedDiagnose =
            hovedDiagnose?.let {
                Diagnose(
                    kode = it.kode,
                    system = it.system,
                    tekst = getDiagnoseText(it.system, it.kode),
                )
            },
        biDiagnoser =
            biDiagnoser?.map {
                Diagnose(
                    kode = it.kode,
                    system = it.system,
                    tekst = getDiagnoseText(it.system, it.kode),
                )
            } ?: emptyList(),
        annenFraversArsak = null,
        svangerskap = false,
        yrkesskade = false,
        yrkesskadeDato = null,
    )

private fun ResultSet.toDigitaliseringsoppgave(): OppgaveDbModel =
    OppgaveDbModel(
        oppgaveId = getString("oppgave_id"),
        fnr = getString("fnr"),
        journalpostId = getString("journalpost_id"),
        dokumentInfoId = getString("dokumentinfo_id"),
        opprettet = getTimestamp("opprettet").toInstant().atOffset(ZoneOffset.UTC),
        ferdigstilt = getTimestamp("ferdigstilt")?.toInstant()?.atOffset(ZoneOffset.UTC),
        tilbakeTilGosys = getBoolean("tilbake_til_gosys"),
        avvisingsgrunn = getString("avvisings_grunn"),
        sykmeldingId = UUID.fromString(getString("sykmelding_id")),
        type = getString("type"),
        sykmelding =
            getString("sykmelding")?.let {
                jsonMapper.readValue(it, SykmeldingUnderArbeid::class.java)
            },
        dokumenter =
            getString("dokumenter").let { jsonMapper.readValue<List<DokumentDbModel>>(it) },
        endretAv = getString("endret_av"),
        timestamp = getTimestamp("timestamp").toInstant().atOffset(ZoneOffset.UTC),
        source = getString("source"),
    )

private fun ResultSet.toSykmeldingUnderArbeid(): SykmeldingUnderArbeid? {
    val sykmeldingJsonb = getString("sykmelding") ?: return null

    return jsonMapper.readValue(sykmeldingJsonb, SykmeldingUnderArbeid::class.java)
}
