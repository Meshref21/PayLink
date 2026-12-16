package com.paylink.payment;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paylink.ConfigService;
import com.paylink.account.AccountStatus;
import com.paylink.account.Agent;
import com.paylink.account.User;
import com.paylink.account.UserRepository;
import com.paylink.audit.AuditRecorder;
import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.biller.topupnet.dto.TopUpNetCallbackRequest;
import com.paylink.biller.topupnet.dto.TopUpNetCallbackResponse;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerCatalogService;
import com.paylink.catalog.BillerService;
import com.paylink.catalog.InputField;
import com.paylink.exceptions.IdempotencyConflictException;
import com.paylink.exceptions.PaymentNotFoundException;
import com.paylink.fees.FeeService;
import com.paylink.fraud.FraudResult;
import com.paylink.fraud.FraudRuleChain;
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
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Coordinates bill inquiries and payments across catalog, limits, fees, wallet
 * holds,
 * idempotency, biller adapters, state transitions, and audit logging.
 */
@Service
public class PaymentOrchestrator {

    private static final Logger LOGGER = LoggerFactory.getLogger(PaymentOrchestrator.class);
    private static final BigDecimal DEFAULT_AGENT_COMMISSION_RATE = new BigDecimal("0.40");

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
    private final FraudRuleChain fraudRuleChain;
    private final TransactionTemplate txTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;
    private final RetryScheduler retryScheduler;

    /** Low-level routing constructor retained for direct adapter-routing tests. */
    public PaymentOrchestrator(
            BillerCatalogService billerCatalog,
            BillerAdapterFactory adapterFactory) {
        this(billerCatalog, adapterFactory, null, null, null, null, null,
                null, null, null, null, null, null, null, Clock.systemUTC(), null, null);
    }

