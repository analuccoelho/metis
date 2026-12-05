package br.com.metis.storage;

import br.com.metis.ledger.DemoLedger;
import br.com.metis.profile.DemoProfile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** Boundary between the Java application and the local SQLite adapter. */
public final class SqliteDatabase {
    public record LedgerSnapshot(long revision, long openingBalance, List<DemoLedger.Entry> entries) {}

    private final Path path;
    private final List<String> pythonCommand;
    private final Path script;

    public SqliteDatabase(Path directory) throws IOException {
        Path root = Files.createDirectories(directory).toAbsolutePath();
        path = root.resolve("metis.sqlite3");
        String python = System.getenv("METIS_PYTHON");
        boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows");
        pythonCommand = python != null && !python.isBlank() ? List.of(python)
                : windows ? List.of("py", "-3") : List.of("python3");
        try (var resource = SqliteDatabase.class.getResourceAsStream("/storage/metis_sqlite.py")) {
            if (resource == null) throw new IOException("Adaptador SQLite ausente no projeto.");
            script = Files.createTempFile("metis-sqlite-", ".py");
            script.toFile().deleteOnExit();
            Files.copy(resource, script, StandardCopyOption.REPLACE_EXISTING);
        }
        initialize(root);
    }

    public record ProfileRecord(DemoProfile profile, boolean cpfChecked) {}

    public Optional<ProfileRecord> profile() throws IOException {
        var result = invoke("profile", List.of());
        return result.isEmpty() ? Optional.empty() : Optional.of(
                new ProfileRecord(new DemoProfile(result.get(0), result.get(1)), result.get(2).equals("1")));
    }

    public String register(DemoProfile profile) throws IOException {
        return invoke("register", List.of(profile.name(), profile.activity())).getFirst();
    }

    public LedgerSnapshot ledger() throws IOException {
        var result = invoke("read_ledger", List.of());
        return new LedgerSnapshot(Long.parseLong(result.getFirst()), Long.parseLong(result.get(1)),
                result.subList(2, result.size()).stream().map(DemoLedger.Entry::parse).toList());
    }

    public boolean changeLedger(long revision, List<DemoLedger.Entry> added, Optional<String> voided) throws IOException {
        var arguments = new ArrayList<String>();
        arguments.add(Long.toString(revision));
        added.forEach(entry -> arguments.add("append\t" + entry.line()));
        voided.ifPresent(id -> arguments.add("void\t" + id));
        return invoke("change_ledger", arguments).getFirst().equals("saved");
    }

    public boolean resetLedger(long revision) throws IOException {
        return invoke("reset_ledger", List.of(Long.toString(revision))).getFirst().equals("saved");
    }

    private void initialize(Path directory) throws IOException {
        String version = invoke("version", List.of()).getFirst();
        if (version.equals("2")) return;
        if (version.equals("1")) {
            invoke("initialize", List.of());
            return;
        }
        if (!version.equals("0")) throw new IOException("Versão do banco Métis incompatível.");

        var input = new ArrayList<String>();
        Path oldProfile = directory.resolve("demo-profile.txt");
        if (Files.exists(oldProfile)) {
            var lines = Files.readAllLines(oldProfile);
            if (lines.size() != 2) throw new IOException("Perfil anterior inválido para migração.");
            var profile = new DemoProfile(lines.get(0), lines.get(1));
            input.add("registered");
            input.add(profile.name());
            input.add(profile.activity());
        } else {
            input.add("sample");
        }

        Path oldLedger = directory.resolve("demo-ledger.tsv");
        var entries = Files.exists(oldLedger)
                ? Files.readAllLines(oldLedger).stream().map(DemoLedger.Entry::parse).toList()
                : List.<DemoLedger.Entry>of();
        entries.forEach(entry -> input.add(entry.line()));
        invoke("initialize", input);
    }

    private List<String> invoke(String action, List<String> input) throws IOException {
        var command = new ArrayList<>(pythonCommand);
        command.addAll(List.of("-X", "utf8", script.toString(), path.toString(), action));

        Process worker;
        try {
            worker = new ProcessBuilder(command).redirectErrorStream(true).start();
        } catch (IOException error) {
            throw new IOException("Não foi possível abrir o SQLite. Instale Python 3.10+ ou configure METIS_PYTHON.", error);
        }

        var output = new FutureTask<>(() -> new String(worker.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
        var write = new FutureTask<Void>(() -> {
            try (var stream = worker.getOutputStream()) {
                for (String line : input) stream.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            }
            return null;
        });
        Thread.startVirtualThread(output);
        Thread.startVirtualThread(write);
        try {
            if (!worker.waitFor(12, TimeUnit.SECONDS)) throw new IOException("Tempo limite na operação SQLite.");
            String result = output.get(1, TimeUnit.SECONDS);
            if (worker.exitValue() != 0) {
                throw new IOException("Falha ao executar SQLite (" + action + "). Confira Python 3.10+ e o diretório METIS_DATA.");
            }
            write.get(1, TimeUnit.SECONDS);
            return result.lines().toList();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("Operação SQLite interrompida.", error);
        } catch (ExecutionException | java.util.concurrent.TimeoutException error) {
            throw new IOException("Falha de comunicação com o adaptador SQLite.", error);
        } finally {
            if (worker.isAlive()) worker.destroyForcibly();
        }
    }
}
