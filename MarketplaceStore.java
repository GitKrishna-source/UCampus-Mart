import java.io.IOException;
import java.math.BigDecimal;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.function.Function;

abstract class MarketplaceStore {
    static MarketplaceStore forFile(Path path) {  
        return new FileStore(path);
    }

    abstract Marketplace load() throws IOException;

    abstract MarketplaceAnalytics loadAnalytics() throws IOException;

    abstract <T> T update(Function<Marketplace, T> change) throws IOException;

    private static final class FileStore extends MarketplaceStore {
        private static final String VERSION = "1";
        private static final Object FILE_UPDATE_MONITOR = new Object();

        private final Path dataFile;
        private final Path lockFile;

        private FileStore(Path path) {
            dataFile = path.toAbsolutePath().normalize();
            if (dataFile.getFileName() == null) {
                throw new IllegalArgumentException("Choose a file for marketplace data.");
            }
            lockFile = dataFile.resolveSibling(dataFile.getFileName() + ".lock");
        }

        @Override
        Marketplace load() throws IOException {
            Properties data = new Properties();
            try (var reader = Files.newBufferedReader(dataFile)) {
                data.load(reader);
                if (!VERSION.equals(required(data, "version"))) {
                    throw new IllegalArgumentException("Unsupported data format version.");
                }
                return new Marketplace(readUsers(data), readListings(data), readOffers(data),
                        readAdminCredential(data), readReviews(data));
            } catch (NoSuchFileException exception) {
                return new Marketplace();
            } catch (IllegalArgumentException exception) {
                throw new IOException("Invalid marketplace data in " + dataFile + ". " + exception.getMessage(),
                        exception);
            }
        }

        @Override
        MarketplaceAnalytics loadAnalytics() throws IOException {
            return MarketplaceAnalytics.fromMarketplace(load());
        }

        @Override
        <T> T update(Function<Marketplace, T> change) throws IOException {
            // The monitor coordinates threads in this JVM. The file lock coordinates separate processes.
            synchronized (FILE_UPDATE_MONITOR) {
                Files.createDirectories(dataFile.getParent());
                try (FileChannel channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                    var lock = channel.lock();
                    try {
                        Marketplace marketplace = load();
                        T result = change.apply(marketplace);
                        save(marketplace);
                        return result;
                    } finally {
                        lock.release();
                    }
                }
            }
        }

