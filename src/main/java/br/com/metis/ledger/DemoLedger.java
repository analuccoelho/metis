package br.com.metis.ledger;

import br.com.metis.shared.Json;
import br.com.metis.storage.SqliteDatabase;
import br.com.metis.storage.SqliteDatabase.LedgerSnapshot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/** Livro de demonstração de uma única conta. Histórico importado não altera saldo. */
public final class DemoLedger {
    public static final LocalDate REFERENCE_DATE = LocalDate.parse("2026-12-05");
    public static final YearMonth FIRST_MONTH = YearMonth.of(2026, 6);
    static final long OPENING_BALANCE = 124_000;
    private static final int MAX_ENTRIES = 2000;
    private static final Set<String> KINDS = Set.of("sale", "cost", "draw", "transfer");

    public record Entry(String id, LocalDate date, String description, long cents,
                 String kind, String source, long bankDelta, boolean voided) {
        Entry voidEntry() {
            return new Entry(id, date, description, cents, kind, source, bankDelta, true);
        }

        String json() {
            return "{\"id\":" + Json.text(id) + ",\"date\":" + Json.text(date.toString())
                    + ",\"desc\":" + Json.text(description) + ",\"cents\":" + cents
                    + ",\"kind\":" + Json.text(kind) + ",\"source\":" + Json.text(source)
                    + ",\"bankDelta\":" + bankDelta + ",\"voided\":" + voided + "}";
        }

        public String line() {
            return String.join("\t", id, date.toString(),
                    java.util.Base64.getEncoder().encodeToString(description.getBytes(StandardCharsets.UTF_8)),
                    Long.toString(cents), kind, source, Long.toString(bankDelta), Boolean.toString(voided));
        }

        public static Entry parse(String line) {
            String[] parts = line.split("\t", -1);
            return new Entry(parts[0], LocalDate.parse(parts[1]),
                    new String(java.util.Base64.getDecoder().decode(parts[2]), StandardCharsets.UTF_8),
                    Long.parseLong(parts[3]), parts[4], parts[5], Long.parseLong(parts[6]),
                    Boolean.parseBoolean(parts[7]));
        }
    }

    private final SqliteDatabase database;
    private final ReentrantLock operations = new ReentrantLock();

    public DemoLedger(SqliteDatabase database) {
        this.database = database;
    }

    public String state() throws IOException {
        var entries = database.ledger().entries();
        return "{\"balanceCents\":" + balance(entries) + ",\"openingBalanceCents\":" + OPENING_BALANCE
                + ",\"referenceDate\":" + Json.text(REFERENCE_DATE.toString())
                + ",\"entries\":" + Json.array(entries, Entry::json) + "}";
    }

    public List<Entry> snapshot(YearMonth from, YearMonth to) throws IOException {
        return database.ledger().entries().stream().filter(entry -> !entry.voided())
                .filter(entry -> !YearMonth.from(entry.date()).isBefore(from)
                        && !YearMonth.from(entry.date()).isAfter(to))
                .sorted(Comparator.comparing(Entry::date).thenComparing(Entry::id))
                .toList();
    }

    public void pix(String id, long cents, String operation) throws IOException {
        operations.lock();
        try {
            requireOperationId(id);
            if (cents < 1 || cents > 10_000_000) throw new IllegalArgumentException("Informe um Pix entre R$ 0,01 e R$ 100.000,00.");
            Entry entry = switch (operation) {
                case "receive" -> new Entry(id, REFERENCE_DATE, "Venda recebida · Pix simulado", cents, "sale", "BANK", cents, false);
                case "supplier" -> new Entry(id, REFERENCE_DATE, "Pix enviado · Fornecedor de materiais", cents, "cost", "BANK", -cents, false);
                case "personal" -> new Entry(id, REFERENCE_DATE, "Pix enviado · Conta pessoal", cents, "draw", "BANK", -cents, false);
                default -> throw new IllegalArgumentException("Selecione uma operação Pix da demonstração.");
            };
            var snapshot = database.ledger();
            if (!isRetry(snapshot.entries(), entry)) {
                if (balance(snapshot.entries()) + entry.bankDelta() < 0) throw new Conflict("Saldo insuficiente. Nenhum Pix foi efetuado.");
                change(snapshot, List.of(entry), Optional.empty());
            }
        } finally {
            operations.unlock();
        }
    }

