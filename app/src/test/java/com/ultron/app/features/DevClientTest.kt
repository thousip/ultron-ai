package com.ultron.app.features

import com.ultron.app.actions.DevWhat
import com.ultron.app.cloud.CloudClient
import com.ultron.app.cloud.CloudPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DevClientTest {
    private fun client(code: Int, body: String, seen: MutableList<String> = mutableListOf()) = DevClient(object : CloudClient.Http {
        override fun request(method: String, url: String, headers: Map<String, String>, body2: String?, connectMs: Int, readMs: Int): CloudClient.Resp {
            seen += url; assertTrue(headers.keys.none { it.equals("Authorization", true) })   // never a token
            return CloudClient.Resp(code, body)
        }
    })

    @Test fun messages() {
        val seen = mutableListOf<String>()
        assertEquals("No open issues in thousip/ultron-ai.", client(200, "[]", seen).status("thousip/ultron-ai", DevWhat.ISSUES))
        assertEquals("https://api.github.com/repos/thousip/ultron-ai/issues?state=open&per_page=50", seen.single())
        assertTrue(client(403, "{}").status("a/b", DevWhat.BUILD).contains("hourly limit"))
        assertTrue(client(404, "{}").status("a/b", DevWhat.COMMIT).contains("must be public"))
        assertEquals("No internet connection.", client(CloudPolicy.NO_INTERNET, "").status("a/b", DevWhat.PULLS))
    }
}
