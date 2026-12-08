package com.paylink.fraud;

import com.paylink.ConfigService;
import com.paylink.account.User;
import com.paylink.account.VerificationLevel;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import com.paylink.shared.money.Money;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(30)
public class DailyLimitRule implements FraudRule {

    private static final List<PaymentStatus> NOT_COUNTED =
            List.of(PaymentStatus.REJECTED, PaymentStatus.FAILED);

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
        User customer = payment.getCustomer();
        VerificationLevel level = customer.getVerificationLevel();
        Money limit = config.getMoney(level == VerificationLevel.VERIFIED
                ? "limit.daily.verified" : "limit.daily.basic");

        ZoneId zone = ZoneId.of(config.get("limit.daily.zone"));
        Instant startOfDay = clock.instant().atZone(zone).toLocalDate()
                .atStartOfDay(zone).toInstant();

        Money paidToday = Money.of(
                payments.sumCustomerAmountSinceExcluding(
                        customer.getId(), startOfDay, FraudSupport.idOf(payment), NOT_COUNTED),
                Money.EGP);

        if (paidToday.add(payment.getAmountMoney()).isGreaterThan(limit)) {
            return FraudResult.reject("Daily limit of " + FraudSupport.money(limit)
                    + " EGP exceeded for a " + level.name().toLowerCase(Locale.ROOT)
                    + " account (already paid " + FraudSupport.money(paidToday) + " today)");
        }
        return FraudResult.pass();
    }
}