    public void manual(String id, LocalDate date, String description, long cents, String kind,
                             boolean distinctSale) throws IOException {
        operations.lock();
        try {
            requireOperationId(id);
            String text = description.strip();
            if (date.isAfter(REFERENCE_DATE) || YearMonth.from(date).isBefore(FIRST_MONTH)
                    || text.isEmpty() || text.length() > 80 || text.codePoints().anyMatch(Character::isISOControl)
                    || cents < 1 || cents > 100_000_000 || !KINDS.contains(kind)) {
                throw new IllegalArgumentException("Confira data, descrição, categoria e valor.");
            }
            Entry entry = new Entry(id, date, text, cents, kind, "DECLARED", 0, false);
            var snapshot = database.ledger();
            if (isRetry(snapshot.entries(), entry)) return;
            if (kind.equals("sale") && !distinctSale && snapshot.entries().stream().anyMatch(existing ->
                    existing.source().equals("BANK") && existing.kind().equals("sale")
                            && existing.date().equals(date) && existing.cents() == cents)) {
                throw new Conflict("Já há um Pix recebido por esse valor nesta data. Se for outra venda, confirme no formulário.");
            }
            change(snapshot, List.of(entry), Optional.empty());
        } finally {
            operations.unlock();
        }
    }

    public void voidManual(String id) throws IOException {
        operations.lock();
        try {
            var snapshot = database.ledger();
            Entry entry = snapshot.entries().stream().filter(item -> item.id().equals(id) && item.source().equals("DECLARED"))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException("Registro declarado não encontrado."));
            if (!entry.voided()) change(snapshot, List.of(), Optional.of(id));
        } finally {
            operations.unlock();
        }
    }

    public int importSeed() throws IOException {
        operations.lock();
        try {
            var snapshot = database.ledger();
            var ids = snapshot.entries().stream().map(Entry::id).collect(java.util.stream.Collectors.toSet());
            var additions = seed().stream().filter(entry -> !ids.contains(entry.id())).toList();
            if (!additions.isEmpty()) change(snapshot, additions, Optional.empty());
            return additions.size();
        } finally {
            operations.unlock();
        }
    }

    public void reset() throws IOException {
        operations.lock();
        try {
            if (!database.resetLedger(database.ledger().revision(), seed())) throw concurrentChange();
        } finally {
            operations.unlock();
        }
    }

    private static long balance(List<Entry> entries) {
        return OPENING_BALANCE + entries.stream().mapToLong(Entry::bankDelta).sum();
    }

    private static boolean isRetry(List<Entry> entries, Entry requested) {
        for (Entry entry : entries) {
            if (!entry.id().equals(requested.id())) continue;
            if (entry.equals(requested) || entry.equals(requested.voidEntry())) return true;
            throw new Conflict("Este identificador já pertence a outra movimentação.");
        }
        return false;
    }

    private void change(LedgerSnapshot snapshot, List<Entry> added, Optional<String> voided) throws IOException {
        if (snapshot.entries().size() + added.size() > MAX_ENTRIES) {
            throw new Conflict("O limite de movimentações da demonstração foi atingido.");
        }
        if (!database.changeLedger(snapshot.revision(), added, voided)) throw concurrentChange();
    }

    private static Conflict concurrentChange() {
        return new Conflict("O histórico foi atualizado em outra janela. Tente novamente.");
    }

    private static void requireOperationId(String id) {
        if (id.length() != 36 || !UUID.fromString(id).toString().equals(id)) {
            throw new IllegalArgumentException("Identificador da operação inválido.");
        }
    }

    public static List<Entry> seed() {
        long[][] figures = {
                {1650, 1550, 800, 1700, 350}, {1800, 1600, 850, 1700, 350},
                {1750, 1850, 900, 1750, 350}, {1900, 1800, 950, 1750, 350},
                {2050, 1950, 1000, 1800, 350}, {2100, 2100, 1050, 1800, 350}
        };
        String[] descriptions = {"Atendimentos Pix · lote A", "Atendimentos Pix · lote B",
                "Materiais e transporte", "Retirada para casa", "Transferência entre contas"};
        String[] kinds = {"sale", "sale", "cost", "draw", "transfer"};
        int[] days = {5, 20, 22, 25, 27};
        var result = new ArrayList<Entry>();
        for (int month = 0; month < figures.length; month++) {
            YearMonth period = FIRST_MONTH.plusMonths(month);
            for (int row = 0; row < descriptions.length; row++) {
                result.add(new Entry("seed-" + period + "-" + row, period.atDay(days[row]),
                        descriptions[row], figures[month][row] * 100, kinds[row], "IMPORTED", 0, false));
            }
        }
        return List.copyOf(result);
    }

    public static final class Conflict extends IllegalArgumentException {
        Conflict(String message) { super(message); }
    }
}
