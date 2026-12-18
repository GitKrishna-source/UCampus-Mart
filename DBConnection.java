import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

final class DBConnection extends MarketplaceStore {
    private static final String DEFAULT_URL = "jdbc:mysql://127.0.0.1:3306/ucampus_mart";
    private static final String DEFAULT_USER = "root";

    private final String url;
    private final String user;
    private final String password;

    private DBConnection(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    static DBConnection fromEnvironment(Supplier<String> readPassword) {
        String url = System.getenv("UCAMPUS_DB_URL");
        String user = System.getenv("UCAMPUS_DB_USER");
        String password = System.getenv("UCAMPUS_DB_PASSWORD");
        if (url == null || url.isBlank()) {
            url = DEFAULT_URL;
        }
        if (!url.startsWith("jdbc:mysql://")) {
            throw new IllegalArgumentException("UCAMPUS_DB_URL must be a jdbc:mysql:// URL.");
        }
        if (user == null || user.isBlank()) {
            user = DEFAULT_USER;
        }
        if (password == null) {
            password = readPassword.get();
        }
        return new DBConnection(url, user, password);
    }

    @Override
    Marketplace load() throws IOException {
        return inTransaction(DBConnection::readMarketplace);
    }

    @Override
    <T> T update(Function<Marketplace, T> change) throws IOException {
        return inTransaction(connection -> {
            lockMarketplace(connection);
            Marketplace marketplace = readMarketplace(connection);
            Set<User> originalUsers = Set.copyOf(marketplace.allUsers());
            Set<Listing> originalListings = Set.copyOf(marketplace.allListings());
            Set<Marketplace.Offer> originalOffers = Set.copyOf(marketplace.allOffers());
            T result = change.apply(marketplace);
            saveUsers(connection, marketplace.allUsers(), originalUsers);
            saveListings(connection, marketplace.allListings(), originalListings);
            saveOffers(connection, marketplace.allOffers(), originalOffers);
            return result;
        });
    }

    private <T> T inTransaction(SqlOperation<T> operation) throws IOException {
        try (Connection connection = DriverManager.getConnection(url, user, password)) {
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            connection.setAutoCommit(false);
            try {
                T result = operation.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    exception.addSuppressed(rollbackFailure);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            String hint = "42S02".equals(exception.getSQLState())
                    ? " Run database/schema.sql to create or update the required tables."
                    : "";
            throw new IOException("MySQL (" + exception.getSQLState() + "): " + exception.getMessage() + hint,
                    exception);
        }
    }

    private static void lockMarketplace(Connection connection) throws SQLException {
        // Serialize writers before loading their snapshot so they cannot reuse IDs or accept competing offers.
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT id FROM marketplace_lock WHERE id = 1 FOR UPDATE")) {
            if (!rows.next()) {
                throw new SQLException("Marketplace lock row is missing. Apply database/schema.sql.");
            }
        }
    }

    private static Marketplace readMarketplace(Connection connection) throws SQLException {
        try {
            return new Marketplace(readUsers(connection), readListings(connection), readOffers(connection));
        } catch (IllegalArgumentException exception) {
            throw new SQLException("Invalid marketplace data. " + exception.getMessage(), exception);
        }
    }

    private static List<User> readUsers(Connection connection) throws SQLException {
        List<User> users = new ArrayList<>();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("""
                     SELECT handle, full_name, email, password_hash, password_salt, role, created_at
                     FROM users ORDER BY created_at, handle
                     """)) {
            while (rows.next()) {
                Timestamp createdAt = rows.getTimestamp("created_at");
                users.add(new User(
                        rows.getString("handle"),
                        rows.getString("full_name"),
                        rows.getString("email"),
                        rows.getString("password_hash"),
                        rows.getString("password_salt"),
                        User.Role.valueOf(rows.getString("role")),
                        createdAt == null ? Instant.EPOCH : createdAt.toInstant()));
            }
        }
        return users;
    }

    private static List<Listing> readListings(Connection connection) throws SQLException {
        List<Listing> listings = new ArrayList<>();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("""
                     SELECT id, owner, title, category, item_condition, age_months, mode, price, status
                     FROM listings ORDER BY id
                     """)) {
            while (rows.next()) {
                String price = rows.getString("price");
                listings.add(new Listing(rows.getInt("id"), Marketplace.studentHandle(rows.getString("owner")),
                        rows.getString("title"), rows.getString("category"), rows.getString("item_condition"),
                        rows.getInt("age_months"), Listing.Mode.valueOf(rows.getString("mode")),
                        price == null ? null : new BigDecimal(price), Listing.Status.valueOf(rows.getString("status"))));
            }
        }
        return listings;
    }

    private static List<Marketplace.Offer> readOffers(Connection connection) throws SQLException {
        List<Marketplace.Offer> offers = new ArrayList<>();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT id, requester, target_id, offered_id, status FROM offers ORDER BY id")) {
            while (rows.next()) {
                offers.add(new Marketplace.Offer(rows.getInt("id"), rows.getString("requester"),
                        rows.getInt("target_id"), rows.getObject("offered_id", Integer.class),
                        Marketplace.OfferStatus.valueOf(rows.getString("status"))));
            }
        }
        return offers;
    }

    private static void saveUsers(Connection connection, List<User> users, Set<User> original)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO users (handle, full_name, email, password_hash, password_salt, role, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    full_name = ?,
                    email = ?,
                    password_hash = ?,
                    password_salt = ?,
                    role = ?
                """)) {
            for (User user : users) {
                if (original.contains(user)) {
                    continue;
                }
                String role = user.role().name();
                statement.setString(1, user.handle());
                statement.setString(2, user.fullName());
                statement.setString(3, user.email());
                statement.setString(4, user.passwordHash());
                statement.setString(5, user.passwordSalt());
                statement.setString(6, role);
                statement.setTimestamp(7, Timestamp.from(user.createdAt()));
                statement.setString(8, user.fullName());
                statement.setString(9, user.email());
                statement.setString(10, user.passwordHash());
                statement.setString(11, user.passwordSalt());
                statement.setString(12, role);
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static void saveListings(Connection connection, List<Listing> listings, Set<Listing> original)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO listings (id, owner, title, category, item_condition, age_months, mode, price, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE status = ?
                """)) {
            for (Listing listing : listings) {
                if (original.contains(listing)) {
                    continue;
                }
                String status = listing.status().name();
                statement.setInt(1, listing.id());
                statement.setString(2, listing.owner());
                statement.setString(3, listing.title());
                statement.setString(4, listing.category());
                statement.setString(5, listing.condition());
                statement.setInt(6, listing.ageMonths());
                statement.setString(7, listing.mode().name());
                statement.setString(8, listing.price() == null ? null : listing.price().toPlainString());
                statement.setString(9, status);
                statement.setString(10, status);
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static void saveOffers(Connection connection, List<Marketplace.Offer> offers, Set<Marketplace.Offer> original)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO offers (id, requester, target_id, offered_id, status)
                VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE status = ?
                """)) {
            for (Marketplace.Offer offer : offers) {
                if (original.contains(offer)) {
                    continue;
                }
                String status = offer.status().name();
                statement.setInt(1, offer.id());
                statement.setString(2, offer.requester());
                statement.setInt(3, offer.targetId());
                statement.setObject(4, offer.offeredId(), Types.INTEGER);
                statement.setString(5, status);
                statement.setString(6, status);
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    @FunctionalInterface
    private interface SqlOperation<T> {
        T run(Connection connection) throws SQLException;
    }
}
