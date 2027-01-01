package com.jaiden.steorra.core;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DiagnosticsTest {
    @Test void rejectSensitiveDiagnosticsBeforeTransmission() {
        for (String marker : new String[]{"-----BEGIN PRIVATE KEY-----", "identityPublicKey",
                "clientDataJwt", "Bearer example", "eyJabc.def.ghi", "access_token"}) {
            var error = assertThrows(IOException.class, () -> PasteUploader.checkReport("Timing " + marker));
            assertTrue(error.getMessage().contains("possible credentials"));
            assertFalse(error.getMessage().contains(marker));
        }
    }
}
