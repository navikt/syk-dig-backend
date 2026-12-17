package no.nav.tsm.modules.utenlandsk.poststed.api

import graphql.schema.DataFetchingEnvironment
import no.nav.sykdig.generated.types.Matrikkeladresse
import no.nav.sykdig.generated.types.Vegadresse
import no.nav.tsm.modules.utenlandsk.db.PoststedRepository

class AdresseDataFetchers(
    // TODO: ikke inject repository direkte i controlleren
    private val poststedRepository: PoststedRepository
) {
    suspend fun vegadressePoststed(dfe: DataFetchingEnvironment): String? {
        val vegadresse: Vegadresse? = dfe.getSource<Vegadresse>()
        if (vegadresse?.postnummer == null) {
            return null
        }

        return poststedRepository.getPoststed(vegadresse.postnummer)
    }

    suspend fun matrikkeladressePoststed(dfe: DataFetchingEnvironment): String? {
        val vegadresse: Matrikkeladresse? = dfe.getSource<Matrikkeladresse>()
        if (vegadresse?.postnummer == null) {
            return null
        }

        return poststedRepository.getPoststed(vegadresse.postnummer)
    }
}
