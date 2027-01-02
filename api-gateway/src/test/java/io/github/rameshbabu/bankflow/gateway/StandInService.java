package io.github.rameshbabu.bankflow.gateway;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import org.springframework.http.HttpHeaders;

/** A small web server that plays a service. It remembers every request and gives the answer a test has chosen. */
class StandInService {

    record Received(String method, String address, HttpHeaders headers, String body) {}

    record Answer(int status, String contentType, String body) {}

    private final HttpServer server;
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private volatile Answer answer;
    private volatile long delayMillis;

    StandInService() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor()); // so a slow answer blocks no other
        server.start();
        reset();
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    List<Received> received() {
        return received;
    }

    void willAnswer(int status, String contentType, String body) {
        answer = new Answer(status, contentType, body);
    }

    void willTake(long millis) {
        delayMillis = millis;
    }

    final void reset() {
        received.clear();
        willAnswer(200, "application/json", "{}");
        willTake(0);
    }

    void stop() {
        server.stop(0);
    }

    private void handle(HttpExchange call) throws IOException {
        HttpHeaders headers = new HttpHeaders();
        call.getRequestHeaders().forEach(headers::addAll);
        String body = new String(call.getRequestBody().readAllBytes());
        received.add(new Received(call.getRequestMethod(), call.getRequestURI().toString(), headers, body));
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }

        byte[] bytes = answer.body().getBytes();
        call.getResponseHeaders().add("Content-Type", answer.contentType());
        call.getResponseHeaders().add("Location", "/api/v1/somewhere");
        call.getResponseHeaders().add("Retry-After", "7");
        call.sendResponseHeaders(answer.status(), bytes.length);
        call.getResponseBody().write(bytes);
        call.close();
    }
}
