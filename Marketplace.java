import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class Marketplace {
    public enum OfferStatus {
        PENDING, ACCEPTED, DECLINED, ITEM_UNAVAILABLE
    }

    public record Offer(int id, String requester, int targetId, Integer offeredId, OfferStatus status) {
        public Offer {
            if (id < 1 || targetId < 1 || (offeredId != null && (offeredId < 1 || offeredId == targetId))) {
                throw new IllegalArgumentException("Invalid listing or offer ID.");
            }
            requester = studentHandle(requester);
            if (status == null) {
                throw new IllegalArgumentException("Offer status is required.");
            }
        }

        public boolean isExchange() {
            return offeredId != null;
        }

        boolean involves(int listingId) {
            return targetId == listingId || (offeredId != null && offeredId == listingId);
        }

        Offer withStatus(OfferStatus result) {
            return new Offer(id, requester, targetId, offeredId, result);
        }
    }

    public record AdminCredential(String passwordHash, String passwordSalt, Instant updatedAt) {
        public AdminCredential {
            passwordHash = Listing.required(passwordHash, "Admin password hash");
            passwordSalt = Listing.required(passwordSalt, "Admin password salt");
            if (updatedAt == null) {
                throw new IllegalArgumentException("Admin password update time is required.");
            }
        }
    }

    private final Map<String, User> users = new LinkedHashMap<>();
    private final Map<Integer, Listing> listings = new LinkedHashMap<>();
    private final MarketplaceOffers offers;
    private final Map<Integer, Review> reviews = new LinkedHashMap<>();
    private AdminCredential adminCredential;
    private int lastListingId;
    private int lastReviewId;

    public Marketplace() {
        this(List.of(), List.of(), List.of(), null, List.of());
    }

    Marketplace(List<Listing> savedListings, List<Offer> savedOffers) {
        this(List.of(), savedListings, savedOffers, null, List.of());
    }

    Marketplace(List<User> savedUsers, List<Listing> savedListings, List<Offer> savedOffers) {
        this(savedUsers, savedListings, savedOffers, null, List.of());
    }

    Marketplace(List<User> savedUsers, List<Listing> savedListings, List<Offer> savedOffers,
            AdminCredential adminCredential) {
        this(savedUsers, savedListings, savedOffers, adminCredential, List.of());
    }

    Marketplace(List<User> savedUsers, List<Listing> savedListings, List<Offer> savedOffers,
            AdminCredential adminCredential, List<Review> savedReviews) {
        this.adminCredential = adminCredential;
        for (User user : savedUsers) {
            if (users.putIfAbsent(user.handle(), user) != null) {
                throw new IllegalArgumentException("Duplicate user handle '" + user.handle() + "'.");
            }
        }
        for (Listing listing : savedListings) {
            if (listings.putIfAbsent(listing.id(), listing) != null) {
                throw new IllegalArgumentException("Duplicate listing ID " + listing.id() + ".");
            }
            lastListingId = Math.max(lastListingId, listing.id());
        }
        offers = new MarketplaceOffers(this, savedOffers);
        for (Review review : savedReviews) {
            offers.offer(review.offerId());
            if (reviews.putIfAbsent(review.id(), review) != null) {
                throw new IllegalArgumentException("Duplicate review ID " + review.id() + ".");
            }
            lastReviewId = Math.max(lastReviewId, review.id());
        }
    }

    public static String studentHandle(String input) {
        String handle = Listing.required(input, "Student handle");
        if (!handle.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,23}")) {
            throw new IllegalArgumentException("Use 1 to 24 letters, numbers, underscores or hyphens. "
                    + "Start with a letter or number.");
        }
        return handle.toLowerCase(Locale.ROOT);
    }

    public synchronized User registerUser(String handle, String fullName, String email, String rawPassword) {
        String normalizedHandle = studentHandle(handle);
        if (users.containsKey(normalizedHandle)) {
            throw new IllegalArgumentException("Student handle '" + normalizedHandle + "' is already registered.");
        }
        String normalizedEmail = User.validEmail(email);
        boolean emailExists = users.values().stream()
                .anyMatch(existing -> existing.email().equals(normalizedEmail));
        if (emailExists) {
            throw new IllegalArgumentException("An account with email '" + normalizedEmail + "' already exists.");
        }
        PasswordHasher.validateRawPassword(rawPassword);
        String salt = PasswordHasher.generateSalt();
        String hash = PasswordHasher.hash(rawPassword, salt);
        User user = new User(normalizedHandle, fullName, normalizedEmail, hash, salt,
                User.Role.STUDENT, Instant.now().truncatedTo(ChronoUnit.SECONDS));
        users.put(user.handle(), user);
        return user;
    }

    public synchronized User authenticateUser(String handle, String rawPassword) {
        String normalizedHandle = studentHandle(handle);
        if (rawPassword == null || rawPassword.isBlank()) {
            throw new IllegalArgumentException("Password is required.");
        }
        User user = users.get(normalizedHandle);
        if (user == null || !PasswordHasher.verify(rawPassword, user.passwordHash(), user.passwordSalt())) {
            throw new IllegalArgumentException("Invalid student handle or password.");
        }
        return user;
    }

    public synchronized User changePassword(String handle, String currentPassword, String newPassword) {
        User existing = authenticateUser(handle, currentPassword);
        PasswordHasher.validateRawPassword(newPassword);
        if (currentPassword.equals(newPassword)) {
            throw new IllegalArgumentException("New password must be different from your current password.");
        }
        String salt = PasswordHasher.generateSalt();
        String hash = PasswordHasher.hash(newPassword, salt);
        User updated = new User(existing.handle(), existing.fullName(), existing.email(),
                hash, salt, existing.role(), existing.createdAt());
        users.put(updated.handle(), updated);
        return updated;
    }

    public synchronized User user(String handle) {
        String normalizedHandle = studentHandle(handle);
        User user = users.get(normalizedHandle);
        if (user == null) {
            throw new IllegalArgumentException("User '" + normalizedHandle + "' was not found.");
        }
        return user;
    }

    public synchronized Listing postListing(String owner, String title, String category, String condition,
                                         int ageMonths, Listing.Mode mode, BigDecimal price) {
        Listing listing = new Listing(lastListingId + 1, studentHandle(owner), title, category,
                condition, ageMonths, mode, price, Listing.Status.AVAILABLE);
        listings.put(listing.id(), listing);
        lastListingId = listing.id();
        return listing;
    }

    public synchronized Listing removeListing(String student, int listingId) {
        String owner = studentHandle(student);
        Listing listing = availableListing(listingId);
        if (!listing.owner().equals(owner)) {
            throw new IllegalArgumentException("You can only remove your own listings.");
        }
        Listing removed = listing.withStatus(Listing.Status.REMOVED);
        listings.put(listingId, removed);
        offers.invalidatePendingOffers(listingId, null);
        return removed;
    }

    public synchronized List<Listing> searchAvailable(String query) {
        String text = query.strip().toLowerCase(Locale.ROOT);
        return listings.values().stream()
                .filter(Listing::isAvailable)
                .filter(listing -> listing.title().toLowerCase(Locale.ROOT).contains(text)
                        || listing.category().toLowerCase(Locale.ROOT).contains(text))
                .toList();
    }

    public synchronized List<Listing> listingsByOwner(String student) {
        String owner = studentHandle(student);
        return listings.values().stream().filter(listing -> listing.owner().equals(owner)).toList();
    }

    public synchronized Listing listing(int id) {
        Listing listing = listings.get(id);
        if (listing == null) {
            throw new IllegalArgumentException("Listing #" + id + " was not found.");
        }
        return listing;
    }

    public synchronized List<Offer> offersFor(String student) {
        return offers.forStudent(student);
    }

    public synchronized Offer requestPurchase(String student, int listingId) {
        return offers.submit(student, listingId, null);
    }

    public synchronized Offer proposeExchange(String student, int listingId, int offeredListingId) {
        return offers.submit(student, listingId, offeredListingId);
    }

    public synchronized Offer decideOffer(String student, int offerId, boolean accept) {
        return offers.decide(student, offerId, accept);
    }

    public synchronized List<Offer> reviewableOffersFor(String student) {
        String handle = studentHandle(student);
        return offers.forStudent(handle).stream()
                .filter(offer -> offer.status() == OfferStatus.ACCEPTED)
                .filter(offer -> reviews.values().stream()
                        .noneMatch(review -> review.offerId() == offer.id() && review.reviewer().equals(handle)))
                .toList();
    }

    public synchronized Review submitReview(String reviewerHandle, int offerId, int rating, String comment) {
        String reviewer = studentHandle(reviewerHandle);
        Offer offer = offers.offer(offerId);
        if (offer.status() != OfferStatus.ACCEPTED) {
            throw new IllegalArgumentException("You can only review completed (accepted) deals.");
        }
        String owner = listing(offer.targetId()).owner();
        String reviewee;
        if (reviewer.equals(offer.requester())) {
            reviewee = owner;
        } else if (reviewer.equals(owner)) {
            reviewee = offer.requester();
        } else {
            throw new IllegalArgumentException("You can only review deals you participated in.");
        }
        boolean alreadyReviewed = reviews.values().stream()
                .anyMatch(existing -> existing.offerId() == offerId && existing.reviewer().equals(reviewer));
        if (alreadyReviewed) {
            throw new IllegalArgumentException("You have already reviewed Offer #" + offerId + ".");
        }
        Review review = new Review(lastReviewId + 1, offerId, reviewer, reviewee, rating,
                comment, Instant.now().truncatedTo(ChronoUnit.SECONDS));
        reviews.put(review.id(), review);
        lastReviewId = review.id();
        return review;
    }

    public synchronized List<Review> reviewsFor(String student) {
        String handle = studentHandle(student);
        return reviews.values().stream()
                .filter(review -> review.reviewee().equals(handle))
                .toList();
    }

    public synchronized Review.TrustScore trustScoreFor(String student) {
        String handle = studentHandle(student);
        List<Review> received = reviewsFor(handle);
        double average = received.stream()
                .mapToInt(Review::rating)
                .average()
                .orElse(0.0);
        int sellerDeals = (int) listings.values().stream()
                .filter(listing -> listing.owner().equals(handle))
                .filter(listing -> listing.status() == Listing.Status.SOLD
                        || listing.status() == Listing.Status.EXCHANGED)
                .count();
        int buyerPurchaseDeals = (int) offers.all().stream()
                .filter(offer -> offer.status() == OfferStatus.ACCEPTED && !offer.isExchange())
                .filter(offer -> offer.requester().equals(handle))
                .count();
        return new Review.TrustScore(average, received.size(), sellerDeals + buyerPurchaseDeals);
    }

    synchronized void completeListings(int targetId, Integer offeredId) {
        Listing target = availableListing(targetId);
        if (offeredId == null) {
            listings.put(targetId, target.complete(Listing.Status.SOLD));
            return;
        }

        Listing offered = availableListing(offeredId);
        Listing completedTarget = target.complete(Listing.Status.EXCHANGED);
        Listing completedOffered = offered.complete(Listing.Status.EXCHANGED);
        listings.put(targetId, completedTarget);
        listings.put(offeredId, completedOffered);
    }

    Listing availableListing(int id) {
        Listing listing = listing(id);
        if (!listing.isAvailable()) {
            throw new IllegalArgumentException("Listing #" + id + " is no longer available.");
        }
        return listing;
    }

    public synchronized boolean hasAdminPassword() {
        return adminCredential != null;
    }

    public synchronized void setInitialAdminPassword(String rawPassword) {
        if (adminCredential != null) {
            throw new IllegalArgumentException("Admin password is already set. Use Change Admin Password instead.");
        }
        adminCredential = createAdminCredential(rawPassword);
    }

    public synchronized void verifyAdminPassword(String rawPassword) {
        if (adminCredential == null) {
            throw new IllegalArgumentException("Admin password has not been configured yet.");
        }
        if (rawPassword == null || rawPassword.isBlank()
                || !PasswordHasher.verify(rawPassword, adminCredential.passwordHash(), adminCredential.passwordSalt())) {
            throw new IllegalArgumentException("Invalid admin password.");
        }
    }

    public synchronized void changeAdminPassword(String currentRawPassword, String newRawPassword) {
        verifyAdminPassword(currentRawPassword);
        if (currentRawPassword.equals(newRawPassword)) {
            throw new IllegalArgumentException("New admin password must be different from the current password.");
        }
        adminCredential = createAdminCredential(newRawPassword);
    }

    private static AdminCredential createAdminCredential(String rawPassword) {
        PasswordHasher.validateRawPassword(rawPassword);
        String salt = PasswordHasher.generateSalt();
        String hash = PasswordHasher.hash(rawPassword, salt);
        return new AdminCredential(hash, salt, Instant.now().truncatedTo(ChronoUnit.SECONDS));
    }

    synchronized AdminCredential adminCredential() {
        return adminCredential;
    }

    synchronized List<User> allUsers() {
        return List.copyOf(users.values());
    }

    synchronized List<Listing> allListings() {
        return List.copyOf(listings.values());
    }

    synchronized List<Offer> allOffers() {
        return offers.all();
    }

    synchronized List<Review> allReviews() {
        return List.copyOf(reviews.values());
    }
}
