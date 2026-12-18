import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;

final class MarketplaceMenuActions {
    private final MarketplaceStore store;
    private final ConsoleInputOutput console;

    MarketplaceMenuActions(MarketplaceStore store, ConsoleInputOutput console) {
        this.store = store;
        this.console = console;
    }

    User login() throws IOException {
        String handle = console.prompt("Student handle > ");
        String password = console.promptPassword("Password > ");
        User user = store.load().authenticateUser(handle, password);
        System.out.printf("Welcome back, %s (@%s)!%n", user.fullName(), user.handle());
        return user;
    }

    User register() throws IOException {
        String handle = console.prompt("Choose student handle (1-24 letters/numbers/_/-) > ");
        String fullName = console.prompt("Full name > ");
        String email = console.prompt("Campus email > ");
        String password = readConfirmedPassword("Password (min 6 characters) > ", "Confirm password > ");
        User user = store.update(marketplace -> marketplace.registerUser(handle, fullName, email, password));
        System.out.printf("Account created! Logged in as %s (@%s).%n", user.fullName(), user.handle());
        return user;
    }

    User showProfile(User currentUser) throws IOException {
        Marketplace current = store.load();
        User latest = current.user(currentUser.handle());
        console.printUserProfile(latest, current);
        console.printReviews(latest.handle(),
                current.trustScoreFor(latest.handle()),
                current.reviewsFor(latest.handle()));
        String choice = console.prompt("Change password? (1. Yes  0. Back) > ");
        if (!choice.equals("1")) {
            return latest;
        }
        String currentPassword = console.promptPassword("Current password > ");
        String newPassword = readConfirmedPassword("New password (min 6 characters) > ", "Confirm new password > ");
        User updated = store.update(marketplace ->
                marketplace.changePassword(latest.handle(), currentPassword, newPassword));
        System.out.println("Password updated successfully.");
        return updated;
    }

    void openAdminDashboard() throws IOException {
        if (!store.load().hasAdminPassword()) {
            System.out.println("\nNo Admin password is set yet. Create the Admin password to protect this dashboard.");
            String initialPassword = readConfirmedPassword(
                    "Set Admin password (min 6 characters) > ",
                    "Confirm Admin password > ");
            store.update(marketplace -> {
                marketplace.setInitialAdminPassword(initialPassword);
                return null;
            });
            System.out.println("Admin password saved. Entering Admin Dashboard...");
        } else {
            String password = console.promptPassword("Enter Admin password > ");
            store.load().verifyAdminPassword(password);
        }

        console.printAnalyticsDashboard(store.loadAnalytics());
        boolean staying = true;
        while (staying) {
            System.out.print("""

                    --- Admin Dashboard ---
                    1. Refresh Analytics Dashboard
                    2. Change Admin Password
                    0. Back
                    """);
            try {
                switch (console.prompt("Choose an option > ")) {
                    case "1" -> console.printAnalyticsDashboard(store.loadAnalytics());
                    case "2" -> changeAdminPassword();
                    case "0" -> staying = false;
                    default -> System.out.println("Choose 1, 2, or 0.");
                }
            } catch (IllegalArgumentException exception) {
                System.out.println(exception.getMessage());
            }
        }
    }

    private void changeAdminPassword() throws IOException {
        String currentPassword = console.promptPassword("Current Admin password > ");
        String newPassword = readConfirmedPassword(
                "New Admin password (min 6 characters) > ",
                "Confirm new Admin password > ");
        store.update(marketplace -> {
            marketplace.changeAdminPassword(currentPassword, newPassword);
            return null;
        });
        System.out.println("Admin password updated successfully.");
    }

    private String readConfirmedPassword(String firstPrompt, String confirmPrompt) {
        String password = console.promptPassword(firstPrompt);
        String confirm = console.promptPassword(confirmPrompt);
        if (!password.equals(confirm)) {
            throw new IllegalArgumentException("Passwords do not match.");
        }
        return password;
    }

    void browse() throws IOException {
        String query = console.prompt("Search by name or category (blank for all) > ");
        Marketplace marketplace = store.load();
        console.showListings(marketplace, marketplace.searchAvailable(query),
                "No available listings match your search.");
    }

    void postListing(String student) throws IOException {
        String title = console.prompt("Item name > ");
        String category = console.prompt("Category > ");
        String condition = console.prompt("Condition > ");
        int age = console.readPositiveInt("Age in months (" + Listing.AGE_RANGE + ")");
        Listing.Mode mode = switch (console.prompt("1. Sale  2. Exchange  3. Both > ")) {
            case "1" -> Listing.Mode.SALE;
            case "2" -> Listing.Mode.EXCHANGE;
            case "3" -> Listing.Mode.BOTH;
            default -> throw new IllegalArgumentException("Choose 1, 2, or 3 for the listing type.");
        };
        BigDecimal price = mode.allowsSale() ? console.readPrice() : null;
        Listing listing = store.update(marketplace ->
                marketplace.postListing(student, title, category, condition, age, mode, price));
        System.out.printf("Posted listing #%d for %s.%n", listing.id(), listing.title());
    }

