package no.nav.tsm.modules.utenlandsk.poststed

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import java.net.InetAddress
import no.nav.tsm.core.utils.jsonMapper

class LeaderElection(private val http: HttpClient, private val electorPath: String) {
    suspend fun isLeader(): Boolean {
        if (electorPath == "dont_look_for_leader") return true
        val url = if ("://" in electorPath) electorPath else "http://$electorPath"
        val response = http.get(url)
        check(response.status == HttpStatusCode.OK) {
            "Kall mot elector feiler med HTTP-${response.status}"
        }
        val leader = jsonMapper.readValue(response.bodyAsText(), Leader::class.java)
        return leader.name == InetAddress.getLocalHost().hostName
    }

    private class Leader(val name: String)
}
