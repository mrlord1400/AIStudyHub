package Model.DTO;

/**
 * Ids of the rows in {@code subscriptions} that the code has to name (T6.4). They are the seed values of
 * ASH_Database.sql; everything else about a tier (limits, price) is read from the database, never from here.
 * {@code Listener.ConfigValidationListener} checks at startup that FREE and PREMIUM exist.
 */
public final class Tier {

    public static final int GUEST = 1;
    public static final int FREE = 2;
    public static final int PREMIUM = 3;

    private Tier() {
    }
}
