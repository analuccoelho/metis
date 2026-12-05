package br.com.metis;

import br.com.metis.web.MetisHttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.Executors;

public final class MetisApplication {
    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getenv().getOrDefault("METIS_PORT",
                System.getenv().getOrDefault("LASTRO_PORT", "8080")));
        Path directory = Path.of(System.getenv().getOrDefault("METIS_DATA",
                System.getenv().getOrDefault("LASTRO_DATA", "data")));
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        int localPort = server.getAddress().getPort();
        Set<String> hosts = Set.of("localhost:" + localPort, "127.0.0.1:" + localPort);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", new MetisHttpHandler(directory, hosts));
        server.start();
        System.out.println("Métis demo: http://localhost:" + localPort);
    }
}
