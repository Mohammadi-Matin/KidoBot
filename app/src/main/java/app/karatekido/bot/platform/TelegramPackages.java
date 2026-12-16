package app.karatekido.bot.platform;

/** Package names of Telegram clients in which the bot is allowed to act. */
public final class TelegramPackages {
    private TelegramPackages() {}

    public static final String[] PACKAGES = {
            "org.telegram.messenger",       // Google Play build
            "org.telegram.messenger.web",   // telegram.org APK build
            "org.telegram.messenger.beta",
            "org.telegram.plus",            // Plus Messenger
            "org.thunderdog.challegram",    // Telegram X
    };

    public static boolean isTelegram(String pkg) {
        if (pkg == null) {
            return false;
        }
        for (String p : PACKAGES) {
            if (p.equals(pkg)) {
                return true;
            }
        }
        return false;
    }
}
