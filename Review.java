import java.time.Instant;

public record Review(
        int id,
        int offerId,
        String reviewer,
        String reviewee,
        int rating,
        String comment,
        Instant createdAt) {

    public record TrustScore(double averageRating, int reviewCount, int completedDeals) {
    }

    private static final int MAX_COMMENT_LENGTH = 300;

    public Review {
        if (id < 1) {
            throw new IllegalArgumentException("Review ID must be positive.");
        }
        if (offerId < 1) {
            throw new IllegalArgumentException("Offer ID must be positive.");
        }
        reviewer = Marketplace.studentHandle(reviewer);
        reviewee = Marketplace.studentHandle(reviewee);
        if (reviewer.equals(reviewee)) {
            throw new IllegalArgumentException("You cannot review yourself.");
        }
        if (rating < 1 || rating > 5) {
            throw new IllegalArgumentException("Rating must be between 1 and 5 stars.");
        }
        comment = Listing.required(comment, "Review comment");
        if (comment.length() > MAX_COMMENT_LENGTH) {
            throw new IllegalArgumentException(
                    "Review comment must be at most " + MAX_COMMENT_LENGTH + " characters.");
        }
        if (createdAt == null) {
            throw new IllegalArgumentException("Review creation time is required.");
        }
    }
}
