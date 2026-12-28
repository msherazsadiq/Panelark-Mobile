package com.panelark

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A message signed by the real server code, checked with the iPhone's own security library. */
class SignatureTest {
    private val key = Base64.decode("MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEbilSJiQvLNCLnfmBUWuqqloSbCdFWOKP0oPPCAahAt5T73kNoOKKFCM0k9ZUOtqF1z3jIYYrSpGssQ5gt1yr1A==")
    private val message = "Panelark".encodeToByteArray()
    private val signature = Base64.decode("MEUCIAq4mC5JFG4HpU99h7prTLWa2veQUb0BM22as3VMRcDSAiEAvrSS30kvp+9hQmE79OVoI9skT1rWnB6ovqtZDnrLBrs=")

    @Test fun acceptsTheServersSignature() = assertTrue(IosPlatform().isGenuine(message, signature, key))
    @Test fun refusesAChangedMessage() = assertFalse(IosPlatform().isGenuine("panelark".encodeToByteArray(), signature, key))
    @Test fun refusesAKeyOfTheWrongSize() = assertFalse(IosPlatform().isGenuine(message, signature, ByteArray(5)))
}
