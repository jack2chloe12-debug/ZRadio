package com.eric.zradio

import com.eric.zradio.diag.redactDiagnostic
import org.junit.Assert.assertEquals
import org.junit.Test

class RedactionTest {
    @Test fun removesCredentialsPathsAndQueryFromEveryLine() {
        val log = "GET HTTPS://user:pass@host/private?key=abc failed\nhttp://host/secret"
        assertEquals("GET [URL] failed\n[URL]", redactDiagnostic(log))
    }
}