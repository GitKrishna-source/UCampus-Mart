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
import java.util.Objects;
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
    MarketplaceAnalytics loadAnalytics() throws IOException {
        return inTransaction(DBConnection::queryAnalytics);
    }

    @Override
    <T> T update(Function<Marketplace, T> change) throws IOException {
        return inTransaction(connection -> {
            lockMarketplace(connection);
            Marketplace marketplace = readMarketplace(connection);
            Marketplace.AdminCredential originalAdmin = marketplace.adminCredential();
            Set<User> originalUsers = Set.copyOf(marketplace.allUsers());
            Set<Listing> originalListings = Set.copyOf(marketplace.allListings());
            Set<Marketplace.Offer> originalOffers = Set.copyOf(marketplace.allOffers());
            Set<Review> originalReviews = Set.copyOf(marketplace.allReviews());
            T result = change.apply(marketplace);
            saveAdminCredential(connection, marketplace.adminCredential(), originalAdmin);
            saveUsers(connection, marketplace.allUsers(), originalUsers);
            saveListings(connection, marketplace.allListings(), originalListings);
            saveOffers(connection, marketplace.allOffers(), originalOffers);
            saveReviews(connection, marketplace.allReviews(), originalReviews);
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
            return new Marketplace(
                    readUsers(connection),
                    readListings(connection),
                    readOffers(connection),
                    readAdminCredential(connection),
                    readReviews(connection));
        } catch (IllegalArgumentException exception) {
            throw new SQLException("Invalid marketplace data. " + exception.getMessage(), exception);
        }
    }

    private static Marketplace.AdminCredential readAdminCredential(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("""
                     SELECT password_hash, password_salt, updated_at
                     FROM admin_settings WHERE id = 1
                     """)) {
            if (!rows.next()) {
                return null;
            }
            Timestamp updatedAt = rows.getTimestamp("updated_at");
            return new Marketplace.AdminCredential(
                    rows.getString("password_hash"),
                    rows.getString("password_salt"),
                    updatedAt == null ? Instant.EPOCH : updatedAt.toInstant());
        }
    }

    private static MarketplaceAnalytics queryAnalytics(Connection connection) throws SQLException {
        int totalUsers = querySingleInt(connection, "SELECT COUNT(*) FROM users");

        int totalListings = 0;
        int available = 0;
        int sold = 0;
        int exchanged = 0;
        int removed = 0;
        BigDecimal completedGmv = BigDecimal.ZERO;
        BigDecimal activeValue = BigDecimal.ZERO;
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("""
                     SELECT
                         COUNT(*) AS total_listings,
                         COALESCE(SUM(CASE WHEN status = 'AVAILABLE' THEN 1 ELSE 0 END), 0) AS available_count,
                         COALESCE(SUM(CASE WHEN status = 'SOLD' THEN 1 ELSE 0 END), 0) AS sold_count,
                         COALESCE(SUM(CASE WHEN status = 'EXCHANGED' THEN 1 ELSE 0 END), 0) AS exchanged_count,
                         COALESCE(SUM(CASE WHEN status = 'REMOVED' THEN 1 ELSE 0 END), 0) AS removed_count,
                         COALESCE(SUM(CASE WHEN status = 'SOLD' AND price IS NOT NULL
                             THEN CAST(price AS DECIMAL(15,2)) ELSE 0 END), 0.00) AS completed_gmv,
                         COALESCE(SUM(CASE WHEN status = 'AVAILABLE' AND price IS NOT NULL
                             THEN CAST(price AS DECIMAL(15,2)) ELSE 0 END), 0.00) AS active_value
                     FROM listings
                     """)) {
            if (rows.next()) {
                totalListings = rows.getInt("total_listings");
                available = rows.getInt("available_count");
                sold = rows.getInt("sold_count");
                exchanged = rows.getInt("exchanged_count");
                removed = rows.getInt("removed_count");
                completedGmv = rows.getBigDecimal("completed_gmv");
                activeValue = rows.getBigDecimal("active_value");
            }
        }

        int totalOffers = 0;
        int pendingOffers = 0;
        int acceptedOffers = 0;
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("""
                     SELECT
                         COUNT(*) AS total_offers,
                         COALESCE(SUM(CASE WHEN status = 'PENDING' THEN 1 ELSE 0 END), 0) AS pending_count,
                         COALESCE(SUM(CASE WHEN status = 'ACCEPTED' THEN 1 ELSE 0 END), 0) AS accepted_count
                     FROM offers
                     """)) {
            if (rows.next()) {
                totalOffers = rows.getInt("total_offers");
                pendingOffers = rows.getInt("pending_count");
                acceptedOffers = rows.getInt("accepted_count");
            }
        }

        List<MarketplaceAnalytics.CategoryMetric> topCategories = new ArrayList<>();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("""
                     SELECT category, COUNT(*) AS listing_count
                     FROM listings
                     GROUP BY category
                     ORDER BY listing_count DESC, category ASC
                     LIMIT 3
                     """)) {
            while (rows.next()) {
                topCategories.add(new MarketplaceAnalytics.CategoryMetric(
                        rows.getString("category"),
                        rows.getInt("listing_count")));
            }
        }

        List<MarketplaceAnalytics.LeaderboardEntry> topSellers = queryLeaderboard(connection, """
                SELECT
                    owner AS handle,
                    COUNT(*) AS deal_count,
                    COALESCE(SUM(CASE WHEN status = 'SOLD' AND price IS NOT NULL
                        THEN CAST(price AS DECIMAL(15,2)) ELSE 0 END), 0.00) AS total_volume
                FROM listings
                WHERE status IN ('SOLD', 'EXCHANGED')
                GROUP BY owner
                ORDER BY deal_count DESC, total_volume DESC, owner ASC
                LIMIT 5
                """);

        List<MarketplaceAnalytics.LeaderboardEntry> topBuyers = queryLeaderboard(connection, """
                SELECT
                    o.requester AS handle,
                    COUNT(*) AS deal_count,
                    COALESCE(SUM(CASE WHEN o.offered_id IS NULL AND l.price IS NOT NULL
                        THEN CAST(l.price AS DECIMAL(15,2)) ELSE 0 END), 0.00) AS total_volume
                FROM offers o
                JOIN listings l ON l.id = o.target_id
                WHERE o.status = 'ACCEPTED'
                GROUP BY o.requester
                ORDER BY deal_count DESC, total_volume DESC, o.requester ASC
                LIMIT 5
                """);

        var summary = new MarketplaceAnalytics.ListingSummary(
                totalUsers, totalListings, available, sold, exchanged, removed,
                completedGmv, activeValue, totalOffers, pendingOffers, acceptedOffers);
        return new MarketplaceAnalytics(summary, List.copyOf(topCategories), topSellers, topBuyers);
    }

    private static int querySingleInt(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery(sql)) {
            return rows.next() ? rows.getInt(1) : 0;
        }
    }

    private static List<MarketplaceAnalytics.LeaderboardEntry> queryLeaderboard(Connection connection, String sql)
            throws SQLException {
        List<MarketplaceAnalytics.LeaderboardEntry> entries = new ArrayList<>();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                entries.add(new MarketplaceAnalytics.LeaderboardEntry(
                        rows.getString("handle"),
                        rows.getInt("deal_count"),
                        rows.getBigDecimal("total_volume")));
            }
        }
        return List.copyOf(entries);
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

    private static List<Review> readReviews(Connection connection) throws SQLException {
        List<Review> reviews = new ArrayList<>();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("""
                     SELECT id, offer_id, reviewer, reviewee, rating, comment, created_at
                     FROM reviews ORDER BY id
                     """)) {
            while (rows.next()) {
                Timestamp createdAt = rows.getTimestamp("created_at");
                reviews.add(new Review(
                        rows.getInt("id"),
                        rows.getInt("offer_id"),
                        rows.getString("reviewer"),
                        rows.getString("reviewee"),
                        rows.getInt("rating"),
                        rows.getString("comment"),
                        createdAt == null ? Instant.EPOCH : createdAt.toInstant()));
            }
        }
        return reviews;
    }

    private static void saveAdminCredential(
            Connection connection,
            Marketplace.AdminCredential current,
            Marketplace.AdminCredential original) throws SQLException {
        if (current == null || Objects.equals(current, original)) {
            return;
        }
        try (var statement = connection.prepareStatement("""
                INSERT INTO admin_settings (id, password_hash, password_salt, updated_at)
                VALUES (1, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                    password_hash = ?,
                    password_salt = ?,
                    updated_at = ?
                """)) {
            Timestamp updatedAt = Timestamp.from(current.updatedAt());
            statement.setString(1, current.passwordHash());
            statement.setString(2, current.passwordSalt());
            statement.setTimestamp(3, updatedAt);
            statement.setString(4, current.passwordHash());
            statement.setString(5, current.passwordSalt());
            statement.setTimestamp(6, updatedAt);
            statement.executeUpdate();
        }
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

    private static void saveReviews(Connection connection, List<Review> reviews, Set<Review> original)
            throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO reviews (id, offer_id, reviewer, reviewee, rating, comment, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE rating = ?, comment = ?
                """)) {
            for (Review review : reviews) {
                if (original.contains(review)) {
                    continue;
                }
                statement.setInt(1, review.id());
                statement.setInt(2, review.offerId());
                statement.setString(3, review.reviewer());
                statement.setString(4, review.reviewee());
                statement.setInt(5, review.rating());
                statement.setString(6, review.comment());
                statement.setTimestamp(7, Timestamp.from(review.createdAt()));
                statement.setInt(8, review.rating());
                statement.setString(9, review.comment());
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
