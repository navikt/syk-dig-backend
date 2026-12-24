package no.nav.tsm.modules.utenlandsk.domain

import java.time.LocalDate
import java.time.OffsetDateTime
import no.nav.tsm.core.common.Arbeidsgiver
import no.nav.tsm.core.common.Behandler
import no.nav.tsm.core.common.KontaktMedPasient
import no.nav.tsm.core.common.MedisinskVurdering
import no.nav.tsm.core.common.MeldingTilNAV
import no.nav.tsm.core.common.Periode
import no.nav.tsm.core.common.Prognose
import no.nav.tsm.core.common.SporsmalSvar

data class SDSykmelding(
    val id: String,
    val msgId: String,
    var medisinskVurdering: MedisinskVurdering?,
    val arbeidsgiver: Arbeidsgiver?,
    var perioder: List<Periode>?,
    val prognose: Prognose?,
    val utdypendeOpplysninger: Map<String, Map<String, SporsmalSvar>>?,
    val tiltakArbeidsplassen: String?,
    val tiltakNAV: String?,
    val andreTiltak: String?,
    val meldingTilNAV: MeldingTilNAV?,
    val meldingTilArbeidsgiver: String?,
    val kontaktMedPasient: KontaktMedPasient?,
    var behandletTidspunkt: OffsetDateTime?,
    val behandler: Behandler?,
    val syketilfelleStartDato: LocalDate?,
)
