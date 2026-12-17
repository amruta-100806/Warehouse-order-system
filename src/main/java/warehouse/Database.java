package warehouse;

import java.sql.*;

/** Opens connections and creates the tables. */
public class Database {
    private final String url;

    public Database(String url) throws SQLException {
        this.url = url;
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS product (sku VARCHAR(20) PRIMARY KEY, "
                    + "stock INT NOT NULL CHECK (stock >= 0), aisle INT NOT NULL, shelf INT NOT NULL)");
            s.execute("CREATE TABLE IF NOT EXISTS orders (id BIGINT AUTO_INCREMENT PRIMARY KEY, "
                    + "request_key VARCHAR(64) NOT NULL UNIQUE, items VARCHAR(1000) NOT NULL)");
            s.execute("CREATE TABLE IF NOT EXISTS order_line (order_id BIGINT NOT NULL REFERENCES orders(id), "
                    + "sku VARCHAR(20) NOT NULL REFERENCES product(sku), quantity INT NOT NULL, "
                    + "PRIMARY KEY (order_id, sku))");
        }
    }

    public Connection connect() throws SQLException {
        return DriverManager.getConnection(url);
    }

    public void addProduct(String sku, int stock, int aisle, int shelf) throws SQLException {
        try (Connection c = connect(); PreparedStatement p =
                c.prepareStatement("MERGE INTO product KEY (sku) VALUES (?, ?, ?, ?)")) {
            p.setString(1, sku);
            p.setInt(2, stock);
            p.setInt(3, aisle);
            p.setInt(4, shelf);
            p.executeUpdate();
        }
    }
}
