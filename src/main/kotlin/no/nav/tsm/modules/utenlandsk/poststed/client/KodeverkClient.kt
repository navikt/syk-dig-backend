package no.nav.tsm.modules.utenlandsk.poststed.client

import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import java.time.LocalDate
import java.util.UUID
import no.nav.tsm.core.http.DownstreamClient
import no.nav.tsm.modules.utenlandsk.poststed.PostInformasjon

class KodeverkClient(private val client: DownstreamClient) {
    suspend fun hentKodeverk(callId: UUID): List<PostInformasjon> {
        val response =
            client.request(HttpMethod.Get, "/api/v1/kodeverk/Postnummer/koder/betydninger") {
                contentType(ContentType.Application.FormUrlEncoded)
                parameter("ekskluderUgyldige", true)
                parameter("oppslagsdato", LocalDate.now().toString())
                parameter("spraak", "nb")
                header("Nav-Call-Id", callId.toString())
                header("Nav-Consumer-Id", "syk-dig-backend")
            }
        return response.body<GetKodeverkKoderBetydningerResponse>().toPostInformasjonListe()
    }
}

data class GetKodeverkKoderBetydningerResponse(val betydninger: Map<String, List<Betydning>>) {
    fun toPostInformasjonListe(): List<PostInformasjon> {
        return betydninger.map {
            PostInformasjon(
                postnummer = it.key,
                poststed =
                    it.value.first().beskrivelser["nb"]?.term
                        ?: throw RuntimeException("Kode ${it.key} mangler term"),
            )
        }
    }
}

data class Betydning(val beskrivelser: Map<String, Beskrivelse>)

data class Beskrivelse(val term: String)