        private void save(Marketplace marketplace) throws IOException {
            Properties data = new Properties();
            data.setProperty("version", VERSION);
            writeAdminCredential(data, marketplace.adminCredential());
            writeUsers(data, marketplace.allUsers());
            writeListings(data, marketplace.allListings());
            writeOffers(data, marketplace.allOffers());
            writeReviews(data, marketplace.allReviews());
            Path temporary = Files.createTempFile(dataFile.getParent(), "marketplace-", ".tmp");
            try {
                try (var writer = Files.newBufferedWriter(temporary)) {
                    data.store(writer, "UCampus Mart");
                }
                Files.move(temporary, dataFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        }

        private static void writeAdminCredential(Properties data, Marketplace.AdminCredential admin) {
            if (admin == null) {
                return;
            }
            data.setProperty("admin.passwordHash", admin.passwordHash());
            data.setProperty("admin.passwordSalt", admin.passwordSalt());
            data.setProperty("admin.updatedAt", admin.updatedAt().toString());
        }

        private static void writeUsers(Properties data, List<User> users) {
            data.setProperty("user.count", Integer.toString(users.size()));
            for (int index = 0; index < users.size(); index++) {
                User user = users.get(index);
                String key = "user." + index + ".";
                data.setProperty(key + "handle", user.handle());
                data.setProperty(key + "fullName", user.fullName());
                data.setProperty(key + "email", user.email());
                data.setProperty(key + "passwordHash", user.passwordHash());
                data.setProperty(key + "passwordSalt", user.passwordSalt());
                data.setProperty(key + "role", user.role().name());
                data.setProperty(key + "createdAt", user.createdAt().toString());
            }
        }

        private static void writeListings(Properties data, List<Listing> listings) {
            data.setProperty("listing.count", Integer.toString(listings.size()));
            for (int index = 0; index < listings.size(); index++) {
                Listing listing = listings.get(index);
                String key = "listing." + index + ".";
                data.setProperty(key + "id", Integer.toString(listing.id()));
                data.setProperty(key + "owner", listing.owner());
                data.setProperty(key + "title", listing.title());
                data.setProperty(key + "category", listing.category());
                data.setProperty(key + "condition", listing.condition());
                data.setProperty(key + "ageMonths", Integer.toString(listing.ageMonths()));
                data.setProperty(key + "mode", listing.mode().name());
                data.setProperty(key + "status", listing.status().name());
                if (listing.price() != null) {
                    data.setProperty(key + "price", listing.price().toPlainString());
                }
            }
        }

        private static void writeOffers(Properties data, List<Marketplace.Offer> offers) {
            data.setProperty("offer.count", Integer.toString(offers.size()));
            for (int index = 0; index < offers.size(); index++) {
                Marketplace.Offer offer = offers.get(index);
                String key = "offer." + index + ".";
                data.setProperty(key + "id", Integer.toString(offer.id()));
                data.setProperty(key + "requester", offer.requester());
                data.setProperty(key + "targetId", Integer.toString(offer.targetId()));
                data.setProperty(key + "status", offer.status().name());
                if (offer.isExchange()) {
                    data.setProperty(key + "offeredId", Integer.toString(offer.offeredId()));
                }
            }
        }

        private static void writeReviews(Properties data, List<Review> reviews) {
            data.setProperty("review.count", Integer.toString(reviews.size()));
            for (int index = 0; index < reviews.size(); index++) {
                Review review = reviews.get(index);
                String key = "review." + index + ".";
                data.setProperty(key + "id", Integer.toString(review.id()));
                data.setProperty(key + "offerId", Integer.toString(review.offerId()));
                data.setProperty(key + "reviewer", review.reviewer());
                data.setProperty(key + "reviewee", review.reviewee());
                data.setProperty(key + "rating", Integer.toString(review.rating()));
                data.setProperty(key + "comment", review.comment());
                data.setProperty(key + "createdAt", review.createdAt().toString());
            }
        }

        private static Marketplace.AdminCredential readAdminCredential(Properties data) {
            String hash = data.getProperty("admin.passwordHash");
            if (hash == null) {
                return null;
            }
            return new Marketplace.AdminCredential(
                    hash,
                    required(data, "admin.passwordSalt"),
                    Instant.parse(required(data, "admin.updatedAt")));
        }

        private static List<User> readUsers(Properties data) {
            if (data.getProperty("user.count") == null) {
                return List.of();
            }
            int count = count(data, "user.count");
            List<User> users = new ArrayList<>();
            for (int index = 0; index < count; index++) {
                String key = "user." + index + ".";
                users.add(new User(
                        required(data, key + "handle"),
                        required(data, key + "fullName"),
                        required(data, key + "email"),
                        required(data, key + "passwordHash"),
                        required(data, key + "passwordSalt"),
                        User.Role.valueOf(required(data, key + "role")),
                        Instant.parse(required(data, key + "createdAt"))));
            }
            return users;
        }

        private static List<Listing> readListings(Properties data) {
            int count = count(data, "listing.count");
            List<Listing> listings = new ArrayList<>();
            for (int index = 0; index < count; index++) {
                String key = "listing." + index + ".";
                String price = data.getProperty(key + "price");
                listings.add(new Listing(
                        Integer.parseInt(required(data, key + "id")),
                        Marketplace.studentHandle(required(data, key + "owner")),
                        required(data, key + "title"),
                        required(data, key + "category"),
                        required(data, key + "condition"),
                        Integer.parseInt(required(data, key + "ageMonths")),
                        Listing.Mode.valueOf(required(data, key + "mode")),
                        price == null ? null : new BigDecimal(price),
                        Listing.Status.valueOf(required(data, key + "status"))));
            }
            return listings;
        }

        private static List<Marketplace.Offer> readOffers(Properties data) {
            int count = count(data, "offer.count");
            List<Marketplace.Offer> offers = new ArrayList<>();
            for (int index = 0; index < count; index++) {
                String key = "offer." + index + ".";
                String offeredId = data.getProperty(key + "offeredId");
                offers.add(new Marketplace.Offer(
                        Integer.parseInt(required(data, key + "id")),
                        required(data, key + "requester"),
                        Integer.parseInt(required(data, key + "targetId")),
                        offeredId == null ? null : Integer.valueOf(offeredId),
                        Marketplace.OfferStatus.valueOf(required(data, key + "status"))));
            }
            return offers;
        }

        private static List<Review> readReviews(Properties data) {
            if (data.getProperty("review.count") == null) {
                return List.of();
            }
            int count = count(data, "review.count");
            List<Review> reviews = new ArrayList<>();
            for (int index = 0; index < count; index++) {
                String key = "review." + index + ".";
                reviews.add(new Review(
                        Integer.parseInt(required(data, key + "id")),
                        Integer.parseInt(required(data, key + "offerId")),
                        required(data, key + "reviewer"),
                        required(data, key + "reviewee"),
                        Integer.parseInt(required(data, key + "rating")),
                        required(data, key + "comment"),
                        Instant.parse(required(data, key + "createdAt"))));
            }
            return reviews;
        }

        private static int count(Properties data, String key) {
            int count = Integer.parseInt(required(data, key));
            if (count < 0) {
                throw new IllegalArgumentException("Negative value for " + key + ".");
            }
            return count;
        }

        private static String required(Properties data, String key) {
            String value = data.getProperty(key);
            if (value == null) {
                throw new IllegalArgumentException("Missing " + key + ".");
            }
            return value;
        }
    }
}
