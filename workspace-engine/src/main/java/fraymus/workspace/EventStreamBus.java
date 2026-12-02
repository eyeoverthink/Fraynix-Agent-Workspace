package fraymus.workspace;

import com.sun.net.httpserver.HttpExchange;
import org.json.JSONObject;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Loopback Server-Sent Events (SSE) publisher for live token streaming,
 * compute updates, model discovery, and agent status notifications.
 */
final class EventStreamBus implements AutoCloseable {
    private static final class Client {
        final BlockingQueue<String> queue = new LinkedBlockingQueue<>(512);
        final AtomicBoolean closed = new AtomicBoolean();
    }

    private final Set<Client> clients = ConcurrentHashMap.newKeySet();
    private final AtomicLong sequence = new AtomicLong();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "fraynix-sse-heartbeat");
        t.setDaemon(true);
        return t;
    });

    EventStreamBus() {
        heartbeat.scheduleWithFixedDelay(() -> {
            if (closed.get() || clients.isEmpty()) return;
            for (Client client : clients) {
                if (!client.closed.get()) client.queue.offer(": keepalive\n\n");
            }
        }, 15, 15, TimeUnit.SECONDS);
    }

    void publish(String eventType, JSONObject payload) {
        if (closed.get() || clients.isEmpty()) return;
        long id = sequence.incrementAndGet();
        JSONObject envelope = new JSONObject(payload == null ? "{}" : payload.toString());
        envelope.put("_seq", id).put("_at", Instant.now().toString());
        String frame = "id: " + id + "\nevent: " + eventType + "\ndata: " + envelope + "\n\n";
        for (Client client : clients) {
            if (client.closed.get()) continue;
            if (!client.queue.offer(frame)) {
                // Drop oldest frame if a slow client falls behind; never block inference threads.
                client.queue.poll();
                client.queue.offer(frame);
            }
        }
    }

    int subscriberCount() {
        return clients.size();
    }

    void handleSse(HttpExchange exchange) throws IOException {
        if (closed.get()) {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
            return;
        }
        exchange.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache, no-store");
        exchange.getResponseHeaders().set("Connection", "keep-alive");
        exchange.getResponseHeaders().set("X-Accel-Buffering", "no");
        exchange.sendResponseHeaders(200, 0);

        Client client = new Client();
        clients.add(client);
        try (OutputStream out = exchange.getResponseBody()) {
            String ready = "event: connected\ndata: "
                + new JSONObject().put("protocol", "fraynix-sse-v2").put("at", Instant.now().toString())
                + "\n\n";
            out.write(ready.getBytes(StandardCharsets.UTF_8));
            out.flush();
            while (!closed.get() && !client.closed.get()) {
                String frame = client.queue.poll(5, TimeUnit.SECONDS);
                if (frame == null) continue;
                out.write(frame.getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException disconnected) {
            // Client closed stream cleanly.
        } finally {
            client.closed.set(true);
            clients.remove(client);
            exchange.close();
        }
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) return;
        heartbeat.shutdownNow();
        for (Client client : clients) {
            client.closed.set(true);
            client.queue.offer(": shutdown\n\n");
        }
        clients.clear();
    }
}
