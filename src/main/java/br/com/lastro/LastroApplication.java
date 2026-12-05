package br.com.lastro;

import com.sun.net.httpserver.*;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.concurrent.Executors;

public final class LastroApplication {
    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getenv().getOrDefault("LASTRO_PORT", "8080"));
        var service = PassportService.open(Path.of(System.getenv().getOrDefault("LASTRO_DATA", "data")));
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", ex -> {
            try { route(ex, service); }
            catch (IllegalArgumentException e) { reply(ex, 400, "application/json", "{\"error\":\"Dados inválidos\"}"); }
            catch (Exception e) { System.err.println(e.getClass().getSimpleName()); reply(ex, 500, "application/json", "{\"error\":\"Operação indisponível\"}"); }
            finally { ex.close(); }
        });
        server.start(); System.out.println("LASTRO demo: http://localhost:" + port);
    }
    private static void route(HttpExchange ex, PassportService service) throws Exception {
        String path = ex.getRequestURI().getPath(), method = ex.getRequestMethod();
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff"); ex.getResponseHeaders().set("Cache-Control", "no-store");
        if (path.startsWith("/api/")) {
            if (path.equals("/api/health") && method.equals("GET")) { reply(ex,200,"application/json","{\"status\":\"UP\",\"mode\":\"DEMO\"}"); return; }
            if (!method.equals("POST")) { reply(ex,405,"text/plain","Método não permitido"); return; }
            String origin = ex.getRequestHeaders().getFirst("Origin"), host = ex.getRequestHeaders().getFirst("Host");
            if (origin != null && !origin.equals("http://"+host)) { reply(ex,403,"text/plain","Origem não permitida"); return; }
            byte[] body = ex.getRequestBody().readNBytes(256001);
            if (body.length == 0 || body.length > 256000) throw new IllegalArgumentException();
            String input = new String(body, StandardCharsets.UTF_8);
            if (path.equals("/api/passports/issue")) {
                if (!input.startsWith("{\"type\":\"LASTRO-DEMO\",")) throw new IllegalArgumentException();
                reply(ex,200,"application/json","{\"algorithm\":\"Ed25519\",\"issuerId\":\""+service.id()+"\",\"signature\":\""+service.sign(body)+"\"}"); return;
            }
            if (path.equals("/api/passports/verify")) {
                String[] f = input.split("\\n",3); if(f.length!=3) throw new IllegalArgumentException();
                boolean valid = service.id().equals(f[0]) && service.verify(Base64.getDecoder().decode(f[2]),f[1]);
                reply(ex,200,"application/json","{\"valid\":"+valid+",\"mode\":\"DEMO\"}"); return;
            }
            reply(ex,404,"text/plain","Rota não encontrada"); return;
        }
        if(!method.equals("GET")) {reply(ex,405,"text/plain","Método não permitido");return;}
        String file=switch(path){case "/", "/index.html"->"index.html";case "/app.js"->"app.js";case "/styles.css"->"styles.css";default->null;};
        if(file==null){reply(ex,404,"text/plain","Página não encontrada");return;}
        try(var in=LastroApplication.class.getResourceAsStream("/web/"+file)){
            if(in==null)throw new IOException("Recurso ausente");
            send(ex,200,file.endsWith(".js")?"text/javascript":file.endsWith(".css")?"text/css":"text/html",in.readAllBytes());
        }
    }
    private static void reply(HttpExchange ex,int status,String type,String body)throws IOException{send(ex,status,type,body.getBytes(StandardCharsets.UTF_8));}
    private static void send(HttpExchange ex,int status,String type,byte[] body)throws IOException{ex.getResponseHeaders().set("Content-Type",type+"; charset=utf-8");ex.sendResponseHeaders(status,body.length);ex.getResponseBody().write(body);}
}
