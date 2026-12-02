package com.paylink.shared.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Locale;

/**
 * Immutable monetary amount backed by {@link BigDecimal}.
 *
 * <p>Rules:
 * <ul>
 *   <li>Scale is always {@value #SCALE}; rounding is always {@link RoundingMode#HALF_UP}.
 *       Any input with more decimals is rounded once, at construction.</li>
 *   <li>Currency is an ISO-4217 code with exactly 2 fraction digits (EGP, USD, ...).</li>
 *   <li>Binary operations and comparisons require the same currency, otherwise
 *       {@link IllegalArgumentException}.</li>
 *   <li>No {@code float}/{@code double} anywhere; equality is numeric (10.0 == 10.00).</li>
 * </ul>
 * Negative amounts are allowed (e.g. a debit delta); callers such as the wallet decide
 * whether a negative result is legal.
 */
public final class Money implements Comparable<Money> {

    public static final String EGP = "EGP";
    public static final int SCALE = 2;
    public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private final BigDecimal amount;   // always scale 2
    private final String currency;     // upper-case ISO code

    private Money(BigDecimal amount, String currency) {
        this.amount = amount;
        this.currency = currency;
    }

    // ---------- factories ----------

    /** Creates money from a BigDecimal, rounding to scale 2 with HALF_UP. */
    public static Money of(BigDecimal amount, String currency) {
        if (amount == null) {
            throw new IllegalArgumentException("amount must not be null");
        }
        return new Money(amount.setScale(SCALE, ROUNDING), normalizeCurrency(currency));
    }

    /** Creates money from a decimal string such as "350.00". */
    public static Money of(String amount, String currency) {
        if (amount == null || amount.isBlank()) {
            throw new IllegalArgumentException("amount must not be null or blank");
        }
        BigDecimal parsed;
        try {
            parsed = new BigDecimal(amount.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid amount: " + amount, e);
        }
        return of(parsed, currency);
    }

    /** Shortcut for EGP, e.g. {@code Money.egp("352.50")}. */
    public static Money egp(String amount) {
        return of(amount, EGP);
    }

    public static Money zeroEgp() {
        return of(BigDecimal.ZERO, EGP);
    }

    /** Creates money from minor units (piasters for EGP): 35000 -> 350.00. */
    public static Money ofMinor(long minorUnits, String currency) {
        return of(BigDecimal.valueOf(minorUnits, SCALE), currency);
    }

    // ---------- arithmetic ----------

    public Money add(Money other) {
        requireSameCurrency(other);
        return new Money(amount.add(other.amount), currency);
    }

    public Money subtract(Money other) {
        requireSameCurrency(other);
        return new Money(amount.subtract(other.amount), currency);
    }

    /**
     * Multiplies by a factor (e.g. {@code new BigDecimal("0.015")} for a 1.5% fee) and
     * rounds once at the end to scale 2 HALF_UP.
     */
    public Money multiply(BigDecimal factor) {
        if (factor == null) {
            throw new IllegalArgumentException("factor must not be null");
        }
        return new Money(amount.multiply(factor).setScale(SCALE, ROUNDING), currency);
    }

    /** Larger of the two (useful for "1.5%, minimum 1 EGP"). */
    public Money max(Money other) {
        return compareTo(other) >= 0 ? this : other;
    }

    /** Smaller of the two. */
    public Money min(Money other) {
        return compareTo(other) <= 0 ? this : other;
    }

    // ---------- comparisons ----------

    public boolean isGreaterThanOrEqual(Money other) {
        return compareTo(other) >= 0;
    }

    public boolean isGreaterThan(Money other) {
        return compareTo(other) > 0;
    }

    public boolean isLessThan(Money other) {
        return compareTo(other) < 0;
    }

    public boolean isZero() {
        return amount.signum() == 0;
    }

    public boolean isPositive() {
        return amount.signum() > 0;
    }

    public boolean isNegative() {
        return amount.signum() < 0;
    }

    /** Numeric comparison; throws if currencies differ. */
    @Override
    public int compareTo(Money other) {
        requireSameCurrency(other);
        return amount.compareTo(other.amount);
    }

    // ---------- accessors ----------

    public BigDecimal amount() {
        return amount;
    }

    public String currency() {
        return currency;
    }

    /** Minor units (piasters for EGP): 350.00 -> 35000. Exact; never loses precision. */
    public long toMinorUnits() {
        return amount.movePointRight(SCALE).longValueExact();
    }

    // ---------- Object ----------

    /** Equal when same currency and numerically equal amount (scale is always 2 anyway). */
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Money other)) return false;
        return currency.equals(other.currency) && amount.compareTo(other.amount) == 0;
    }

    @Override
    public int hashCode() {
        // stripTrailingZeros keeps the hash consistent with compareTo-based equals
        return 31 * currency.hashCode() + amount.stripTrailingZeros().hashCode();
    }

    @Override
    public String toString() {
        return amount.toPlainString() + " " + currency;
    }

    // ---------- helpers ----------

    private void requireSameCurrency(Money other) {
        if (other == null) {
            throw new IllegalArgumentException("other money must not be null");
        }
        if (!currency.equals(other.currency)) {
            throw new IllegalArgumentException(
                    "currency mismatch: " + currency + " vs " + other.currency);
        }
    }

    private static String normalizeCurrency(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("currency must not be null or blank");
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        Currency c;
        try {
            c = Currency.getInstance(normalized);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown currency: " + code, e);
        }
        if (c.getDefaultFractionDigits() != SCALE) {
            throw new IllegalArgumentException(
                    "unsupported currency (needs " + SCALE + " fraction digits): " + normalized);
        }
        return normalized;
    }
}
