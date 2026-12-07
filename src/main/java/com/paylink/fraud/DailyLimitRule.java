package com.paylink.fraud;

import com.paylink.ConfigService;
import com.paylink.account.VerificationLevel;
import com.paylink.payment.Payment;
import com.paylink.payment.PaymentRepository;
import com.paylink.payment.PaymentStatus;
import com.paylink.shared.money.Money;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(3)
public class DailyLimitRule implements FraudRule {

    private static final List<PaymentStatus> EXCLUDED_STATUSES =
            List.of(PaymentStatus.REJECTED, PaymentStatus.FAILED);

    private final ConfigService config;
    private final PaymentRepository payments;
    private final Clock clock;

    public DailyLimitRule(ConfigService config, PaymentRepository payments, Clock clock) {
        this.config = config;
        this.payments = payments;
        this.clock = clock;
    }

    @Override
    public FraudResult check(Payment payment) {
        ZoneId zone = ZoneId.of(config.get("fraud.time_zone"));
        LocalDate today = LocalDate.now(clock.withZone(zone));
        Instant start = today.atStartOfDay(zone).toInstant();
        Instant end = today.plusDays(1).atStartOfDay(zone).toInstant();
        Money alreadyPaid = Money.of(
                payments.sumCustomerAmountBetween(
                        payment.getCustomer().getId(), start, end, payment.getId(), EXCLUDED_STATUSES),
                Money.EGP);
        Money dailyLimit = dailyLimitFor(payment);
        if (alreadyPaid.add(payment.getAmountMoney()).isGreaterThan(dailyLimit)) {
            String accountType = payment.getCustomer().getVerificationLevel()
                    == VerificationLevel.VERIFIED ? "verified" : "basic";
            return FraudResult.reject(
                    "Daily limit of " + format(dailyLimit) + " EGP exceeded for a " + accountType
                            + " account (already paid " + format(alreadyPaid) + " today)");
        }
        return FraudResult.pass();
    }

    private Money dailyLimitFor(Payment payment) {
        String key = payment.getCustomer().getVerificationLevel() == VerificationLevel.VERIFIED
                ? "limit.daily.verified"
                : "limit.daily.basic";
        return config.getMoney(key);
    }

        private static String format(Money money) {
                NumberFormat format = NumberFormat.getNumberInstance(Locale.US);
                format.setMinimumFractionDigits(2);
                format.setMaximumFractionDigits(2);
                return format.format(money.amount());
        }
}