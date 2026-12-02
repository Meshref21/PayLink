package com.paylink.shared.money;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyTest {

    // ---------- addition / subtraction ----------

    @Test
    void addsAmountsInSameCurrency() {
        Money total = Money.egp("350.00").add(Money.egp("2.50"));
        assertEquals(Money.egp("352.50"), total);
        assertEquals("352.50 EGP", total.toString());
    }

    @Test
    void subtractsAmountsAndMayGoNegative() {
        assertEquals(Money.egp("97.50"), Money.egp("100").subtract(Money.egp("2.50")));
        Money negative = Money.egp("1").subtract(Money.egp("3"));
        assertTrue(negative.isNegative());
        assertEquals(Money.egp("-2.00"), negative);
    }

    @Test
    void operationsDoNotMutateOperands() {
        Money a = Money.egp("10.00");
        Money b = Money.egp("5.00");
        a.add(b);
        a.subtract(b);
        a.multiply(new BigDecimal("2"));
        assertEquals(Money.egp("10.00"), a);
        assertEquals(Money.egp("5.00"), b);
    }

    @Test
    void addingManySmallAmountsHasNoFloatingPointDrift() {
        Money sum = Money.zeroEgp();
        for (int i = 0; i < 10; i++) {
            sum = sum.add(Money.egp("0.10"));
        }
        assertEquals(Money.egp("1.00"), sum);
    }

    // ---------- rounding (HALF_UP, scale 2) ----------

    @ParameterizedTest
    @CsvSource({
            "1.004,  1.00",
            "1.005,  1.01",   // tie rounds up
            "1.0049, 1.00",
            "2.675,  2.68",   // classic double trap; exact with BigDecimal
            "-1.005, -1.01",  // HALF_UP rounds ties away from zero
            "10,     10.00",
            "10.1,   10.10"
    })
    void roundsToTwoDecimalsHalfUp(String input, String expected) {
        Money m = Money.of(input, "EGP");
        assertEquals(new BigDecimal(expected), m.amount());
        assertEquals(2, m.amount().scale());
    }

    @ParameterizedTest
    @CsvSource({
            "350.00, 0.015, 5.25",   // 1.5% fee
            "10.00,  0.015, 0.15",
            "33.33,  0.015, 0.50",   // 0.49995 -> 0.50
            "2.50,   0.40,  1.00",   // 40% agent commission
            "2.55,   0.40,  1.02"    // 1.020 exact
    })
    void multiplyRoundsOnceAtTheEnd(String amount, String factor, String expected) {
        Money result = Money.egp(amount).multiply(new BigDecimal(factor));
        assertEquals(Money.egp(expected), result);
    }

    @Test
    void percentageFeeWithMinimumCanBeComposedWithMax() {
        Money minFee = Money.egp("1.00");
        Money fee = Money.egp("20.00").multiply(new BigDecimal("0.015")).max(minFee); // 0.30 -> 1.00
        assertEquals(Money.egp("1.00"), fee);
    }

    // ---------- comparisons ----------

    @Test
    void isGreaterThanOrEqualWorks() {
        Money balance = Money.egp("352.50");
        assertTrue(balance.isGreaterThanOrEqual(Money.egp("352.50")));
        assertTrue(balance.isGreaterThanOrEqual(Money.egp("352.49")));
        assertFalse(balance.isGreaterThanOrEqual(Money.egp("352.51")));
    }

    @Test
    void lessThanAndSignPredicates() {
        assertTrue(Money.egp("4.99").isLessThan(Money.egp("5")));
        assertFalse(Money.egp("5").isLessThan(Money.egp("5.00")));
        assertTrue(Money.zeroEgp().isZero());
        assertFalse(Money.zeroEgp().isPositive());
        assertFalse(Money.zeroEgp().isNegative());
        assertTrue(Money.egp("0.01").isPositive());
        assertTrue(Money.egp("-0.01").isNegative());
    }

    @Test
    void compareToIsConsistentWithOrdering() {
        assertTrue(Money.egp("1").compareTo(Money.egp("2")) < 0);
        assertTrue(Money.egp("2").compareTo(Money.egp("1")) > 0);
        assertEquals(0, Money.egp("1.0").compareTo(Money.egp("1.00")));
    }

    // ---------- equality / hashing ----------

    @Test
    void equalityIgnoresInputScale() {
        Money a = Money.egp("10");
        Money b = Money.egp("10.0");
        Money c = Money.egp("10.00");
        assertEquals(a, b);
        assertEquals(b, c);
        assertEquals(a.hashCode(), b.hashCode());
        assertEquals(b.hashCode(), c.hashCode());
    }

    @Test
    void zeroValuesAreEqualWhateverTheirOrigin() {
        Money z1 = Money.zeroEgp();
        Money z2 = Money.egp("0.000");
        Money z3 = Money.egp("5").subtract(Money.egp("5"));
        assertEquals(z1, z2);
        assertEquals(z1, z3);
        assertEquals(z1.hashCode(), z3.hashCode());
    }

    @Test
    void worksInHashSets() {
        Set<Money> set = new HashSet<>();
        set.add(Money.egp("10"));
        assertTrue(set.contains(Money.egp("10.00")));
        assertFalse(set.contains(Money.egp("10.01")));
    }

    @Test
    void differentCurrenciesAreNotEqual() {
        assertNotEquals(Money.of("10", "EGP"), Money.of("10", "USD"));
        assertNotEquals(Money.egp("10"), null);
        assertNotEquals(Money.egp("10"), "10.00 EGP");
    }

    @Test
    void currencyCodeIsNormalized() {
        assertEquals(Money.of("1", "EGP"), Money.of("1", " egp "));
        assertEquals("EGP", Money.of("1", "egp").currency());
    }

    // ---------- piasters (adapter boundary helpers) ----------

    @Test
    void convertsToAndFromMinorUnits() {
        assertEquals(35000L, Money.egp("350.00").toMinorUnits());
        assertEquals(Money.egp("350.00"), Money.ofMinor(35000, "EGP"));
        assertEquals(Money.egp("0.01"), Money.ofMinor(1, "EGP"));
        assertEquals(Money.egp("-2.50"), Money.ofMinor(-250, "EGP"));
    }

    // ---------- invalid input ----------

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "abc", "1,5", "1.2.3", "NaN"})
    void rejectsInvalidAmountStrings(String bad) {
        assertThrows(IllegalArgumentException.class, () -> Money.of(bad, "EGP"));
    }

    @Test
    void rejectsNullBigDecimal() {
        assertThrows(IllegalArgumentException.class, () -> Money.of((BigDecimal) null, "EGP"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "XXX1", "EG", "JPY"}) // JPY: 0 fraction digits, unsupported
    void rejectsInvalidCurrency(String bad) {
        assertThrows(IllegalArgumentException.class, () -> Money.of("1", bad));
    }

    @Test
    void rejectsCurrencyMismatchOnArithmeticAndComparison() {
        Money egp = Money.of("10", "EGP");
        Money usd = Money.of("10", "USD");
        assertThrows(IllegalArgumentException.class, () -> egp.add(usd));
        assertThrows(IllegalArgumentException.class, () -> egp.subtract(usd));
        assertThrows(IllegalArgumentException.class, () -> egp.isGreaterThanOrEqual(usd));
        assertThrows(IllegalArgumentException.class, () -> egp.isLessThan(usd));
        assertThrows(IllegalArgumentException.class, () -> egp.compareTo(usd));
        assertThrows(IllegalArgumentException.class, () -> egp.max(usd));
    }

    @Test
    void rejectsNullOperands() {
        Money m = Money.egp("1");
        assertThrows(IllegalArgumentException.class, () -> m.add(null));
        assertThrows(IllegalArgumentException.class, () -> m.subtract(null));
        assertThrows(IllegalArgumentException.class, () -> m.isGreaterThanOrEqual(null));
        assertThrows(IllegalArgumentException.class, () -> m.multiply(null));
    }

    @Test
    void toMinorUnitsOverflowFailsLoudly() {
        Money huge = Money.of(new BigDecimal("1E+20"), "EGP");
        assertThrows(ArithmeticException.class, huge::toMinorUnits);
    }
}
