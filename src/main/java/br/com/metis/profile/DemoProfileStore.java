package br.com.metis.profile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;

/** Guarda o cadastro da única conta demonstrativa desta instalação. */
public final class DemoProfileStore {
    private final Path file;
    private DemoProfile registered;

    public DemoProfileStore(Path directory) throws IOException {
        var root = Files.createDirectories(directory);
        file = root.resolve("demo-profile.txt");
        if (Files.exists(file)) {
            var lines = Files.readAllLines(file);
            if (lines.size() != 2) throw new IOException("Cadastro demonstrativo inválido.");
            registered = new DemoProfile(lines.get(0), lines.get(1));
        }
    }

    public synchronized Optional<DemoProfile> registered() {
        return Optional.ofNullable(registered);
    }

    public synchronized boolean register(DemoProfile profile) throws IOException {
        if (registered != null) {
            if (registered.equals(profile)) return false;
            throw new AlreadyRegistered();
        }

        Path temporary = Files.createTempFile(file.getParent(), "profile-", ".tmp");
        try {
            Files.write(temporary, List.of(profile.name(), profile.activity()));
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE);
            registered = profile;
            return true;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static final class AlreadyRegistered extends IllegalStateException {
        public AlreadyRegistered() {
            super("Esta instalação já tem um perfil demonstrativo. Reabra a tela para consultá-lo.");
        }
    }
}