    void requestPurchase(String student) throws IOException {
        Marketplace current = store.load();
        List<Listing> forSale = current.searchAvailable("").stream()
                .filter(listing -> listing.mode().allowsSale() && !listing.owner().equals(student))
                .toList();
        if (forSale.isEmpty()) {
            System.out.println("There are no items for you to buy right now.");
            return;
        }
        forSale.forEach(listing -> console.printListing(current, listing));
        int id = console.readPositiveInt("Listing ID to buy");
        Marketplace.Offer offer = store.update(marketplace -> marketplace.requestPurchase(student, id));
        System.out.printf("Purchase request #%d sent. Check My offers for the owner's decision.%n", offer.id());
    }

    void proposeExchange(String student) throws IOException {
        Marketplace marketplace = store.load();
        List<Listing> mine = marketplace.listingsByOwner(student).stream()
                .filter(listing -> listing.isAvailable() && listing.mode().allowsExchange())
                .toList();
        if (mine.isEmpty()) {
            System.out.println("Post an item that allows exchanges before proposing a swap.");
            return;
        }
        List<Listing> targets = marketplace.searchAvailable("").stream()
                .filter(listing -> listing.mode().allowsExchange() && !listing.owner().equals(student))
                .toList();
        if (targets.isEmpty()) {
            System.out.println("There are no other listings available for exchange.");
            return;
        }
        System.out.println("Items available to request");
        targets.forEach(listing -> console.printListing(marketplace, listing));
        int requested = console.readPositiveInt("Listing ID you want");
        System.out.println("Your items available to offer");
        mine.forEach(listing -> console.printListing(marketplace, listing));
        int offered = console.readPositiveInt("Listing ID you are offering");
        Marketplace.Offer offer = store.update(current -> current.proposeExchange(student, requested, offered));
        System.out.printf("Exchange offer #%d sent. Check My offers for the owner's decision.%n", offer.id());
    }

    void showMyListings(String student) throws IOException {
        Marketplace marketplace = store.load();
        console.showListings(marketplace, marketplace.listingsByOwner(student), "You have no listings yet.");
    }

    void removeListing(String student) throws IOException {
        Marketplace current = store.load();
        List<Listing> available = current.listingsByOwner(student).stream()
                .filter(Listing::isAvailable)
                .toList();
        if (available.isEmpty()) {
            System.out.println("You have no available listings to remove.");
            return;
        }
        available.forEach(listing -> console.printListing(current, listing));
        int id = console.readPositiveInt("Listing ID to remove");
        Listing removed = store.update(marketplace -> marketplace.removeListing(student, id));
        System.out.printf("Removed listing #%d for %s.%n", removed.id(), removed.title());
    }

    void showMyOffers(String student) throws IOException {
        Marketplace marketplace = store.load();
        List<Marketplace.Offer> offers = marketplace.offersFor(student);
        if (offers.isEmpty()) {
            System.out.println("You have no incoming or outgoing offers.");
            return;
        }
        System.out.printf("Total offers (%d):%n", offers.size());
        offers.forEach(offer -> console.printOffer(student, marketplace, offer));
    }

    void reviewOffers(String student) throws IOException {
        Marketplace marketplace = store.load();
        List<Marketplace.Offer> pending = marketplace.offersFor(student).stream()
                .filter(offer -> offer.status() == Marketplace.OfferStatus.PENDING
                        && marketplace.listing(offer.targetId()).owner().equals(student))
                .toList();
        if (pending.isEmpty()) {
            System.out.println("You have no pending incoming offers.");
            return;
        }
        System.out.printf("Pending incoming offers (%d):%n", pending.size());
        pending.forEach(offer -> console.printOffer(student, marketplace, offer));
        int id = console.readPositiveInt("Offer ID");
        boolean accept = switch (console.prompt("1. Accept  2. Decline > ")) {
            case "1" -> true;
            case "2" -> false;
            default -> throw new IllegalArgumentException("Choose 1 to accept or 2 to decline.");
        };
        Marketplace.Offer offer = store.update(current -> current.decideOffer(student, id, accept));
        System.out.printf("Offer #%d %s.%n", offer.id(), accept ? "accepted" : "declined");
        if (accept) {
            System.out.println("Arrange pickup and any payment directly with " + offer.requester() + ".");
            System.out.println("Deal completed! You and " + offer.requester()
                    + " can now rate each other from 'Rate a completed deal'.");
        }
    }

    void rateCompletedDeal(String student) throws IOException {
        Marketplace marketplace = store.load();
        List<Marketplace.Offer> pendingReviews = marketplace.reviewableOffersFor(student);
        if (pendingReviews.isEmpty()) {
            System.out.println("You have no completed deals left to rate.");
            return;
        }
        System.out.printf("Completed deals awaiting your rating (%d):%n", pendingReviews.size());
        pendingReviews.forEach(offer -> console.printOffer(student, marketplace, offer));
        int offerId = console.readPositiveInt("Offer ID to rate");
        int rating = console.readPositiveInt("Rating (1 to 5 stars)");
        String comment = console.prompt("Short review comment > ");
        Review review = store.update(current -> current.submitReview(student, offerId, rating, comment));
        Marketplace updated = store.load();
        System.out.printf("Submitted %d-star review for @%s. Updated trust score: %s%n",
                review.rating(),
                review.reviewee(),
                ConsoleInputOutput.formatSellerTrust(updated, review.reviewee()));
    }

    void viewSellerReviews() throws IOException {
        String handle = Marketplace.studentHandle(console.prompt("Enter student handle to inspect > "));
        Marketplace marketplace = store.load();
        marketplace.user(handle);
        console.printReviews(handle, marketplace.trustScoreFor(handle), marketplace.reviewsFor(handle));
    }
}
