package org.kobol_lang.rules.drools;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Loads DRL fixtures from the test classpath. */
final class PolicyFixtures {
    private PolicyFixtures() {
    }

    static DrlSource source(String name) {
        try (InputStream input = PolicyFixtures.class.getResourceAsStream("/policies/" + name)) {
            if (input == null) {
                throw new IllegalStateException("Missing DRL fixture: " + name);
            }
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int read;
            while ((read = input.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            return DrlSource.of(name, new String(buffer.toByteArray(), StandardCharsets.UTF_8));
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read DRL fixture: " + name, failure);
        }
    }
}
