package no.nav.tsm.modules.nasjonal.helsenett

import no.nav.tsm.modules.nasjonal.domain.Godkjenning

data class Behandler(
    val godkjenninger: List<Godkjenning>,
    val fnr: String?,
    val fornavn: String?,
    val mellomnavn: String?,
    val etternavn: String?,
)
