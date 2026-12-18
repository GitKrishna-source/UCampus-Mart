import java.io.IOException;
import java.nio.file.Path;
import java.util.NoSuchElementException;
import java.util.Scanner;
// main class hai saare functions ko meeting point hai.. 
public final class UCampusMart {
    private final ConsoleInputOutput console;
    private final MarketplaceMenuActions actions;

    private UCampusMart(MarketplaceStore store, ConsoleInputOutput console) {
        this.console = console;
        actions = new MarketplaceMenuActions(store, console);
    }

    public static void main(String[] args) {
        boolean seedDemo = false;
        String storeArg = null;
        for (String arg : args) {
            if (arg.equals("--help") || arg.equals("-h")) {
                System.out.println("Usage: java UCampusMart [data-file | --mysql] [--seed-demo]");
                System.out.println("The default file is .ucampus-mart/marketplace.properties in your home directory.");
                System.out.println("Use --mysql for local MySQL. The default user is root and the app prompts for a password.");
                System.out.println("Use --seed-demo to populate sample users, listings, offers, and reviews.");
                return;
            }
            if (arg.equals("--seed-demo")) {
                seedDemo = true;
            } else if (storeArg == null) {
                storeArg = arg;
            } else {
                System.err.println("Usage: java UCampusMart [data-file | --mysql] [--seed-demo]");
                System.exit(2);
            }
        }

        String[] storeArgs = storeArg == null ? new String[0] : new String[]{storeArg};
        var terminal = System.console();
        try (Scanner input = terminal == null ? new Scanner(System.in) : new Scanner(terminal.reader())) {
            ConsoleInputOutput console = new ConsoleInputOutput(input, terminal);
            MarketplaceStore store = selectStore(storeArgs, console);
            if (seedDemo) {
                System.out.println(DemoDataSeeder.seed(store));
                System.out.println("Demo student password: " + DemoDataSeeder.DEMO_USER_PASSWORD
                        + " | Demo admin password: " + DemoDataSeeder.DEMO_ADMIN_PASSWORD);
            }
            new UCampusMart(store, console).run();
        } catch (IllegalArgumentException exception) {
            System.err.println(exception.getMessage());
            System.exit(2);
        } catch (IOException exception) {
            System.err.println("Could not open MySQL storage. " + exception.getMessage());
            System.exit(2);
        } catch (NoSuchElementException exception) {
            System.out.println("\nGoodbye.");
        }
    }

    private static MarketplaceStore selectStore(String[] args, ConsoleInputOutput console) throws IOException {
        if (args.length == 1 && args[0].equals("--mysql")) {
            MarketplaceStore database = DBConnection.fromEnvironment(console::readMySqlPassword);
            database.load();
            return database;
        }
        Path path = args.length == 1
                ? Path.of(args[0])
                : Path.of(System.getProperty("user.home"), ".ucampus-mart", "marketplace.properties");
        return MarketplaceStore.forFile(path);
    }

    private void run() {
        System.out.println("UCampus Mart");
        System.out.println("Buy, sell, and swap hostel essentials aged " + Listing.AGE_RANGE + " months.");
        User currentUser = authenticate();
        while (currentUser != null) {
            String student = currentUser.handle();
            System.out.printf("%n--- Logged in as: %s (@%s) [%s] ---%n",
                    currentUser.fullName(), student, currentUser.role());
            System.out.print("""
                     1. Browse/search listings     8. Rate a completed deal
                     2. Post a listing             9. View seller reviews
                     3. Request a purchase        10. Remove a listing
                     4. Propose an exchange       11. My profile & password
                     5. My listings               12. Logout
                     6. My offers                 13. Admin Dashboard
                     7. Review incoming offers     0. Exit
                    """);
            try {
                String choice = console.prompt("Choose an option > ");
                switch (choice) {
                    case "1" -> actions.browse();
                    case "2" -> actions.postListing(student);
                    case "3" -> actions.requestPurchase(student);
                    case "4" -> actions.proposeExchange(student);
                    case "5" -> actions.showMyListings(student);
                    case "6" -> actions.showMyOffers(student);
                    case "7" -> actions.reviewOffers(student);
                    case "8" -> actions.rateCompletedDeal(student);
                    case "9" -> actions.viewSellerReviews();
                    case "10" -> actions.removeListing(student);
                    case "11" -> currentUser = actions.showProfile(currentUser);
                    case "12" -> {
                        System.out.println("Logged out of @" + student + ".");
                        currentUser = authenticate();
                    }
                    case "13" -> actions.openAdminDashboard();
                    case "0" -> currentUser = null;
                    default -> System.out.println("Choose a number from 0 to 13.");
                }
                if (currentUser != null && !choice.equals("12") && !choice.equals("13") && !choice.equals("0")) {
                    console.pause();
                }
            } catch (IllegalArgumentException exception) {
                System.out.println(exception.getMessage());
                console.pause();
            } catch (IOException exception) {
                System.out.println("Could not access marketplace data. " + exception.getMessage());
                console.pause();
            }
        }
        System.out.println("Goodbye.");
    }

    private User authenticate() {
        while (true) {
            System.out.print("""

                    === Account Access ===
                    1. Login
                    2. Register new student
                    3. Admin Dashboard
                    0. Exit
                    """);
            try {
                switch (console.prompt("Choose an option > ")) {
                    case "1" -> {
                        return actions.login();
                    }
                    case "2" -> {
                        return actions.register();
                    }
                    case "3" -> actions.openAdminDashboard();
                    case "0" -> {
                        return null;
                    }
                    default -> System.out.println("Choose 1 to login, 2 to register, 3 for Admin Dashboard, or 0 to exit.");
                }
            } catch (IllegalArgumentException exception) {
                System.out.println(exception.getMessage());
            } catch (IOException exception) {
                System.out.println("Could not access marketplace data. " + exception.getMessage());
            }
        }
    }
}
