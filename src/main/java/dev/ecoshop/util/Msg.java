package dev.ecoshop.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Small helper for translating legacy '&' color codes into Adventure
 * components and formatting money values.
 */
public final class Msg {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();
    private static final NumberFormat MONEY = NumberFormat.getNumberInstance(Locale.US);

    static {
        MONEY.setMinimumFractionDigits(2);
        MONEY.setMaximumFractionDigits(2);
        MONEY.setGroupingUsed(true);
    }

    private Msg() {
    }

    /** Parse a legacy '&' colored string into a Component (italic disabled). */
    public static Component c(String s) {
        return LEGACY.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    /** Plain, non-colored text component. */
    public static Component t(String s) {
        return Component.text(s).decoration(TextDecoration.ITALIC, false);
    }

    /** Round a money value to two decimals. */
    public static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    /** Format an amount with the currency symbol, e.g. "$1,250.50". */
    public static String money(double amount, String symbol) {
        return symbol + MONEY.format(round2(amount));
    }
}