    /** Existing full constructor retained for direct unit tests. */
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
            FraudRuleChain fraudRuleChain,
            TransactionTemplate txTemplate,
            ObjectMapper objectMapper,
            Clock clock,
            ApplicationEventPublisher eventPublisher) {
        this(billerCatalog, adapterFactory, users, walletService, feeService, configService,
                payments, transitions, inquiries, idempotencyRecords, auditRecorder,
                fraudRuleChain, txTemplate, objectMapper, clock, eventPublisher, null);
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
            FraudRuleChain fraudRuleChain,
            TransactionTemplate txTemplate,
            ObjectMapper objectMapper,
            Clock clock,
            ApplicationEventPublisher eventPublisher,
            RetryScheduler retryScheduler) {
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
        this.fraudRuleChain = fraudRuleChain;
        this.txTemplate = txTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.eventPublisher = eventPublisher;
        this.retryScheduler = retryScheduler;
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
     * idempotency check -> fraud chain -> inquiry -> fee -> (hold + key in one TX)
     * ->
     * biller -> complete + fee income + audit + cache result (FR-9, FR-10, FR-12,
     * FR-18, FR-19).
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

        // The fraud chain decides on blocked accounts, so no "active" check here.
        User user = loadUser(userId);
        walletService.requireWalletOwner(user);
        Wallet wallet = walletService.walletOfUser(userId);

        BillerService service = billerCatalog.requireActiveService(request.serviceId());
        Biller biller = service.getBiller();
        validateInputFields(service.getId(), request.inputFields());
        validateServiceRange(service, amount);

        // The fee depends only on service + amount. It is needed before the fraud check
        // because a rejected payment is saved too (fee and total are NOT NULL columns).
        Money fee = feeService.feeFor(service.getId(), amount);
        Money total = amount.add(fee);
        String serializedInputs = serializeJson(
                request.inputFields(), "Failed to serialize inputFields");

        // Fraud chain: blocked -> single limit -> daily limit -> velocity.
        Payment candidate = buildPayment(
                user, wallet, biller, service, amount, fee, total, serializedInputs,
                "PAY-" + UUID.randomUUID());
        FraudResult fraud = fraudRuleChain.check(candidate);
        if (!fraud.passed()) {
            persistRejected(candidate, fraud.reason());
            throw new IllegalArgumentException(fraud.reason());
        }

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

        // The client's idempotency key is attached only once the fraud check has
        // passed.
        candidate.setIdempotencyKey(
                providedKey != null ? providedKey : "PAY-" + UUID.randomUUID());

        HeldPaymentContext held;
        try {
            held = txTemplate.execute(status -> {
                Payment payment = payments.saveAndFlush(candidate);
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
            String reason = billerResponse.message() != null
                    ? billerResponse.message()
                    : "Biller request timed out";
            return txTemplate.execute(status -> {
                Payment managed = lockPaymentById(held.paymentId());
                if (managed.getStatus() == PaymentStatus.SENT_TO_BILLER) {
                    managed.markUnknown();
                    recordTransition(
                            managed,
                            PaymentStatus.SENT_TO_BILLER,
                            PaymentStatus.UNKNOWN,
                            reason);
                    managed = payments.saveAndFlush(managed);
                    auditRecorder.record(
                            "user:" + userId,
                            "PAYMENT_UNKNOWN",
                            "Payment to " + biller.getCode() + " timed out: " + reason,
                            "PAYMENT",
                            managed.getReferenceCode());
                    if (retryScheduler != null) {
                        retryScheduler.schedulePayment(managed.getId());
                    }
                }
                PaymentResponse response = toPaymentResponse(managed);
                updateIdempotencyResult(providedKey, response);
                return response;
            });
        }

        if (isAccepted(billerResponse)) {
            return txTemplate.execute(status -> {
                Payment managed = lockPaymentById(held.paymentId());
                PaymentResponse response = toPaymentResponse(managed);
                updateIdempotencyResult(providedKey, response);
                return response;
            });
        }

        if (!isConfirmed(billerResponse)) {
            String reason = billerResponse.message() != null
                    ? billerResponse.message()
                    : "Biller rejected the payment";
            return txTemplate.execute(status -> {
                Payment managed = lockPaymentById(held.paymentId());
                if (managed.getStatus() == PaymentStatus.SENT_TO_BILLER) {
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
                    publishOutcome(managed, reason);
                }

                PaymentResponse response = toPaymentResponse(managed);
                updateIdempotencyResult(providedKey, response);
                return response;
            });
        }

        return txTemplate.execute(status -> {
            Payment managed = lockPaymentById(held.paymentId());
            if (managed.getStatus() == PaymentStatus.SENT_TO_BILLER) {
                managed = finalizeCompletedPayment(
                        managed,
                        held.holdId(),
                        "user:" + userId,
                        "Biller confirmed: " + billerResponse.billerTransactionId());
            }

            PaymentResponse response = toPaymentResponse(managed);
            updateIdempotencyResult(providedKey, response);
            return response;
        });
    }

    /**
     * Processes an asynchronous TopUpNet callback idempotently under a pessimistic
     * row lock
     * (FR-14, Hard Case #6).
     */
    public TopUpNetCallbackResponse handleTopUpNetCallback(TopUpNetCallbackRequest callback) {
        Objects.requireNonNull(callback, "callback must not be null");
        requireOrchestratorDependencies();

        String referenceId = callback.referenceId() != null ? callback.referenceId().trim() : "";
        if (referenceId.isEmpty()) {
            throw new IllegalArgumentException("referenceId must not be blank");
        }
        String normalizedStatus = callback.status() != null
                ? callback.status().trim().toUpperCase(Locale.ROOT)
                : "";
        boolean isSuccess;
        if ("SUCCESS".equals(normalizedStatus)) {
            isSuccess = true;
        } else if ("FAILED".equals(normalizedStatus)) {
            isSuccess = false;
        } else {
            throw new IllegalArgumentException(
                    "Unsupported TopUpNet callback status: " + callback.status());
        }

        return txTemplate.execute(status -> {
            Payment managed = lockPaymentByReferenceCode(referenceId);
            PaymentStatus current = managed.getStatus();

            if (isSuccess) {
                if (current == PaymentStatus.COMPLETED) {
                    LOGGER.info(
                            "Ignoring duplicate SUCCESS TopUpNet callback for reference {} (tx={})",
                            referenceId,
                            callback.transactionId());
                    return new TopUpNetCallbackResponse(
                            "DUPLICATE_IGNORED", referenceId, PaymentStatus.COMPLETED);
                }
                if (current != PaymentStatus.SENT_TO_BILLER && current != PaymentStatus.UNKNOWN) {
                    throw new IllegalPaymentTransitionException(
                            managed.getId(), current.name(), "CALLBACK_SUCCESS");
                }
                UUID holdId = walletService.holdIdForPayment(managed.getId());
                String reason = (callback.transactionId() != null
                        && !callback.transactionId().isBlank())
                                ? "TopUpNet callback confirmed: " + callback.transactionId()
                                : "TopUpNet callback confirmed";
                managed = finalizeCompletedPayment(managed, holdId, "BILLER:TOPUP_NET", reason);
                updateIdempotencyResultByPaymentId(managed.getId(), toPaymentResponse(managed));
                return new TopUpNetCallbackResponse(
                        "PROCESSED", referenceId, PaymentStatus.COMPLETED);
            }

            if (current == PaymentStatus.FAILED || current == PaymentStatus.REFUNDED) {
                LOGGER.info(
                        "Ignoring duplicate FAILED TopUpNet callback for reference {} (tx={})"
                                + " in state {}",
                        referenceId,
                        callback.transactionId(),
                        current);
                return new TopUpNetCallbackResponse("DUPLICATE_IGNORED", referenceId, current);
            }
            if (current != PaymentStatus.SENT_TO_BILLER && current != PaymentStatus.UNKNOWN) {
                throw new IllegalPaymentTransitionException(
                        managed.getId(), current.name(), "CALLBACK_FAILED");
            }

            UUID holdId = walletService.holdIdForPayment(managed.getId());
            String reason = (callback.message() != null && !callback.message().isBlank())
                    ? callback.message()
                    : "TopUpNet payment failed";
            managed.fail();
            recordTransition(managed, current, PaymentStatus.FAILED, reason);
            walletService.releaseHold(holdId);
            publishOutcome(managed, reason);
            managed.refund();
            recordTransition(
                    managed,
                    PaymentStatus.FAILED,
                    PaymentStatus.REFUNDED,
                    "Hold released and funds refunded to wallet");
            managed = payments.saveAndFlush(managed);
            auditRecorder.record(
                    "BILLER:TOPUP_NET",
                    "PAYMENT_REFUNDED",
                    "TopUpNet payment " + managed.getReferenceCode()
                            + " failed and refunded: " + reason,
                    "PAYMENT",
                    managed.getReferenceCode());
            updateIdempotencyResultByPaymentId(managed.getId(), toPaymentResponse(managed));
            return new TopUpNetCallbackResponse(
                    "PROCESSED", referenceId, PaymentStatus.REFUNDED);
        });
    }

    private Payment finalizeCompletedPayment(
            Payment managed, UUID holdId, String actorWho, String reason) {
        PaymentStatus previousStatus = managed.getStatus();
        managed.complete();
        recordTransition(managed, previousStatus, PaymentStatus.COMPLETED, reason);
        managed = payments.saveAndFlush(managed);

        walletService.convertHold(holdId);
        Money fee = managed.getFeeAmountMoney();
        String billerCode = managed.getBiller().getCode();
        walletService.recordFeeIncome(
                managed.getId(),
                fee,
                "Service fee for payment " + managed.getReferenceCode());
        if (managed.getAgent() != null && fee.isPositive()) {
            Money commission = fee.multiply(resolveAgentCommissionRate(managed.getAgent()));
            if (commission.isPositive()) {
                walletService.creditCommission(
                        managed.getWallet().getId(),
                        managed.getId(),
                        commission,
                        "Agent commission for payment " + managed.getReferenceCode());
                auditRecorder.record(
                        "agent:" + managed.getAgent().getId(),
                        "COMMISSION_CREDITED",
                        "Credited " + commission + " commission for "
                                + managed.getReferenceCode(),
                        "PAYMENT",
                        managed.getReferenceCode());
            }
        }
        auditRecorder.record(
                actorWho,
                "PAYMENT_COMPLETED",
                "Paid " + billerCode + " " + managed.getAmountMoney() + " + fee " + fee,
                "PAYMENT",
                managed.getReferenceCode());
        publishOutcome(managed, reason);
        return managed;
    }

    private BigDecimal resolveAgentCommissionRate(User agentUser) {
        try {
            BigDecimal configured = configService.getDecimal("commission.agent.percentage");
            if (configured != null) {
                return configured;
            }
        } catch (RuntimeException ignored) {
            // Fall back to the Agent entity rate or default 40% if config is absent in a
            // unit test.
        }
        if (agentUser instanceof Agent agent && agent.getCommissionRate() != null) {
            return agent.getCommissionRate();
        }
        return DEFAULT_AGENT_COMMISSION_RATE;
    }

    private Payment lockPaymentById(UUID paymentId) {
        return payments.findByIdForUpdate(paymentId)
                .or(() -> payments.findById(paymentId))
                .orElseThrow(() -> new IllegalStateException("Payment disappeared: " + paymentId));
    }

    private Payment lockPaymentByReferenceCode(String referenceCode) {
        return payments.findByReferenceCodeForUpdate(referenceCode)
                .or(() -> payments.findByReferenceCode(referenceCode))
                .orElseThrow(() -> new PaymentNotFoundException(
                        "Payment not found for reference: " + referenceCode));
    }

    private static PaymentResponse toPaymentResponse(Payment managed) {
        return new PaymentResponse(
                managed.getId(),
                managed.getReferenceCode(),
                managed.getBiller().getCode(),
                managed.getService().getType(),
                managed.getAmount(),
                managed.getFeeAmount(),
                managed.getTotalAmount(),
                Money.EGP,
                managed.getStatus(),
                managed.getCreatedAt(),
                managed.getStatus() == PaymentStatus.UNKNOWN
                        ? "Payment is being processed"
                        : null);
    }

    private void updateIdempotencyResult(String providedKey, PaymentResponse response) {
        if (providedKey != null) {
            idempotencyRecords.findById(providedKey).ifPresent(record -> {
                record.setOriginalResult(
                        serializeJson(response, "Failed to serialize payment response"));
                idempotencyRecords.save(record);
            });
        }
    }

    private void updateIdempotencyResultByPaymentId(UUID paymentId, PaymentResponse response) {
        idempotencyRecords.findByPaymentId(paymentId).ifPresent(record -> {
            record.setOriginalResult(
                    serializeJson(response, "Failed to serialize payment response"));
            idempotencyRecords.save(record);
        });
    }

    private void publishOutcome(Payment payment, String reason) {
        if (eventPublisher != null) {
            eventPublisher.publishEvent(paymentOutcome(payment, reason));
        }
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

    private User loadUser(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + userId));
    }

    private User loadActiveUser(UUID userId) {
        User user = loadUser(userId);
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

    /**
     * Per-service min/max from the biller catalog. Global limits are in the fraud
     * chain.
     */
    private void validateServiceRange(BillerService service, Money amount) {
        Money min = service.minMoney();
        Money max = service.maxMoney();
        if (amount.isLessThan(min) || amount.isGreaterThan(max)) {
            throw new IllegalArgumentException(
                    "Payment amount " + amount + " must be between " + min + " and " + max);
        }
    }

    private Payment buildPayment(
            User user, Wallet wallet, Biller biller, BillerService service,
            Money amount, Money fee, Money total, String serializedInputs,
            String idempotencyKey) {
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
        payment.setIdempotencyKey(idempotencyKey);
        return payment;
    }

    /**
     * Saves a fraud-rejected payment as INITIATED -> REJECTED. No money is held.
     */
    private void persistRejected(Payment payment, String reason) {
        txTemplate.executeWithoutResult(status -> {
            Payment saved = payments.saveAndFlush(payment);
            recordTransition(saved, null, PaymentStatus.INITIATED, "Payment initiated");
            saved.reject();
            recordTransition(saved, PaymentStatus.INITIATED, PaymentStatus.REJECTED, reason);
            payments.saveAndFlush(saved);
        });
    }

    private static void ensureSuccessfulInquiry(BillerResponse inquiry) {
        if (inquiry.timedOut() || "UNAVAILABLE".equalsIgnoreCase(inquiry.status())) {
            throw new IllegalStateException(inquiry.message());
        }
        if ("METER_NOT_FOUND".equalsIgnoreCase(inquiry.status())
                || "NOT_FOUND".equalsIgnoreCase(inquiry.status())) {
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

    private static boolean isAccepted(BillerResponse response) {
        return !response.timedOut() && "ACCEPTED".equalsIgnoreCase(response.status());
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
                || txTemplate == null || objectMapper == null) {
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

    private record HeldPaymentContext(UUID paymentId, UUID holdId, String referenceCode) {
    }
}