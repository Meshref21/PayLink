package com.paylink.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;

class PaymentStateTest {

    private enum Action {
        HOLD_FUNDS,
        REJECT,
        SEND_TO_BILLER,
        COMPLETE,
        FAIL,
        MARK_UNKNOWN,
        REFUND
    }

    static Stream<Arguments> transitionMatrix() {
        List<Arguments> cases = new ArrayList<>();
        for (PaymentStatus status : PaymentStatus.values()) {
            for (Action action : Action.values()) {
                cases.add(Arguments.of(status, action));
            }
        }
        return cases.stream();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("transitionMatrix")
    void completeEightStatesBySevenActionsMatrix(PaymentStatus status, Action action) {
        Payment payment = new Payment(status);
        payment.setId(UUID.randomUUID());
        PaymentStatus before = payment.getStatus();

        if (legalTransition(status, action)) {
            runAction(payment, action);
            assertThat(payment.getStatus()).isEqualTo(expectedStatus(status, action));
            assertThat(payment.getState().getName()).isEqualTo(payment.getStatus().name());
        } else {
            assertThatThrownBy(() -> runAction(payment, action))
                    .isInstanceOf(IllegalPaymentTransitionException.class);
            assertThat(payment.getStatus()).isEqualTo(before);
        }
    }

    @Test
    void unknownCannotBeRefunded() {
        Payment payment = new Payment(PaymentStatus.UNKNOWN);
        payment.setId(UUID.randomUUID());

        assertThatThrownBy(payment::refund)
                .isInstanceOf(IllegalPaymentTransitionException.class);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.UNKNOWN);
    }

    @Test
    void illegalTransitionIsLoggedAtWarn() {
        Logger logger = (Logger) LoggerFactory.getLogger(PaymentStateBase.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        Payment payment = new Payment(PaymentStatus.REFUNDED);
        payment.setId(UUID.randomUUID());

        try {
            assertThatThrownBy(payment::refund)
                    .isInstanceOf(IllegalPaymentTransitionException.class);
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list)
                .anySatisfy(event -> {
                    assertThat(event.getLevel().toString()).isEqualTo("WARN");
                    assertThat(event.getFormattedMessage()).contains(payment.getId().toString());
                    assertThat(event.getFormattedMessage()).contains("REFUNDED");
                    assertThat(event.getFormattedMessage()).contains("refund");
                });
    }

    private static void runAction(Payment payment, Action action) {
        switch (action) {
            case HOLD_FUNDS -> payment.holdFunds();
            case REJECT -> payment.reject();
            case SEND_TO_BILLER -> payment.sendToBiller();
            case COMPLETE -> payment.complete();
            case FAIL -> payment.fail();
            case MARK_UNKNOWN -> payment.markUnknown();
            case REFUND -> payment.refund();
        }
    }

    private static boolean legalTransition(PaymentStatus status, Action action) {
        return switch (status) {
            case INITIATED -> action == Action.HOLD_FUNDS || action == Action.REJECT;
            case FUNDS_HELD -> action == Action.SEND_TO_BILLER;
            case SENT_TO_BILLER -> action == Action.COMPLETE
                    || action == Action.FAIL
                    || action == Action.MARK_UNKNOWN;
            case UNKNOWN -> action == Action.COMPLETE || action == Action.FAIL;
            case FAILED, COMPLETED -> action == Action.REFUND;
            case REJECTED, REFUNDED -> false;
        };
    }

    private static PaymentStatus expectedStatus(PaymentStatus status, Action action) {
        if (status == PaymentStatus.INITIATED && action == Action.HOLD_FUNDS) {
            return PaymentStatus.FUNDS_HELD;
        }
        if (status == PaymentStatus.INITIATED && action == Action.REJECT) {
            return PaymentStatus.REJECTED;
        }
        if (status == PaymentStatus.FUNDS_HELD && action == Action.SEND_TO_BILLER) {
            return PaymentStatus.SENT_TO_BILLER;
        }
        if ((status == PaymentStatus.SENT_TO_BILLER || status == PaymentStatus.UNKNOWN)
                && action == Action.COMPLETE) {
            return PaymentStatus.COMPLETED;
        }
        if ((status == PaymentStatus.SENT_TO_BILLER || status == PaymentStatus.UNKNOWN)
                && action == Action.FAIL) {
            return PaymentStatus.FAILED;
        }
        if (status == PaymentStatus.SENT_TO_BILLER && action == Action.MARK_UNKNOWN) {
            return PaymentStatus.UNKNOWN;
        }
        if ((status == PaymentStatus.FAILED || status == PaymentStatus.COMPLETED)
                && action == Action.REFUND) {
            return PaymentStatus.REFUNDED;
        }
        throw new AssertionError("No expected status for " + status + " / " + action);
    }
}
