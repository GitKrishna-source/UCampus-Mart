import java.io.Console;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Scanner;

final class ConsoleInputOutput {
    private final Scanner input;
    private final Console terminal;

    ConsoleInputOutput(Scanner input, Console terminal) {
        this.input = input;
        this.terminal = terminal;
    }

    String readMySqlPassword() {
        return promptPassword("MySQL password (press Enter if blank) > ");
    }

    void showListings(Marketplace marketplace, List<Listing> listings, String emptyMessage) {
        if (listings.isEmpty()) {
            System.out.println(emptyMessage);
            return;
        }
        System.out.printf("Total listings (%d):%n", listings.size());
        listings.forEach(listing -> printListing(marketplace, listing));
    }

    void printListing(Marketplace marketplace, Listing listing) {
        String terms = switch (listing.mode()) {
            case SALE -> formatPrice(listing);
            case EXCHANGE -> "Exchange only";
            case BOTH -> formatPrice(listing) + " or exchange";
        };
        String status = switch (listing.status()) {
            case AVAILABLE -> "Available";
            case SOLD -> "Sold";
            case EXCHANGED -> "Exchanged";
            case REMOVED -> "Removed";
        };
        System.out.printf("#%d %s | %s | %s | %d months old | %s | %s | %s%n",
                listing.id(), listing.title(), listing.category(), listing.condition(),
                listing.ageMonths(), terms, status, formatSellerTrust(marketplace, listing.owner()));
    }

    static String formatSellerTrust(Marketplace marketplace, String handle) {
        Review.TrustScore score = marketplace.trustScoreFor(handle);
        String dealsText = score.completedDeals() + (score.completedDeals() == 1 ? " deal" : " deals");
        if (score.reviewCount() == 0) {
            return score.completedDeals() == 0
                    ? handle + " (New seller)"
                    : handle + " (No reviews, " + dealsText + ")";
        }
        return String.format(Locale.ROOT, "%s * %.1f (%d %s, %s)",
                handle,
                score.averageRating(),
                score.reviewCount(),
                score.reviewCount() == 1 ? "review" : "reviews",
                dealsText);
    }

    void printOffer(String student, Marketplace marketplace, Marketplace.Offer offer) {
        Listing target = marketplace.listing(offer.targetId());
        String direction = offer.requester().equals(student)
                ? "Outgoing to " + target.owner()
                : "Incoming from " + offer.requester();
        String terms;
        if (offer.isExchange()) {
            Listing offered = marketplace.listing(offer.offeredId());
            terms = "Swap for #" + offered.id() + " " + offered.title();
        } else {
            terms = "Purchase for " + formatPrice(target);
        }
        String status = switch (offer.status()) {
            case PENDING -> "Pending";
            case ACCEPTED -> "Accepted";
            case DECLINED -> "Declined";
            case ITEM_UNAVAILABLE -> "Item unavailable";
        };
        System.out.printf("Offer #%d | %s | #%d %s | %s | %s%n",
                offer.id(), direction, target.id(), target.title(), terms, status);
    }

    private static String formatPrice(Listing listing) {
        return "INR " + listing.price().toPlainString();
    }

    int readPositiveInt(String label) {
        int number;
        try {
            number = Integer.parseInt(prompt(label + " > "));
        } catch (NumberFormatException exception) {
            number = 0;
        }
        if (number <= 0) {
            throw new IllegalArgumentException(label + " must be a positive whole number.");
        }
        return number;
    }

    BigDecimal readPrice() {
        String amount = prompt("Price in INR > ");
        if (!amount.matches("[0-9]+(\\.[0-9]{1,2})?|\\.[0-9]{1,2}")) {
            throw new IllegalArgumentException("Enter a price such as 350 or 350.50.");
        }
        return new BigDecimal(amount);
    }

    void printUserProfile(User user, Marketplace marketplace) {
        System.out.println("\n--- My Profile ---");
        System.out.println("Handle      : @" + user.handle());
        System.out.println("Full Name   : " + user.fullName());
        System.out.println("Email       : " + user.email());
        System.out.println("Role        : " + user.role());
        System.out.println("Trust Score : " + formatSellerTrust(marketplace, user.handle()));
        System.out.println("Registered  : " + user.createdAt());
    }

    void printReviews(String handle, Review.TrustScore score, List<Review> reviews) {
        System.out.printf("%n--- Reviews for @%s ---%n", handle);
        if (score.reviewCount() == 0) {
            System.out.println("No reviews yet (" + score.completedDeals() + " completed deals).");
            return;
        }
        System.out.printf(Locale.ROOT, "Average Rating: * %.1f / 5.0 (%d %s, %d completed %s)%n",
                score.averageRating(),
                score.reviewCount(),
                score.reviewCount() == 1 ? "review" : "reviews",
                score.completedDeals(),
                score.completedDeals() == 1 ? "deal" : "deals");
        for (Review review : reviews) {
            String stars = "[" + "*".repeat(review.rating()) + ".".repeat(5 - review.rating()) + "]";
            System.out.printf("  %s (%d/5) by @%s (Deal #%d) - \"%s\" [%s]%n",
                    stars, review.rating(), review.reviewer(), review.offerId(),
                    review.comment(), review.createdAt());
        }
    }

