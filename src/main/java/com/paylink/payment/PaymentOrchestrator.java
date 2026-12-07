package com.paylink.payment;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.ConfigService;
import com.paylink.account.AccountStatus;
import com.paylink.account.Agent;
import com.paylink.account.Customer;
import com.paylink.account.User;
import com.paylink.account.UserRepository;
import com.paylink.account.VerificationLevel;
import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerCatalogService;
import com.paylink.catalog.BillerService;
import com.paylink.catalog.InputField;
import com.paylink.exceptions.IdempotencyConflictException;
import com.paylink.fees.FeeService;
import com.paylink.payment.dto.BillInquiryRequest;
import com.paylink.payment.dto.BillInquiryResponse;
import com.paylink.payment.dto.CreatePaymentRequest;
import com.paylink.payment.dto.PaymentResponse;
import com.paylink.shared.money.Money;
import com.paylink.wallet.Hold;
import com.paylink.wallet.Wallet;
import com.paylink.wallet.WalletService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Coordinates bill inquiries and payments across catalog, limits, fees, wallet holds,
 * idempotency, biller adapters, state transitions, and audit logging.
 */
@Service
public class PaymentOrchestrator {

    private static final EnumSet<PaymentStatus> EXCLUDED_FROM_DAILY_LIMIT =
            EnumSet.of(PaymentStatus.REJECTED, PaymentStatus.FAILED, PaymentStatus.REFUNDED);

    private final BillerCatalogService billerCatalog;
    private final BillerAdapterFactory adapterFactory;
    private final UserRepository users;
    private final WalletService walletService;
    private final FeeService feeService;
    private final ConfigService configService;
    private final PaymentRepository payments;
    private final PaymentStatusTransitionRepository transitions;
    private final BillInquiryRepository inquiries;
    private final IdempotencyRecordRepository idempotencyRecords;
    private final AuditRecorder auditRecorder;
    private final TransactionTemplate txTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    /** Low-level routing constructor retained for direct adapter-routing tests. */
    public PaymentOrchestrator(
            BillerCatalogService billerCatalog,
            BillerAdapterFactory adapterFactory) {
        this(billerCatalog, adapterFactory, null, null, null, null, null,
                null, null, null, null, null, null, Clock.systemUTC(), null);
    }

    /** Full Spring constructor for end-to-end inquiry and payment orchestration. */
    @Autowired
    public PaymentOrchestrator(
            BillerCatalogService billerCatalog,
            BillerAdapterFactory adapterFactory,
            UserRepository users,
            WalletService walletService,
            FeeService feeService,
            ConfigService configService,
            PaymentRepository payments,
            PaymentStatusTransitionRepository transitions,
            BillInquiryRepository inquiries,
            IdempotencyRecordRepository idempotencyRecords,
            AuditRecorder auditRecorder,
            TransactionTemplate txTemplate,
            ObjectMapper objectMapper,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this.billerCatalog = Objects.requireNonNull(
                billerCatalog, "billerCatalog must not be null");
        this.adapterFactory = Objects.requireNonNull(
                adapterFactory, "adapterFactory must not be null");
        this.users = users;
        this.walletService = walletService;
        this.feeService = feeService;
        this.configService = configService;
        this.payments = payments;
        this.transitions = transitions;
        this.inquiries = inquiries;
        this.idempotencyRecords = idempotencyRecords;
        this.auditRecorder = auditRecorder;
        this.txTemplate = txTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.eventPublisher = eventPublisher;
    }

    public BillerResponse inquire(BillerRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        return adapterFor(request.billerCode()).inquire(request);
    }

    public BillerResponse pay(BillerRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        return adapterFor(request.billerCode()).pay(request);
    }

    public BillerResponse queryStatus(String billerCode, String reference) {
        return adapterFor(billerCode).queryStatus(reference);
    }

    /**
     * Queries a biller for the customer's bill and returns principal, service fee,
     * and total before payment (FR-8).
     */
    public BillInquiryResponse inquireBill(UUID userId, BillInquiryRequest request) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        requireOrchestratorDependencies();

