import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public record MarketplaceAnalytics(
        ListingSummary summary,
        List<CategoryMetric> topCategories,
        List<LeaderboardEntry> topSellers,
        List<LeaderboardEntry> topBuyers) {

    public record ListingSummary(
            int totalUsers,
            int totalListings,
            int availableListings,
            int soldListings,
            int exchangedListings,
            int removedListings,
            BigDecimal completedSalesGmv,
            BigDecimal activeInventoryValue,
            int totalOffers,
            int pendingOffers,
            int acceptedOffers) {
    }

    public record CategoryMetric(String category, int count) {
    }

    public record LeaderboardEntry(String handle, int dealCount, BigDecimal totalVolume) {
    }

    static MarketplaceAnalytics fromMarketplace(Marketplace marketplace) {
        List<Listing> listings = marketplace.allListings();
        List<Marketplace.Offer> offers = marketplace.allOffers();

        int available = 0;
        int sold = 0;
        int exchanged = 0;
        int removed = 0;
        BigDecimal completedGmv = BigDecimal.ZERO;
        BigDecimal activeValue = BigDecimal.ZERO;

        for (Listing listing : listings) {
            switch (listing.status()) {
                case AVAILABLE -> {
                    available++;
                    if (listing.price() != null) {
                        activeValue = activeValue.add(listing.price());
                    }
                }
                case SOLD -> {
                    sold++;
                    if (listing.price() != null) {
                        completedGmv = completedGmv.add(listing.price());
                    }
                }
                case EXCHANGED -> exchanged++;
                case REMOVED -> removed++;
            }
        }

        int pendingOffers = 0;
        int acceptedOffers = 0;
        for (Marketplace.Offer offer : offers) {
            if (offer.status() == Marketplace.OfferStatus.PENDING) {
                pendingOffers++;
            } else if (offer.status() == Marketplace.OfferStatus.ACCEPTED) {
                acceptedOffers++;
            }
        }

        ListingSummary summary = new ListingSummary(
                marketplace.allUsers().size(),
                listings.size(),
                available,
                sold,
                exchanged,
                removed,
                completedGmv,
                activeValue,
                offers.size(),
                pendingOffers,
                acceptedOffers);

        List<CategoryMetric> topCategories = listings.stream()
                .collect(Collectors.groupingBy(Listing::category, Collectors.counting()))
                .entrySet().stream()
                .map(entry -> new CategoryMetric(entry.getKey(), entry.getValue().intValue()))
                .sorted(Comparator.comparingInt(CategoryMetric::count).reversed()
                        .thenComparing(CategoryMetric::category))
                .limit(3)
                .toList();

        List<LeaderboardEntry> topSellers = listings.stream()
                .filter(listing -> listing.status() == Listing.Status.SOLD
                        || listing.status() == Listing.Status.EXCHANGED)
                .collect(Collectors.groupingBy(Listing::owner))
                .entrySet().stream()
                .map(entry -> new LeaderboardEntry(
                        entry.getKey(),
                        entry.getValue().size(),
                        entry.getValue().stream()
                                .filter(item -> item.status() == Listing.Status.SOLD && item.price() != null)
                                .map(Listing::price)
                                .reduce(BigDecimal.ZERO, BigDecimal::add)))
                .sorted(leaderboardOrder())
                .limit(5)
                .toList();

        Map<Integer, Listing> listingById = listings.stream()
                .collect(Collectors.toMap(Listing::id, listing -> listing));

        List<LeaderboardEntry> topBuyers = offers.stream()
                .filter(offer -> offer.status() == Marketplace.OfferStatus.ACCEPTED)
                .collect(Collectors.groupingBy(Marketplace.Offer::requester))
                .entrySet().stream()
                .map(entry -> new LeaderboardEntry(
                        entry.getKey(),
                        entry.getValue().size(),
                        entry.getValue().stream()
                                .filter(offer -> !offer.isExchange())
                                .map(offer -> listingById.get(offer.targetId()))
                                .filter(target -> target != null && target.price() != null)
                                .map(Listing::price)
                                .reduce(BigDecimal.ZERO, BigDecimal::add)))
                .sorted(leaderboardOrder())
                .limit(5)
                .toList();

        return new MarketplaceAnalytics(summary, topCategories, topSellers, topBuyers);
    }

    private static Comparator<LeaderboardEntry> leaderboardOrder() {
        return Comparator.comparingInt(LeaderboardEntry::dealCount).reversed()
                .thenComparing(LeaderboardEntry::totalVolume, Comparator.reverseOrder())
                .thenComparing(LeaderboardEntry::handle);
    }
}
