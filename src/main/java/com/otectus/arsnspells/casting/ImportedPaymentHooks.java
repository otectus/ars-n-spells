package com.otectus.arsnspells.casting;

/** Startup evidence for the native hooks needed to run paid imported glyphs. */
public final class ImportedPaymentHooks {
    private static volatile boolean verified = true;

    private ImportedPaymentHooks() {}

    public static boolean available() {
        return verified;
    }

    public static void record(boolean ready) {
        verified = ready;
    }
}
