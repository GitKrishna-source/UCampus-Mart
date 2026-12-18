import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

final class DemoDataSeeder {
    static final String DEMO_USER_PASSWORD = "123456";
    static final String DEMO_ADMIN_PASSWORD = "admin123";

    private DemoDataSeeder() {
    }

    static String seed(MarketplaceStore store) throws java.io.IOException {
        return store.update(marketplace -> {
            if (!marketplace.allUsers().isEmpty() || !marketplace.allListings().isEmpty()) {
                throw new IllegalArgumentException(
                        "Marketplace already contains data. Run database/seed_demo.sql on a fresh database "
                                + "or use a new data file for --seed-demo.");
            }
            if (!marketplace.hasAdminPassword()) {
                marketplace.setInitialAdminPassword(DEMO_ADMIN_PASSWORD);
            }

            marketplace.registerUser("rahul12", "Rahul Sharma", "rahul@campus.edu", DEMO_USER_PASSWORD);
            marketplace.registerUser("anita99", "Anita Verma", "anita@campus.edu", DEMO_USER_PASSWORD);
            marketplace.registerUser("arjun_k", "Arjun Kapoor", "arjun@campus.edu", DEMO_USER_PASSWORD);
            marketplace.registerUser("priya_m", "Priya Mehta", "priya@campus.edu", DEMO_USER_PASSWORD);
            marketplace.registerUser("kabir07", "Kabir Singh", "kabir@campus.edu", DEMO_USER_PASSWORD);

            // Completed / historical listings (#1 - #8)
            marketplace.postListing("rahul12", "Electric Kettle", "Appliances", "Good",
                    12, Listing.Mode.SALE, new BigDecimal("450.00"));
            marketplace.postListing("arjun_k", "Casio Scientific Calculator", "Electronics", "Like New",
                    8, Listing.Mode.SALE, new BigDecimal("650.00"));
            marketplace.postListing("kabir07", "Ergonomic Study Chair", "Furniture", "Good",
                    18, Listing.Mode.SALE, new BigDecimal("1800.00"));
            marketplace.postListing("priya_m", "DSA & Algorithms Bundle", "Books", "Like New",
                    10, Listing.Mode.BOTH, new BigDecimal("500.00"));
            marketplace.postListing("rahul12", "Philips Induction Cooktop", "Appliances", "Good",
                    14, Listing.Mode.SALE, new BigDecimal("1400.00"));
            marketplace.postListing("kabir07", "Yonex Badminton Racket", "Sports", "Like New",
                    9, Listing.Mode.EXCHANGE, null);
            marketplace.postListing("rahul12", "Java Complete Reference", "Books", "Good",
                    11, Listing.Mode.BOTH, new BigDecimal("400.00"));
            marketplace.postListing("anita99", "Old Room Heater", "Appliances", "Fair",
                    22, Listing.Mode.SALE, new BigDecimal("350.00"));

            // Active listings (#9 - #14)
            marketplace.postListing("rahul12", "LED Study Lamp", "Electronics", "Like New",
                    7, Listing.Mode.BOTH, new BigDecimal("380.00"));
            marketplace.postListing("arjun_k", "Laptop Cooling Pad", "Electronics", "Good",
                    13, Listing.Mode.SALE, new BigDecimal("550.00"));
            marketplace.postListing("anita99", "Mini Iron Press", "Appliances", "Good",
                    16, Listing.Mode.BOTH, new BigDecimal("420.00"));
            marketplace.postListing("priya_m", "GATE & Placement Prep Books", "Books", "Like New",
                    6, Listing.Mode.SALE, new BigDecimal("600.00"));
            marketplace.postListing("kabir07", "Foldable Laundry Basket", "Furniture", "Good",
                    12, Listing.Mode.EXCHANGE, null);
            marketplace.postListing("arjun_k", "Wireless Mouse & Desk Mat", "Electronics", "Like New",
                    9, Listing.Mode.BOTH, new BigDecimal("499.00"));

            // Offers: submit & decline #1 (kabir07 -> #1) first, then submit & accept #2-#7
            marketplace.requestPurchase("kabir07", 1);    // #1 (declined)
            marketplace.decideOffer("rahul12", 1, false);

            marketplace.requestPurchase("anita99", 1);    // #2 (accepted)
            marketplace.requestPurchase("priya_m", 2);    // #3 (accepted)
            marketplace.requestPurchase("rahul12", 3);    // #4 (accepted)
            marketplace.requestPurchase("anita99", 4);    // #5 (accepted)
            marketplace.proposeExchange("arjun_k", 4, 14); // #6 (becomes ITEM_UNAVAILABLE when #5 accepted)
            marketplace.requestPurchase("kabir07", 5);    // #7 (accepted)
            marketplace.proposeExchange("rahul12", 6, 7); // #8 (accepted)

            marketplace.decideOffer("rahul12", 2, true);
            marketplace.decideOffer("arjun_k", 3, true);
            marketplace.decideOffer("kabir07", 4, true);
            marketplace.decideOffer("priya_m", 5, true);
            marketplace.decideOffer("rahul12", 7, true);
            marketplace.decideOffer("kabir07", 8, true);

            marketplace.removeListing("anita99", 8);

            // Live pending offers for presentation demo
            marketplace.requestPurchase("priya_m", 9);      // #9 -> pending for rahul12
            marketplace.proposeExchange("kabir07", 11, 13); // #10 -> pending for anita99

            // Reviews (leave Offer #7 unreviewed by rahul12 so demo has 1 ready to rate live)
            marketplace.submitReview("anita99", 2, 5, "Super clean kettle, heats water fast!");
            marketplace.submitReview("rahul12", 2, 5, "On-time pickup at the hostel gate.");
            marketplace.submitReview("priya_m", 3, 5, "Calculator is in brand-new condition.");
            marketplace.submitReview("arjun_k", 3, 4, "Quick payment and polite buyer.");
            marketplace.submitReview("rahul12", 4, 4, "Sturdy chair, very comfortable for long study.");
            marketplace.submitReview("anita99", 5, 5, "All DSA books intact with helpful notes!");
            marketplace.submitReview("kabir07", 7, 5, "Cooktop works great, fair campus price.");
            marketplace.submitReview("rahul12", 8, 5, "Fair swap, badminton racket strings are tight.");
            marketplace.submitReview("kabir07", 8, 4, "Great book exchange, smooth deal!");

            return String.format(
                    "Seeded demo data: %d users, %d listings, %d offers, %d reviews.",
                    marketplace.allUsers().size(),
                    marketplace.allListings().size(),
                    marketplace.allOffers().size(),
                    marketplace.allReviews().size());
        });
    }

    public static void main(String[] args) {
        // Helper to print fresh salted PBKDF2 hashes for SQL seed generation when needed.
        List<String> handles = List.of("admin", "rahul12", "anita99", "arjun_k", "priya_m", "kabir07");
        for (String h : handles) {
            String raw = h.equals("admin") ? DEMO_ADMIN_PASSWORD : DEMO_USER_PASSWORD;
            String salt = PasswordHasher.generateSalt();
            String hash = PasswordHasher.hash(raw, salt);
            System.out.println(h + "|" + salt + "|" + hash + "|" + Instant.now());
        }
    }
}
