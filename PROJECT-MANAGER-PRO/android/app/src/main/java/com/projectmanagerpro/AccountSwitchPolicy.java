package com.projectmanagerpro;

/** Pure allowlist for a manually selected app; does not verify accounts or web origins. */
public final class AccountSwitchPolicy {
    private AccountSwitchPolicy() {}
    public enum Slot { PWA, CHROME, FIREFOX }
    public static boolean webApk(String pkg) {
        return pkg != null && pkg.matches("org\\.chromium\\.webapk\\.[A-Za-z0-9_]+");
    }
    public static boolean browserPackage(String pkg) {
        return webApk(pkg) || "com.android.chrome".equals(pkg) || "org.mozilla.firefox".equals(pkg);
    }
    public static String target(Slot slot, String pwa) {
        switch (slot) {
            case PWA: return webApk(pwa) ? pwa : null;
            case CHROME: return "com.android.chrome";
            case FIREFOX: return "org.mozilla.firefox";
            default: throw new IllegalArgumentException("slot");
        }
    }
    public static boolean observed(Slot slot, String pwa, String foreground) {
        String target = target(slot, pwa);
        return target != null && target.equals(foreground);
    }
    public static boolean changedBrowser(String bound, String foreground) {
        return bound != null && browserPackage(foreground) && !bound.equals(foreground);
    }
}
