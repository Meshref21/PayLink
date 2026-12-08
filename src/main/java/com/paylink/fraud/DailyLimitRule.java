package com.paylink.fraud;

import com.paylink.ConfigService;
import com.paylink.account.Customer;
import com.paylink.account.User;
import com.paylink.account.VerificationLevel;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import com.paylink.shared.money.Money;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(30)
public class DailyLimitRule implements FraudRule {

    private static final List<PaymentStatus> NOT_COUNTED =
            List.of(PaymentStatus.REJECTED, PaymentStatus.FAILED, PaymentStatus.REFUNDED);

    private final PaymentRepository payments;
    private final ConfigService config;
    private final Clock clock;

    public DailyLimitRule(PaymentRepository payments, ConfigService config, Clock clock) {
        this.payments = payments;
        this.config = config;
        this.clock = clock;
    }

    @Override
    public String name() {
        return "DailyLimit";
    }

    @Override
    public FraudResult check(Payment payment) {
        User payer = payment.getCustomer();
        Optional<BigDecimal> override = FraudSupport.customerOf(payment)
                .map(Customer::getDailyLimitOverride);

        Money limit;
        String account;
        if (override.isPresent()) {
            limit = Money.of(override.get(), Money.EGP);
            account = "this account";
        } else {
            VerificationLevel level = payer.getVerificationLevel();
            limit = config.getMoney(level == VerificationLevel.VERIFIED
                    ? "limit.daily.verified" : "limit.daily.basic");
            account = "a " + level.name().toLowerCase(Locale.ROOT) + " account";
        }

        ZoneId zone = ZoneId.of(config.get("limit.daily.zone"));
        Instant startOfDay = clock.instant().atZone(zone).toLocalDate()
                .atStartOfDay(zone).toInstant();

        Money paidToday = Money.of(
                payments.sumCustomerAmountSinceExcluding(
                        payer.getId(), startOfDay, FraudSupport.idOf(payment), NOT_COUNTED),
                Money.EGP);

        if (paidToday.add(payment.getAmountMoney()).isGreaterThan(limit)) {
            return FraudResult.reject("Daily limit of " + FraudSupport.money(limit)
                    + " EGP exceeded for " + account
                    + " (already paid " + FraudSupport.money(paidToday) + " today)");
        }
        return FraudResult.pass();
    }
}