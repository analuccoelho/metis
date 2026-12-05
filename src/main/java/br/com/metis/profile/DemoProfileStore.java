package br.com.metis.profile;

import br.com.metis.storage.SqliteDatabase;

import java.io.IOException;
import java.util.Optional;

/** Guarda o cadastro da única conta demonstrativa desta instalação. */
public final class DemoProfileStore {
    private final SqliteDatabase database;

    public DemoProfileStore(SqliteDatabase database) {
        this.database = database;
    }

    public Optional<DemoProfile> registered() throws IOException {
        return record().filter(SqliteDatabase.ProfileRecord::cpfChecked).map(SqliteDatabase.ProfileRecord::profile);
    }

    public Optional<SqliteDatabase.ProfileRecord> record() throws IOException {
        return database.profile();
    }

    public boolean register(DemoProfile profile, String cpf) throws IOException {
        if (cpf == null || !(cpf.strip().equals("000.000.001-91") || cpf.strip().equals("00000000191"))) {
            throw new DemoProfile.Invalid("Informe o CPF de teste 000.000.001-91. Use apenas dados fictícios.");
        }
        return switch (database.register(profile)) {
            case "created" -> true;
            case "unchanged" -> false;
            case "conflict" -> throw new AlreadyRegistered();
            default -> throw new IOException("Resposta de cadastro desconhecida.");
        };
    }

    public static final class AlreadyRegistered extends IllegalStateException {
        public AlreadyRegistered() {
            super("Esta instalação já tem um perfil demonstrativo. Reabra a tela para consultá-lo.");
        }
    }
}