        User user = loadActiveUser(userId);
        BillerService service = billerCatalog.requireActiveService(request.serviceId());
        Biller biller = service.getBiller();
        validateInputFields(service.getId(), request.inputFields());

        Money probeAmount = request.amount() != null
                ? Money.of(request.amount(), Money.EGP)
                : Money.zeroEgp();
        BillerResponse billerResult = adapterFactory.getAdapter(biller).inquire(new BillerRequest(
                "INQ-" + UUID.randomUUID(),
                biller.getCode(),
                service.getType(),
                probeAmount,
                request.inputFields()));
        ensureSuccessfulInquiry(billerResult);

        Money principal = resolveInquiryPrincipal(request.amount(), billerResult);
        Money fee = feeService.feeFor(service.getId(), principal);
        Money total = principal.add(fee);

        BillInquiry saved = persistInquiry(
                user, biller, service, request.inputFields(), principal, fee, total);
        return new BillInquiryResponse(
                saved.getId(),
                biller.getCode(),
                service.getType(),
                principal.amount(),
                fee.amount(),
                total.amount(),
                Money.EGP,
                billerResult.status(),
                billerResult.message());
    }

    /**
     * Executes the happy-path bill payment with idempotency protection:
     * idempotency check -> limits -> inquiry -> fee -> (hold + key in one TX) ->
     * biller -> complete + fee income + audit + cache result (FR-9, FR-10, FR-12).
     */
    public PaymentResponse payBill(
            UUID userId, CreatePaymentRequest request, String idempotencyKey) {
        Objects.requireNonNull(userId, "userId must not be null");
        Objects.requireNonNull(request, "request must not be null");
        requireOrchestratorDependencies();

        Money amount = Money.of(request.amount(), Money.EGP);
        String providedKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : null;
        String requestHash = providedKey != null
                ? hashPaymentRequest(userId, request.serviceId(), amount, request.inputFields())
                : null;

        if (providedKey != null) {
            Optional<IdempotencyRecord> existing = idempotencyRecords.findById(providedKey);
            if (existing.isPresent()) {
                return replayOrConflict(existing.get(), userId, requestHash);
            }
        }

        User user = loadActiveUser(userId);
        walletService.requireWalletOwner(user);
        Wallet wallet = walletService.walletOfUser(userId);

        BillerService service = billerCatalog.requireActiveService(request.serviceId());
        Biller biller = service.getBiller();
        validateInputFields(service.getId(), request.inputFields());
        validateLimits(user, service, amount);

        BillerAdapter adapter = adapterFactory.getAdapter(biller);
        BillerResponse inquiry = adapter.inquire(new BillerRequest(
                "INQ-" + UUID.randomUUID(),
                biller.getCode(),
                service.getType(),
                amount,
                request.inputFields()));
        ensureSuccessfulInquiry(inquiry);
        if (inquiry.amountDue() != null && !inquiry.amountDue().equals(amount)) {
            throw new IllegalArgumentException(
                    "Payment amount " + amount + " does not match bill amount due "
                            + inquiry.amountDue());
        }

        Money fee = feeService.feeFor(service.getId(), amount);
        Money total = amount.add(fee);
        String paymentIdempotencyKey = providedKey != null
                ? providedKey
                : "PAY-" + UUID.randomUUID();
        String serializedInputs = serializeJson(
                request.inputFields(), "Failed to serialize inputFields");

        HeldPaymentContext held;
        try {
            held = txTemplate.execute(status -> {
                Payment payment = new Payment(PaymentStatus.INITIATED);
                payment.setReferenceCode("PAY-" + UUID.randomUUID());
                payment.setCustomer(user);
                if (user instanceof Agent agent) {
                    payment.setAgent(agent);
                }
                payment.setWallet(wallet);
                payment.setBiller(biller);
                payment.setService(service);
                payment.setAmount(amount.amount());
                payment.setFeeAmount(fee.amount());
                payment.setTotalAmount(total.amount());
                payment.setInputValues(serializedInputs);
                payment.setIdempotencyKey(paymentIdempotencyKey);
                payment = payments.saveAndFlush(payment);
                recordTransition(payment, null, PaymentStatus.INITIATED, "Payment initiated");

                Hold hold = walletService.holdFunds(wallet.getId(), payment.getId(), total);

                payment.holdFunds();
                recordTransition(
                        payment,
                        PaymentStatus.INITIATED,
                        PaymentStatus.FUNDS_HELD,
                        "Held " + total + " in wallet");

                payment.sendToBiller();
                recordTransition(
                        payment,
                        PaymentStatus.FUNDS_HELD,
                        PaymentStatus.SENT_TO_BILLER,
                        "Sending payment to " + biller.getCode());
                payment = payments.saveAndFlush(payment);

                if (providedKey != null) {
                    idempotencyRecords.saveAndFlush(new IdempotencyRecord(
                            providedKey, userId, requestHash, payment.getId(), null));
                }

                return new HeldPaymentContext(
                        payment.getId(), hold.getId(), payment.getReferenceCode());
            });
        } catch (DataIntegrityViolationException duplicateRace) {
            if (providedKey != null) {
                IdempotencyRecord winner = idempotencyRecords.findById(providedKey)
                        .orElseThrow(() -> duplicateRace);
                return replayOrConflict(winner, userId, requestHash);
            }
            throw duplicateRace;
        }

        Objects.requireNonNull(held, "Held payment context must not be null");

        BillerResponse billerResponse = adapter.pay(new BillerRequest(
                held.referenceCode(),
                biller.getCode(),
                service.getType(),
                amount,
                request.inputFields()));

        if (billerResponse.timedOut()) {
            throw new IllegalStateException(
                    "Biller payment was not confirmed: "
                            + billerResponse.status() + " - " + billerResponse.message());
        }

        if (!isConfirmed(billerResponse)) {
            String reason = billerResponse.message() != null
                    ? billerResponse.message()
                    : "Biller rejected the payment";
            return txTemplate.execute(status -> {
                Payment managed = payments.findById(held.paymentId())
                        .orElseThrow(() -> new IllegalStateException(
                                "Payment disappeared: " + held.paymentId()));
                managed.fail();
                recordTransition(
                        managed,
                        PaymentStatus.SENT_TO_BILLER,
                        PaymentStatus.FAILED,
                        reason);
                managed = payments.saveAndFlush(managed);
                walletService.releaseHold(held.holdId());
                auditRecorder.record(
                        "user:" + userId,
                        "PAYMENT_FAILED",
                        "Payment to " + biller.getCode() + " failed: " + reason,
                        "PAYMENT",
                        managed.getReferenceCode());

                PaymentResponse response = new PaymentResponse(
                        managed.getId(),
                        managed.getReferenceCode(),
                        biller.getCode(),
                        service.getType(),
                        managed.getAmount(),
                        managed.getFeeAmount(),
                        managed.getTotalAmount(),
                        Money.EGP,
                        managed.getStatus(),
                        managed.getCreatedAt());

                if (providedKey != null) {
                    idempotencyRecords.findById(providedKey).ifPresent(record -> {
                        record.setOriginalResult(
                                serializeJson(response, "Failed to serialize payment response"));
                        idempotencyRecords.save(record);
                    });
                }
                eventPublisher.publishEvent(paymentOutcome(managed, reason));
                return response;
            });
        }

        return txTemplate.execute(status -> {
            Payment managed = payments.findById(held.paymentId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Payment disappeared: " + held.paymentId()));
            managed.complete();
            recordTransition(
                    managed,
                    PaymentStatus.SENT_TO_BILLER,
                    PaymentStatus.COMPLETED,
                    "Biller confirmed: " + billerResponse.billerTransactionId());
            managed = payments.saveAndFlush(managed);

            walletService.convertHold(held.holdId());
            walletService.recordFeeIncome(
                    managed.getId(),
                    fee,
                    "Service fee for payment " + managed.getReferenceCode());
            auditRecorder.record(
                    "user:" + userId,
                    "PAYMENT_COMPLETED",
                    "Paid " + biller.getCode() + " " + amount + " + fee " + fee,
                    "PAYMENT",
                    managed.getReferenceCode());

            PaymentResponse response = new PaymentResponse(
                    managed.getId(),
                    managed.getReferenceCode(),
                    biller.getCode(),
                    service.getType(),
                    managed.getAmount(),
                    managed.getFeeAmount(),
                    managed.getTotalAmount(),
                    Money.EGP,
                    managed.getStatus(),
                    managed.getCreatedAt());

            if (providedKey != null) {
                idempotencyRecords.findById(providedKey).ifPresent(record -> {
                    record.setOriginalResult(
                            serializeJson(response, "Failed to serialize payment response"));
                    idempotencyRecords.save(record);
                });
            }
            eventPublisher.publishEvent(paymentOutcome(
                    managed, "Biller confirmed: " + billerResponse.billerTransactionId()));
            return response;
        });
    }

    private static PaymentOutcomeEvent paymentOutcome(Payment payment, String reason) {
        return new PaymentOutcomeEvent(
                payment.getId(),
                payment.getCustomer().getId(),
                payment.getCustomer().getPhoneNumber(),
                payment.getCustomer().getEmail(),
                payment.getReferenceCode(),
                payment.getBiller().getCode(),
                payment.getTotalAmount(),
                payment.getStatus(),
                reason);
    }

    private PaymentResponse replayOrConflict(
            IdempotencyRecord record, UUID userId, String requestHash) {
        if (!Objects.equals(record.getUserId(), userId)
                || !Objects.equals(record.getRequestHash(), requestHash)) {
            throw new IdempotencyConflictException(
                    "Idempotency-Key already used with different request parameters");
        }
        if (record.getOriginalResult() == null) {
            throw new IdempotencyConflictException(
                    "Payment with this Idempotency-Key is already in progress");
        }
        try {
            return objectMapper.readValue(record.getOriginalResult(), PaymentResponse.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize stored idempotency result", e);
        }
    }

    private String hashPaymentRequest(
            UUID userId, UUID serviceId, Money amount, Map<String, String> inputFields) {
        String canonicalInputs = serializeJson(
                new TreeMap<>(inputFields), "Failed to serialize inputFields");
        String payload = userId + "|" + serviceId + "|"
                + amount.amount().toPlainString() + "|" + canonicalInputs;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private User loadActiveUser(UUID userId) {
        User user = users.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
        if (user.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalStateException("Account is not active: " + user.getStatus());
        }
        return user;
    }

    private void validateInputFields(UUID serviceId, Map<String, String> inputFields) {
        List<InputField> requiredFields = billerCatalog.requiredFieldsOf(serviceId);
        for (InputField field : requiredFields) {
            String value = inputFields.get(field.getName());
            if (field.isRequired() && (value == null || value.isBlank())) {
                throw new IllegalArgumentException(
                        "Missing required input field: " + field.getName());
            }
            if (value != null && !value.isBlank()
                    && field.getValidationPattern() != null
                    && !field.getValidationPattern().isBlank()
                    && !Pattern.matches(field.getValidationPattern(), value.trim())) {
                throw new IllegalArgumentException(
                        "Invalid format for input field: " + field.getName());
            }
        }
    }

    private void validateLimits(User user, BillerService service, Money amount) {
        Money minSingle = configService.getMoney("limit.payment.min").max(service.minMoney());
        Money maxSingle = configService.getMoney("limit.payment.max").min(service.maxMoney());
        if (amount.isLessThan(minSingle) || amount.isGreaterThan(maxSingle)) {
            throw new IllegalArgumentException(
                    "Payment amount " + amount + " must be between "
                            + minSingle + " and " + maxSingle);
        }

        Money dailyLimit = resolveDailyLimit(user);
        Instant startOfDay = LocalDate.now(clock).atStartOfDay(clock.getZone()).toInstant();
        BigDecimal spentTodayRaw = payments.sumCustomerAmountSince(
                user.getId(), startOfDay, EXCLUDED_FROM_DAILY_LIMIT);
        Money spentToday = Money.of(
                spentTodayRaw != null ? spentTodayRaw : BigDecimal.ZERO, Money.EGP);
        if (spentToday.add(amount).isGreaterThan(dailyLimit)) {
            throw new IllegalArgumentException(
                    "Daily payment limit of " + dailyLimit + " exceeded");
        }
    }

    private Money resolveDailyLimit(User user) {
        if (user instanceof Customer customer && customer.getDailyLimitOverride() != null) {
            return Money.of(customer.getDailyLimitOverride(), Money.EGP);
        }
        if (user.getVerificationLevel() == VerificationLevel.VERIFIED) {
            return configService.getMoney("limit.daily.verified");
        }
        return configService.getMoney("limit.daily.basic");
    }

    private static void ensureSuccessfulInquiry(BillerResponse inquiry) {
        if (inquiry.timedOut() || "UNAVAILABLE".equalsIgnoreCase(inquiry.status())) {
            throw new IllegalStateException(inquiry.message());
        }
        if ("METER_NOT_FOUND".equalsIgnoreCase(inquiry.status())) {
            throw new IllegalArgumentException(inquiry.message());
        }
        if ("PAID".equalsIgnoreCase(inquiry.status())) {
            throw new IllegalStateException("Bill is already paid");
        }
    }

    private static Money resolveInquiryPrincipal(BigDecimal requested, BillerResponse inquiry) {
        if (requested != null) {
            Money requestedMoney = Money.of(requested, Money.EGP);
            if (!requestedMoney.isPositive()) {
                throw new IllegalArgumentException("Amount must be positive");
            }
            return requestedMoney;
        }
        if (inquiry.amountDue() != null && inquiry.amountDue().isPositive()) {
            return inquiry.amountDue();
        }
        throw new IllegalArgumentException("Amount is required for this service");
    }

    private BillInquiry persistInquiry(
            User user,
            Biller biller,
            BillerService service,
            Map<String, String> inputFields,
            Money principal,
            Money fee,
            Money total) {
        BillInquiry entity = new BillInquiry();
        entity.setUser(user);
        entity.setBiller(biller);
        entity.setService(service);
        entity.setInputValues(serializeJson(inputFields, "Failed to serialize inputFields"));
        entity.setPrincipalAmount(principal.amount());
        entity.setFeeAmount(fee.amount());
        entity.setTotalAmount(total.amount());
        return inquiries.save(entity);
    }

    private void recordTransition(
            Payment payment, PaymentStatus from, PaymentStatus to, String reason) {
        transitions.save(new PaymentStatusTransition(payment, from, to, reason));
    }

    private String serializeJson(Object value, String errorMessage) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(errorMessage, e);
        }
    }

    private static boolean isConfirmed(BillerResponse response) {
        return !response.timedOut()
                && ("CONFIRMED".equalsIgnoreCase(response.status())
                        || "SUCCESS".equalsIgnoreCase(response.status()));
    }

    private void requireOrchestratorDependencies() {
        if (users == null || walletService == null || feeService == null
                || configService == null || payments == null || transitions == null
                || inquiries == null || idempotencyRecords == null || auditRecorder == null
                || txTemplate == null || objectMapper == null || eventPublisher == null) {
            throw new IllegalStateException(
                    "PaymentOrchestrator was constructed without full Spring dependencies");
        }
    }

    private BillerAdapter adapterFor(String billerCode) {
        if (billerCode == null || billerCode.isBlank()) {
            throw new IllegalArgumentException("billerCode must not be null or blank");
        }
        String normalizedCode = billerCode.trim().toUpperCase(Locale.ROOT);
        Biller biller = billerCatalog.findActiveByCode(normalizedCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown or inactive biller: " + normalizedCode));
        return adapterFactory.getAdapter(biller);
    }

    private record HeldPaymentContext(UUID paymentId, UUID holdId, String referenceCode) {}
}
