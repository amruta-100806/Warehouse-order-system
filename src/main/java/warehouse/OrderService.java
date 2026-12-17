package warehouse;

import java.sql.*;
import java.util.*;

/**
 * Places orders. Guarantees:
 *  1. Stock never goes below zero, even with many buyers at once.
 *  2. An order is all-or-nothing.
 *  3. Retrying a request with the same key never creates a second order.
 */
public class OrderService {
    public static class OutOfStockException extends Exception {
        OutOfStockException(String sku) { super("not enough stock for " + sku); }
    }

    public static class KeyReusedException extends Exception {
        KeyReusedException() { super("this key was already used for a different order"); }
    }

    private final Database db;

    public OrderService(Database db) { this.db = db; }

    public long placeOrder(String requestKey, Map<String, Integer> items)
            throws SQLException, OutOfStockException, KeyReusedException {
        if (requestKey == null || requestKey.isBlank()) throw new IllegalArgumentException("key is required");
        if (items.isEmpty()) throw new IllegalArgumentException("order is empty");
        if (items.values().stream().anyMatch(q -> q <= 0)) {
            throw new IllegalArgumentException("quantity must be positive");
        }
        // Sorted, so every transaction locks rows in the same order (avoids deadlock).
        SortedMap<String, Integer> sorted = new TreeMap<>(items);

        try (Connection c = db.connect()) {
            c.setAutoCommit(false);
            try {
                long id = insertOrder(c, requestKey, sorted.toString());
                for (Map.Entry<String, Integer> item : sorted.entrySet()) {
                    reserve(c, item.getKey(), item.getValue());
                    insertLine(c, id, item.getKey(), item.getValue());
                }
                c.commit();
                return id;
            } catch (SQLException e) {
                c.rollback();
                if ("23505".equals(e.getSQLState())) return existingOrder(c, requestKey, sorted.toString());
                throw e;
            } catch (OutOfStockException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    private long insertOrder(Connection c, String key, String items) throws SQLException {
        try (PreparedStatement p = c.prepareStatement(
                "INSERT INTO orders (request_key, items) VALUES (?, ?)", new String[] {"id"})) {
            p.setString(1, key);
            p.setString(2, items);
            p.executeUpdate();
            try (ResultSet r = p.getGeneratedKeys()) {
                r.next();
                return r.getLong(1);
            }
        }
    }

    /** The check and the subtraction happen in one statement, so two buyers cannot both win. */
    private void reserve(Connection c, String sku, int qty) throws SQLException, OutOfStockException {
        try (PreparedStatement p = c.prepareStatement(
                "UPDATE product SET stock = stock - ? WHERE sku = ? AND stock >= ?")) {
            p.setInt(1, qty);
            p.setString(2, sku);
            p.setInt(3, qty);
            if (p.executeUpdate() == 0) throw new OutOfStockException(sku);
        }
    }

    private void insertLine(Connection c, long id, String sku, int qty) throws SQLException {
        try (PreparedStatement p = c.prepareStatement("INSERT INTO order_line VALUES (?, ?, ?)")) {
            p.setLong(1, id);
            p.setString(2, sku);
            p.setInt(3, qty);
            p.executeUpdate();
        }
    }

    private long existingOrder(Connection c, String key, String items)
            throws SQLException, KeyReusedException {
        try (PreparedStatement p = c.prepareStatement("SELECT id, items FROM orders WHERE request_key = ?")) {
            p.setString(1, key);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next() || !r.getString("items").equals(items)) throw new KeyReusedException();
                return r.getLong("id");
            }
        }
    }

    public int stockOf(String sku) throws SQLException {
        try (Connection c = db.connect();
             PreparedStatement p = c.prepareStatement("SELECT stock FROM product WHERE sku = ?")) {
            p.setString(1, sku);
            try (ResultSet r = p.executeQuery()) {
                if (!r.next()) throw new NoSuchElementException("unknown sku " + sku);
                return r.getInt(1);
            }
        }
    }

    /** Shelf locations a worker must visit for one order. */
    public List<PickRoute.Spot> spotsFor(long orderId) throws SQLException {
        try (Connection c = db.connect(); PreparedStatement p = c.prepareStatement(
                "SELECT p.sku, p.aisle, p.shelf FROM order_line l JOIN product p ON p.sku = l.sku "
                        + "WHERE l.order_id = ? ORDER BY p.sku")) {
            p.setLong(1, orderId);
            try (ResultSet r = p.executeQuery()) {
                List<PickRoute.Spot> spots = new ArrayList<>();
                while (r.next()) {
                    spots.add(new PickRoute.Spot(r.getString(1), r.getInt(2), r.getInt(3)));
                }
                if (spots.isEmpty()) throw new NoSuchElementException("unknown order " + orderId);
                return spots;
            }
        }
    }
}