    void printAnalyticsDashboard(MarketplaceAnalytics analytics) {
        var summary = analytics.summary();
        String border = "+----------------------------------------------------------------+";
        System.out.println("\n" + border);
        System.out.println("|                 UCAMPUS MART ANALYTICS DASHBOARD               |");
        System.out.println(border);
        System.out.printf("| Registered Users  : %-10d  Total Listings   : %-10d  |%n",
                summary.totalUsers(), summary.totalListings());
        System.out.printf("| Total Offers      : %-10d  Pending / Accept : %-4d / %-4d |%n",
                summary.totalOffers(), summary.pendingOffers(), summary.acceptedOffers());
        System.out.printf("| Completed GMV     : INR %-10s  Deals Closed     : %-6d  |%n",
                formatMoney(summary.completedSalesGmv()),
                summary.soldListings() + summary.exchangedListings());
        System.out.printf("| Active Sale Value : INR %-38s |%n",
                formatMoney(summary.activeInventoryValue()));
        System.out.println(border);

        System.out.println("\nListings Breakdown:");
        int total = summary.totalListings();
        printBarRow("Available", summary.availableListings(), total);
        printBarRow("Sold", summary.soldListings(), total);
        printBarRow("Exchanged", summary.exchangedListings(), total);
        printBarRow("Removed", summary.removedListings(), total);

        System.out.println("\nTop 3 Popular Categories:");
        if (analytics.topCategories().isEmpty()) {
            System.out.println("  No listings posted yet.");
        } else {
            int maxCategory = analytics.topCategories().stream()
                    .mapToInt(MarketplaceAnalytics.CategoryMetric::count)
                    .max()
                    .orElse(1);
            for (int i = 0; i < analytics.topCategories().size(); i++) {
                var cat = analytics.topCategories().get(i);
                System.out.printf("  %d. %-18s %s (%d)%n",
                        i + 1, truncate(cat.category(), 18), asciiBar(cat.count(), maxCategory, 20), cat.count());
            }
        }

        printLeaderboard("Top Sellers Leaderboard (Completed Deals)", analytics.topSellers());
        printLeaderboard("Top Buyers Leaderboard (Accepted Offers)", analytics.topBuyers());
    }

    private static void printBarRow(String label, int count, int total) {
        int percent = total == 0 ? 0 : (int) Math.round((count * 100.0) / total);
        System.out.printf("  %-11s %s %3d%% (%d)%n",
                label, asciiBar(count, Math.max(total, 1), 24), percent, count);
    }

    private static String asciiBar(int value, int max, int width) {
        int filled = max <= 0 ? 0 : (int) Math.round((value * (double) width) / max);
        filled = Math.max(0, Math.min(width, filled));
        return "[" + "#".repeat(filled) + ".".repeat(width - filled) + "]";
    }

    private static void printLeaderboard(String title, List<MarketplaceAnalytics.LeaderboardEntry> entries) {
        System.out.println("\n" + title + ":");
        if (entries.isEmpty()) {
            System.out.println("  No completed transactions yet.");
            return;
        }
        System.out.println("  +----+--------------------------+-------+--------------------+");
        System.out.println("  | #  | Student Handle           | Deals | Volume (INR)       |");
        System.out.println("  +----+--------------------------+-------+--------------------+");
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.get(i);
            System.out.printf("  | %-2d | @%-23s | %-5d | INR %-14s |%n",
                    i + 1, truncate(entry.handle(), 23), entry.dealCount(), formatMoney(entry.totalVolume()));
        }
        System.out.println("  +----+--------------------------+-------+--------------------+");
    }

    private static String formatMoney(BigDecimal amount) {
        return (amount == null ? BigDecimal.ZERO : amount).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static String truncate(String text, int maxLength) {
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength - 3) + "...";
    }

    String promptPassword(String message) {
        if (terminal != null) {
            char[] chars = terminal.readPassword("%s", message);
            if (chars == null) {
                throw new NoSuchElementException();
            }
            return new String(chars);
        }
        System.out.print(message);
        System.out.flush();
        return input.nextLine();
    }

    void pause() {
        System.out.print("\nPress Enter to continue...");
        System.out.flush();
        if (input.hasNextLine()) {
            input.nextLine();
        }
    }

    String prompt(String message) {
        System.out.print(message);
        System.out.flush();
        return input.nextLine().strip();
    }
}
