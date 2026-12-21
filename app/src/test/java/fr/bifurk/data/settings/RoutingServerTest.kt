package fr.bifurk.data.settings

import org.junit.Assert.assertTrue
import org.junit.Test

class RoutingServerTest {
    private fun valid(url: String) = assertTrue(url, checkServerUrl(url) is ServerUrlCheck.Valid)
    private fun invalid(url: String) = assertTrue(url, checkServerUrl(url) is ServerUrlCheck.Invalid)

    @Test
    fun `HTTPS accepté, avec port ou sous-chemin`() {
        valid("https://routage.exemple.fr")
        valid("https://routage.exemple.fr:8443/bifurk/")
        valid("  https://routage.exemple.fr  ")
    }

    @Test
    fun `HTTP accepté seulement pour le serveur de développement`() {
        valid("http://10.0.2.2:17777")
        valid("http://127.0.0.1:17777")
        valid("http://localhost:17777")
        invalid("http://routage.exemple.fr")
        invalid("http://192.168.1.10:17777")
    }

    @Test
    fun `saisies invalides`() {
        invalid("")
        invalid("routage.exemple.fr")
        invalid("ftp://routage.exemple.fr")
        invalid("https://routage.exemple.fr/?key=abc")
    }
}
