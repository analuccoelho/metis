package br.com.metis.passport;

import br.com.metis.ledger.DemoLedger;
import br.com.metis.profile.DemoProfile;
import br.com.metis.shared.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

public record PassportDocument(String id, Instant issuedAt, YearMonth from, YearMonth to,
                        DemoProfile profile, List<DemoLedger.Entry> entries) {
    static final String TYPE = "METIS-DEMO";
    static final int VERSION = 1;
    public static final String PREFIX = "{\"type\":\"METIS-DEMO\",\"schemaVersion\":1,";

    public static PassportDocument create(DemoLedger ledger, DemoProfile profile,
                                          YearMonth from, YearMonth to, Clock clock) throws IOException {
        if (from.isBefore(DemoLedger.FIRST_MONTH) || to.isAfter(YearMonth.from(DemoLedger.REFERENCE_DATE))
                || to.isBefore(from)) {
            throw new InvalidPeriod("Selecione um período entre junho e dezembro de 2026.");
        }
        var entries = ledger.snapshot(from, to);
        if (entries.isEmpty()) throw new InvalidPeriod("Nenhuma movimentação no período selecionado.");
        return new PassportDocument(UUID.randomUUID().toString(), clock.instant(), from, to, profile, entries);
    }

    public static final class InvalidPeriod extends IllegalArgumentException {
        InvalidPeriod(String message) { super(message); }
    }

    String payload(String issuerId) {
        var periods = entries.stream().map(entry -> YearMonth.from(entry.date())).distinct().toList();
        String monthly = Json.array(periods, month -> {
            List<DemoLedger.Entry> rows = entries.stream().filter(entry -> YearMonth.from(entry.date()).equals(month)).toList();
            return "{\"month\":" + Json.text(month.toString())
                    + ",\"partial\":" + month.equals(YearMonth.from(DemoLedger.REFERENCE_DATE))
                    + ",\"bank\":" + totals(rows, "BANK") + ",\"imported\":" + totals(rows, "IMPORTED")
                    + ",\"declared\":" + totals(rows, "DECLARED") + "}";
        });
        return "{\"type\":" + Json.text(TYPE) + ",\"schemaVersion\":" + VERSION
                + ",\"id\":" + Json.text(id) + ",\"issuerId\":" + Json.text(issuerId)
                + ",\"issuer\":\"Métis\",\"issuedAt\":" + Json.text(issuedAt.toString())
                + ",\"person\":" + Json.text(profile.name() + " (fictícia)")
                + ",\"activity\":" + Json.text(profile.activity()) + ",\"currency\":\"BRL\""
                + ",\"from\":" + Json.text(from.toString()) + ",\"to\":" + Json.text(to.toString())
                + ",\"referenceDate\":" + Json.text(DemoLedger.REFERENCE_DATE.toString())
                + ",\"entryCount\":" + entries.size() + ",\"monthly\":" + monthly
                + ",\"methodology\":\"Valores em centavos; médias usam meses fechados com lançamentos. Transferências próprias não são vendas.\""
                + ",\"limitations\":\"Dados fictícios. A assinatura autentica o emissor local e protege o conteúdo. Não certifica renda.\"}";
    }

    public String signedBy(PassportService issuer) throws Exception {
        String issuerId = issuer.id();
        String payload = payload(issuerId);
        return "{\"algorithm\":\"Ed25519\",\"issuerId\":" + Json.text(issuerId)
                + ",\"signature\":" + Json.text(issuer.sign(payload.getBytes(StandardCharsets.UTF_8)))
                + ",\"payload\":" + payload + "}";
    }

    private static String totals(List<DemoLedger.Entry> entries, String source) {
        var rows = entries.stream().filter(entry -> entry.source().equals(source)).toList();
        return "{\"count\":" + rows.size() + ",\"salesCents\":" + sum(rows, "sale")
                + ",\"costsCents\":" + sum(rows, "cost") + ",\"drawsCents\":" + sum(rows, "draw") + "}";
    }

    private static long sum(List<DemoLedger.Entry> entries, String kind) {
        return entries.stream().filter(entry -> entry.kind().equals(kind)).mapToLong(DemoLedger.Entry::cents).sum();
    }
}
