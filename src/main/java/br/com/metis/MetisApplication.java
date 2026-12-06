package br.com.metis;

import br.com.metis.web.MetisHttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executors;

public final class MetisApplication {
    public static void main(String[] args) throws Exception {

        int port = Integer.parseInt(
            System.getenv().getOrDefault("METIS_PORT", "8080")
        );

        Path directory = Path.of(
            System.getenv().getOrDefault("METIS_DATA", "data")
        );

        String domain = System.getenv("RAILWAY_PUBLIC_DOMAIN");

        String bindAddress = domain == null
            ? "127.0.0.1" : "0.0.0.0";

        var server = HttpServer.create(
            new InetSocketAddress(bindAddress, port), 0
        );

        Set<String> hosts = new HashSet<>();
        hosts.add("localhost:" + port);
        hosts.add("127.0.0.1:" + port);

        if (domain != null && !domain.isBlank()) {
            hosts.add(domain);
        }

        server.setExecutor(
            Executors.newVirtualThreadPerTaskExecutor()
        );

        server.createContext(
            "/", new MetisHttpHandler(directory, hosts)
        );

        server.start();

        System.out.println("Metis iniciado na porta " + port);
    }
}
