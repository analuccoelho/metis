package br.com.metis.web;

import br.com.metis.ledger.DemoLedger;
import br.com.metis.passport.PassportDocument;
import br.com.metis.passport.PassportService;
import br.com.metis.profile.DemoProfile;
import br.com.metis.profile.DemoProfileStore;
import br.com.metis.shared.Json;
import br.com.metis.storage.SqliteDatabase;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class MetisHttpHandler implements HttpHandler {
    private static final int MAX_BODY = 256_000;
    private final DemoLedger ledger;
    private final PassportService issuer;

    private final DemoProfileStore profiles;
    private final Set<String> hosts;

    public MetisHttpHandler(Path directory, Set<String> hosts) throws Exception {
        this.hosts = Set.copyOf(hosts);
        var database = new SqliteDatabase(directory);
        ledger = new DemoLedger(database);
        issuer = PassportService.open(directory);
        profiles = new DemoProfileStore(database);
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        var response = exchange.getResponseHeaders();
        response.set("X-Content-Type-Options", "nosniff");
        response.set("Cache-Control", "no-store");
        response.set("Content-Security-Policy", "default-src 'self'; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
        try {
            String host = exchange.getRequestHeaders().getFirst("Host");
            String origin = exchange.getRequestHeaders().getFirst("Origin");
            if (host == null || !hosts.contains(host) || origin != null && !origin.equals("http://" + host)) {
                error(exchange, 403, "Origem não permitida.");
                return;
            }
            route(exchange);
        } catch (DemoLedger.Conflict | DemoProfileStore.AlreadyRegistered failure) {
            error(exchange, 409, failure.getMessage());
        } catch (DemoProfile.Invalid | PassportDocument.InvalidPeriod failure) {
            error(exchange, 400, failure.getMessage());
        } catch (DateTimeParseException | NumberFormatException failure) {
            error(exchange, 400, "Confira a data e os valores informados.");
        } catch (IllegalArgumentException failure) {
            error(exchange, 400, "Dados inválidos. Confira os campos e tente novamente.");
        } catch (Exception failure) {
            System.err.println(failure.getClass().getSimpleName());
            error(exchange, 500, "Operação indisponível. Tente novamente.");
        } finally {
            exchange.close();
        }
    }

    private void route(HttpExchange exchange) throws Exception {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        if (!path.startsWith("/api/")) {
            staticFile(exchange, path, method);
            return;
        }
        if (path.equals("/api/demo/profile")) {
            profile(exchange, method);
            return;
        }
        if (path.equals("/api/health") || path.equals("/api/demo/state")) {
            if (!method.equals("GET")) {
                methodNotAllowed(exchange, "GET");
                return;
            }
            json(exchange, path.equals("/api/health") ? "{\"status\":\"UP\",\"mode\":\"DEMO\"}" : ledger.state());
            return;
        }
        if (!method.equals("POST")) {
            methodNotAllowed(exchange, "POST");
            return;
        }

        String input = readBody(exchange);
        if (Set.of("/api/demo/pix", "/api/demo/manual", "/api/demo/void", "/api/passports/issue").contains(path)
                && profiles.registered().isEmpty()) {
            error(exchange, 409, "Conclua a abertura da conta com o CPF de teste antes de continuar.");
            return;
        }
        switch (path) {
            case "/api/demo/access" -> access(exchange, input);
            case "/api/passports/verify" -> verify(exchange, input);
            case "/api/passports/issue" -> {
                var fields = form(input);
                var document = PassportDocument.create(ledger, profiles.registered().orElse(DemoProfile.SAMPLE),
                        YearMonth.parse(field(fields, "from")),
                        YearMonth.parse(field(fields, "to")), Clock.systemUTC());
                json(exchange, document.signedBy(issuer));
            }
            case "/api/demo/pix" -> {
                var fields = form(input);
                ledger.pix(field(fields, "id"), Long.parseLong(field(fields, "cents")), field(fields, "operation"));
                json(exchange, ledger.state());
            }
            case "/api/demo/manual" -> {
                var fields = form(input);
                ledger.manual(field(fields, "id"), LocalDate.parse(field(fields, "date")), field(fields, "description"),
                        Long.parseLong(field(fields, "cents")), field(fields, "kind"), "true".equals(fields.get("distinctSale")));
                json(exchange, ledger.state());
            }
            case "/api/demo/void" -> {
                ledger.voidManual(field(form(input), "id"));
                json(exchange, ledger.state());
            }
            case "/api/demo/import", "/api/open-finance/connect" ->
                    error(exchange, 503, "Conexão com outros bancos indisponível. A Métis ainda precisa de uma instituição participante para receber os dados autorizados.");
            case "/api/demo/reset" -> {
                ledger.reset();
                json(exchange, ledger.state());
            }
            default -> error(exchange, 404, "Rota não encontrada.");
        }
    }

    private void access(HttpExchange exchange, String input) throws IOException {
        var fields = form(input);
        String agency = field(fields, "agency").strip();
        String account = field(fields, "account").strip();
        if (!agency.matches("[0-9]{4}") || !account.matches("[0-9]{6}-?[0-9]")) {
            error(exchange, 400, "Informe 4 dígitos na agência e 7 na conta.");
            return;
        }
        if (!agency.equals("0001") || !account.replace("-", "").equals("0000019")) {
            error(exchange, 404, "Conta não encontrada. Use a agência 0001 e a conta 000001-9 neste ambiente.");
            return;
        }
        if (profiles.registered().isEmpty()) {
            error(exchange, 409, "Faça o cadastro em Abra sua conta para usar este acesso.");
            return;
        }
        json(exchange, "{\"available\":true}");
    }

    private void profile(HttpExchange exchange, String method) throws IOException {
        switch (method) {
            case "GET" -> json(exchange, profileResponse());
            case "POST" -> {
                String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
                if (contentType == null || !contentType.split(";", 2)[0].strip()
                        .equalsIgnoreCase("application/x-www-form-urlencoded")) {
                    error(exchange, 415, "Envie o formulário de cadastro.");
                    return;
                }
                var input = form(readBody(exchange));
                boolean created = profiles.register(new DemoProfile(input.get("name"), input.get("activity")), input.get("cpf"));
                send(exchange, created ? 201 : 200, "application/json",
                        profileResponse().getBytes(StandardCharsets.UTF_8));
            }
            default -> methodNotAllowed(exchange, "GET, POST");
        }
    }

    private String profileResponse() throws IOException {
        var record = profiles.record();
        boolean registered = record.map(SqliteDatabase.ProfileRecord::cpfChecked).orElse(false);
        return "{\"registered\":" + registered
                + (record.isPresent() && !registered ? ",\"pendingCpf\":true" : "")
                + ",\"profile\":" + record.map(SqliteDatabase.ProfileRecord::profile).orElse(DemoProfile.SAMPLE).json() + "}";
    }

    private void verify(HttpExchange exchange, String input) throws Exception {
        String[] fields = input.split("\n", 3);
        if (fields.length != 3) throw new IllegalArgumentException();
        byte[] payload;
        try {
            payload = Base64.getDecoder().decode(fields[2]);
        } catch (IllegalArgumentException failure) {
            throw new IllegalArgumentException("Payload inválido.");
        }
        String document = new String(payload, StandardCharsets.UTF_8);
        boolean current = document.startsWith(PassportDocument.PREFIX);
        boolean legacy = document.startsWith("{\"type\":\"LASTRO-DEMO\",");
        boolean valid = fields[0].equals(issuer.id()) && ((current && issuer.verify(payload, fields[1]))
                || (legacy && issuer.verifyLegacy(payload, fields[1])));
        json(exchange, "{\"valid\":" + valid + ",\"mode\":\"DEMO\",\"legacy\":" + (valid && legacy) + "}");
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY + 1);
        if (body.length > MAX_BODY) throw new IllegalArgumentException();
        return new String(body, StandardCharsets.UTF_8);
    }

    private static Map<String, String> form(String input) {
        var result = new HashMap<String, String>();
        for (String parameter : input.split("&")) {
            var pair = parameter.split("=", 2);
            if (pair.length != 2) throw new IllegalArgumentException();
            String name = URLDecoder.decode(pair[0], StandardCharsets.UTF_8);
            String value = URLDecoder.decode(pair[1], StandardCharsets.UTF_8);
            if (result.putIfAbsent(name, value) != null) throw new IllegalArgumentException();
        }
        return result;
    }

    private static String field(Map<String, String> form, String name) {
        String value = form.get(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException();
        return value;
    }

    private static void staticFile(HttpExchange exchange, String path, String method) throws IOException {
        if (!method.equals("GET")) {
            methodNotAllowed(exchange, "GET");
            return;
        }
        String file = switch (path) {
            case "/", "/index.html" -> "site/index.html";
            case "/site/site.css" -> "site/site.css";
            case "/site/site.mjs" -> "site/site.mjs";
            case "/site/catalog.mjs" -> "site/catalog.mjs";
            case "/orientacoes" -> "site/orientacoes.html";
            case "/site/orientacoes.mjs" -> "site/orientacoes.mjs";
            case "/abrir-conta", "/abrir-conta/" -> "site/abrir-conta.html";
            case "/site/abrir-conta.mjs" -> "site/abrir-conta.mjs";
            case "/conta", "/conta/" -> "conta/index.html";
            case "/conta/app.js", "/app.js" -> "conta/app.js";
            case "/conta/credit.mjs", "/credit.mjs" -> "conta/credit.mjs";
            case "/conta/profile.mjs", "/profile.mjs" -> "conta/profile.mjs";
            case "/conta/routes.mjs", "/routes.mjs" -> "conta/routes.mjs";
            case "/conta/styles.css", "/styles.css" -> "conta/styles.css";
            default -> null;
        };
        if (file == null) {
            error(exchange, 404, "Página não encontrada.");
            return;
        }
        try (var resource = MetisHttpHandler.class.getResourceAsStream("/web/" + file)) {
            if (resource == null) throw new IOException("Recurso ausente");
            String type = (file.endsWith(".js") || file.endsWith(".mjs")) ? "text/javascript"
                    : file.endsWith(".css") ? "text/css" : "text/html";
            send(exchange, 200, type, resource.readAllBytes());
        }
    }

    private static void methodNotAllowed(HttpExchange exchange, String allow) throws IOException {
        exchange.getResponseHeaders().set("Allow", allow);
        error(exchange, 405, "Método não permitido.");
    }

    private static void error(HttpExchange exchange, int status, String message) throws IOException {
        send(exchange, status, "application/json", ("{\"error\":" + Json.text(message) + "}").getBytes(StandardCharsets.UTF_8));
    }

    private static void json(HttpExchange exchange, String body) throws IOException {
        send(exchange, 200, "application/json", body.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }
}
