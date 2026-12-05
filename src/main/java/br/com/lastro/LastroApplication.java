package br.com.lastro;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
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
import java.util.concurrent.Executors;

public final class LastroApplication {
    private static final int MAX_BODY = 256_000;
    private final DemoLedger ledger;
    private final PassportService issuer;

    private LastroApplication(Path directory) throws Exception {
        ledger = new DemoLedger(directory);
        issuer = PassportService.open(directory);
    }

    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getenv().getOrDefault("METIS_PORT",
                System.getenv().getOrDefault("LASTRO_PORT", "8080")));
        Path directory = Path.of(System.getenv().getOrDefault("METIS_DATA",
                System.getenv().getOrDefault("LASTRO_DATA", "data")));
        var app = new LastroApplication(directory);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        Set<String> hosts = Set.of("localhost:" + server.getAddress().getPort(),
                "127.0.0.1:" + server.getAddress().getPort());
        server.createContext("/", exchange -> app.handle(exchange, hosts));
        server.start();
        System.out.println("Métis demo: http://localhost:" + server.getAddress().getPort());
    }

    private void handle(HttpExchange exchange, Set<String> hosts) throws IOException {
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
        } catch (DemoLedger.Conflict failure) {
            error(exchange, 409, failure.getMessage());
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
        switch (path) {
            case "/api/passports/verify" -> verify(exchange, input);
            case "/api/passports/issue" -> {
                var fields = form(input);
                var document = PassportDocument.create(ledger, YearMonth.parse(field(fields, "from")),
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
            case "/api/demo/import" -> json(exchange, "{\"imported\":" + ledger.importSeed() + ",\"state\":" + ledger.state() + "}");
            case "/api/demo/reset" -> {
                ledger.reset();
                json(exchange, ledger.state());
            }
            default -> error(exchange, 404, "Rota não encontrada.");
        }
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
            case "/", "/index.html" -> "index.html";
            case "/app.js" -> "app.js";
            case "/credit.mjs" -> "credit.mjs";
            case "/styles.css" -> "styles.css";
            default -> null;
        };
        if (file == null) {
            error(exchange, 404, "Página não encontrada.");
            return;
        }
        try (var resource = LastroApplication.class.getResourceAsStream("/web/" + file)) {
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
