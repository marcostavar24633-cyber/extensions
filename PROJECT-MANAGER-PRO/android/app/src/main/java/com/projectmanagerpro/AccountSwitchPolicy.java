package com.projectmanagerpro;

/** Pure allowlist for a manually selected app; does not verify accounts or web origins. */
public final class AccountSwitchPolicy {
    private AccountSwitchPolicy() {}
    public enum Slot {
        PWA("PWA"), EDGE("Edge"), FIREFOX("Firefox");
        private final String label;
        Slot(String label){this.label=label;}
        public String label(){return label;}
        public String numberedLabel(){return (ordinal()+1)+" "+label;}
    }
    private static final String EDGE_PACKAGE = "com.microsoft.emmx";
    public static boolean webApk(String pkg) {
        return pkg != null && pkg.matches("org\\.chromium\\.webapk\\.[A-Za-z0-9_]+");
    }
    public static boolean browserPackage(String pkg) {
        // Chrome remains recognized for safe session cancellation, not as a launcher slot.
        return webApk(pkg) || EDGE_PACKAGE.equals(pkg) || "com.android.chrome".equals(pkg) || "org.mozilla.firefox".equals(pkg);
    }
    public static String target(Slot slot, String pwa) {
        switch (slot) {
            case PWA: return webApk(pwa) ? pwa : null;
            case EDGE: return EDGE_PACKAGE;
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
