package br.com.metis;

import br.com.metis.web.MetisHttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.Executors;

public final class MetisApplication {
    private static final int DEFAULT_PORT = 8080;

    public static void main(String[] args) throws Exception {
        String configuredPort = System.getenv().getOrDefault("METIS_PORT", System.getenv("LASTRO_PORT"));
        Path directory = Path.of(System.getenv().getOrDefault("METIS_DATA",
                System.getenv().getOrDefault("LASTRO_DATA", "data")));
        var server = createServer(configuredPort);
        int localPort = server.getAddress().getPort();
        Set<String> hosts = Set.of("localhost:" + localPort, "127.0.0.1:" + localPort);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", new MetisHttpHandler(directory, hosts));
        server.start();
        System.out.println("Métis demo: http://localhost:" + localPort);
    }

    private static HttpServer createServer(String configuredPort) throws IOException {
        if (configuredPort != null) {
            return HttpServer.create(new InetSocketAddress("127.0.0.1", Integer.parseInt(configuredPort)), 0);
        }
        try {
            return HttpServer.create(new InetSocketAddress("127.0.0.1", DEFAULT_PORT), 0);
        } catch (BindException occupied) {
            System.out.println("Porta padrão " + DEFAULT_PORT + " indisponível. Selecionando uma porta livre.");
            return HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        }
    }
}
