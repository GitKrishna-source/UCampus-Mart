import java.time.Instant;
import java.util.Locale;

public record User(
        String handle,
        String fullName,
        String email,
        String passwordHash,
        String passwordSalt,
        Role role,
        Instant createdAt) {

    public enum Role {
        STUDENT, ADMIN
    }

    public User {
        handle = Marketplace.studentHandle(handle);
        fullName = requiredWithMaxLength(fullName, "Full name", 100);
        email = validEmail(email);
        passwordHash = Listing.required(passwordHash, "Password hash");
        passwordSalt = Listing.required(passwordSalt, "Password salt");
        if (role == null) {
            throw new IllegalArgumentException("User role is required.");
        }
        if (createdAt == null) {
            throw new IllegalArgumentException("Account creation time is required.");
        }
    }

    public static String validEmail(String value) {
        String email = requiredWithMaxLength(value, "Email", 120).toLowerCase(Locale.ROOT);
        if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new IllegalArgumentException("Enter a valid email address (for example, name@college.edu).");
        }
        return email;
    }

    private static String requiredWithMaxLength(String value, String label, int maxLength) {
        String cleaned = Listing.required(value, label);
        if (cleaned.length() > maxLength) {
            throw new IllegalArgumentException(label + " must be at most " + maxLength + " characters.");
        }
        return cleaned;
    }
}
