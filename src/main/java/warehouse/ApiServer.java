package warehouse;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/** Small HTTP layer. All business rules live in OrderService. */
public class ApiServer {
    public static void main(String[] args) throws Exception {
        Database db = new Database("jdbc:h2:./data/warehouse");
        OrderService orders = new OrderService(db);
        seed(db);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8080), 0);
        server.createContext("/orders", ex -> handle(ex, orders));
        server.setExecutor(Executors.newFixedThreadPool(8));
        server.start();
        System.out.println("Listening on http://localhost:8080");
    }

    /** Adds demo products once, so restarting does not refill the stock. */
    private static void seed(Database db) throws Exception {
        try (var c = db.connect(); var s = c.createStatement();
             var r = s.executeQuery("SELECT COUNT(*) FROM product")) {
            r.next();
            if (r.getInt(1) > 0) return;
        }
        db.addProduct("BOOK", 50, 1, 18);
        db.addProduct("PHONE", 5, 4, 2);
        db.addProduct("LAMP", 20, 2, 9);
        db.addProduct("MUG", 100, 5, 15);
    }

    /** POST /orders with body BOOK:2,MUG:1   or   GET /orders/{id}/route */
    private static void handle(HttpExchange ex, OrderService orders) throws IOException {
        try {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            if (method.equals("POST") && path.equals("/orders")) {
                String body = new String(ex.getRequestBody().readNBytes(1000), StandardCharsets.UTF_8);
                long id = orders.placeOrder(ex.getRequestHeaders().getFirst("Idempotency-Key"), parse(body));
                send(ex, 201, "{\"orderId\": " + id + "}");
            } else if (method.equals("GET") && path.matches("/orders/\\d+/route")) {
                var route = PickRoute.optimise(orders.spotsFor(Long.parseLong(path.split("/")[2])));
                String stops = route.stream().map(s -> "\"" + s.sku() + "\"").collect(Collectors.joining(", "));
                send(ex, 200, "{\"stops\": [" + stops + "], \"distance\": " + PickRoute.length(route) + "}");
            } else {
                send(ex, 404, error("not found"));
            }
        } catch (IllegalArgumentException e) {
            send(ex, 400, error("bad request"));
        } catch (NoSuchElementException e) {
            send(ex, 404, error("not found"));
        } catch (OrderService.OutOfStockException | OrderService.KeyReusedException e) {
            send(ex, 409, error(e instanceof OrderService.KeyReusedException
                    ? "idempotency key reused" : "out of stock or unknown product"));
        } catch (Exception e) {
            e.printStackTrace();
            send(ex, 500, error("server error"));
        }
    }

    static Map<String, Integer> parse(String body) {
        Map<String, Integer> items = new HashMap<>();
        for (String part : body.trim().split(",")) {
            String[] pair = part.split(":");
            if (pair.length != 2) throw new IllegalArgumentException("use SKU:quantity");
            items.merge(pair[0].trim(), Integer.parseInt(pair[1].trim()), Math::addExact);
        }
        return items;
    }

    private static String error(String message) {
        return "{\"error\": \"" + message + "\"}";
    }

    private static void send(HttpExchange ex, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (var out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }
}
