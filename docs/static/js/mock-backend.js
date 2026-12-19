/* PayLink Mock Backend for GitHub Pages (Static Demo Mode)
 * Intercepts fetch() calls so the entire PayLink UI runs without Spring Boot or PostgreSQL.
 * Persists all state in localStorage under "paylink_demo_db_v1".
 */
"use strict";

(function () {
  const DB_KEY = "paylink_demo_db_v1";

  const toPiasters = (egp) => Math.round(Number(egp) * 100);
  const toEgpStr = (piasters) => (piasters / 100).toFixed(2);
  const toEgpNum = (piasters) => Number((piasters / 100).toFixed(2));
  const uid = (prefix = "id") => `${prefix}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`;
  const nowIso = () => new Date().toISOString();

  function defaultDb() {
    const t = nowIso();
    return {
      users: [
        {
          id: "00000000-0000-0000-0000-000000000001",
          fullName: "Admin User",
          phoneNumber: "01000000000",
          email: "admin@paylink.eg",
          password: "password",
          role: "ADMIN",
          verificationLevel: "VERIFIED",
          status: "ACTIVE"
        },
        {
          id: "00000000-0000-0000-0000-000000000002",
          fullName: "Support Agent",
          phoneNumber: "01000000001",
          email: "support@paylink.eg",
          password: "password",
          role: "SUPPORT",
          verificationLevel: "VERIFIED",
          status: "ACTIVE"
        },
        {
          id: "00000000-0000-0000-0000-000000000003",
          fullName: "Sara Ahmed",
          phoneNumber: "01012345678",
          email: "sara@example.com",
          password: "password",
          role: "CUSTOMER",
          verificationLevel: "BASIC",
          status: "ACTIVE"
        },
        {
          id: "00000000-0000-0000-0000-000000000004",
          fullName: "Omar Agent",
          phoneNumber: "01022222222",
          email: "omar@example.com",
          password: "password",
          role: "AGENT",
          verificationLevel: "VERIFIED",
          status: "ACTIVE",
          agentCode: "AG-2026-001"
        }
      ],
      ledger: [
        {
          id: "led-init-1",
          userId: "00000000-0000-0000-0000-000000000003",
          type: "TOP_UP",
          balanceBucket: "AVAILABLE",
          direction: "CREDIT",
          amountPiasters: 500000,
          currency: "EGP",
          billerName: null,
          referenceCode: "TOP-INIT-001",
          createdAt: t
        },
        {
          id: "led-init-2",
          userId: "00000000-0000-0000-0000-000000000004",
          type: "TOP_UP",
          balanceBucket: "AVAILABLE",
          direction: "CREDIT",
          amountPiasters: 1000000,
          currency: "EGP",
          billerName: null,
          referenceCode: "TOP-INIT-002",
          createdAt: t
        }
      ],
      billers: [
        { id: "10000000-0000-0000-0000-000000000001", name: "ElectroCo", code: "ELECTROCO", active: true },
        { id: "10000000-0000-0000-0000-000000000002", name: "AquaCo", code: "AQUACO", active: true },
        { id: "10000000-0000-0000-0000-000000000003", name: "TopUpNet", code: "TOPUPNET", active: true }
      ],
      services: [
        {
          id: "20000000-0000-0000-0000-000000000001",
          billerId: "10000000-0000-0000-0000-000000000001",
          type: "ELECTRICITY",
          minAmount: "5.00",
          maxAmount: "10000.00",
          active: true,
          feeType: "FIXED",
          inputFields: [{ name: "meterNumber", type: "TEXT", required: true, validationPattern: "^EL-\\d{4}$" }]
        },
        {
          id: "20000000-0000-0000-0000-000000000002",
          billerId: "10000000-0000-0000-0000-000000000002",
          type: "WATER",
          minAmount: "5.00",
          maxAmount: "10000.00",
          active: true,
          feeType: "FIXED",
          inputFields: [{ name: "accountNumber", type: "TEXT", required: true, validationPattern: "^\\d{6}$" }]
        },
        {
          id: "20000000-0000-0000-0000-000000000003",
          billerId: "10000000-0000-0000-0000-000000000003",
          type: "MOBILE_TOPUP",
          minAmount: "5.00",
          maxAmount: "10000.00",
          active: true,
          feeType: "PERCENTAGE",
          inputFields: [{ name: "phone_number", type: "TEXT", required: true, validationPattern: "^01[0125]\\d{8}$" }]
        }
      ],
      config: [
        { key: "limit.daily.basic", value: "5000.00", description: "Daily payment limit for BASIC accounts (EGP)" },
        { key: "limit.daily.verified", value: "30000.00", description: "Daily payment limit for VERIFIED accounts (EGP)" },
        { key: "limit.single.min", value: "5.00", description: "Minimum single payment (EGP)" },
        { key: "limit.single.max", value: "10000.00", description: "Maximum single payment (EGP)" },
        { key: "fee.electricity.fixed", value: "2.50", description: "Fixed fee for electricity bills (EGP)" },
        { key: "fee.water.fixed", value: "2.50", description: "Fixed fee for water bills (EGP)" },
        { key: "fee.mobile.percentage", value: "1.5", description: "Percentage fee for mobile top-ups (%)" },
        { key: "fee.mobile.min", value: "1.00", description: "Minimum fee for mobile top-ups (EGP)" },
        { key: "fee.agent.commission_rate", value: "0.40", description: "Agent commission share of the service fee (0.40 = 40%)" },
        { key: "promo.enabled", value: "false", description: "Set to true to waive fees for promo.biller_code" },
        { key: "promo.biller_code", value: "ELECTROCO", description: "Biller code eligible for zero-fee promotion" }
      ],
      payments: [],
      idempotencyKeys: {},
      refundRequests: [],
      reconciliationReports: [],
      auditLog: []
    };
  }

  function loadDb() {
    try {
      const raw = localStorage.getItem(DB_KEY);
      if (raw) return JSON.parse(raw);
    } catch (_) {}
    const db = defaultDb();
    saveDb(db);
    return db;
  }

  function saveDb(db) {
    localStorage.setItem(DB_KEY, JSON.stringify(db));
  }

  function getConfig(db, key, fallback) {
    const item = db.config.find((c) => c.key === key);
    return item ? item.value : fallback;
  }

  function makeJwt(user) {
    const header = btoa(JSON.stringify({ alg: "HS256", typ: "JWT" })).replace(/=/g, "");
    const payload = btoa(JSON.stringify({
      sub: user.id,
      role: user.role,
      ver: user.verificationLevel,
      phone: user.phoneNumber
    })).replace(/=/g, "");
    return `${header}.${payload}.mock-sig`;
  }

  function getAuthUser(db, headers) {
    const auth = headers.get("Authorization") || "";
    if (!auth.startsWith("Bearer ")) return null;
    try {
      const part = auth.slice(7).split(".")[1];
      const decoded = JSON.parse(atob(part.replace(/-/g, "+").replace(/_/g, "/")));
      return db.users.find((u) => u.id === decoded.sub) || null;
    } catch (_) {
      return null;
    }
  }

  function getBalance(db, userId) {
    let avail = 0;
    let held = 0;
    for (const e of db.ledger) {
      if (e.userId !== userId) continue;
      const d = e.direction === "CREDIT" ? e.amountPiasters : -e.amountPiasters;
      if (e.balanceBucket === "AVAILABLE") avail += d;
      if (e.balanceBucket === "HELD") held += d;
    }
    return { availPiasters: avail, heldPiasters: held };
  }

  function addAudit(db, who, action, entityType, entityId, why) {
    db.auditLog.unshift({
      id: uid("aud"),
      who,
      action,
      entityType,
      entityId,
      why,
      occurredAt: nowIso()
    });
  }

  function calcFeePiasters(db, biller, service, amountPiasters) {
    if (getConfig(db, "promo.enabled", "false") === "true" &&
        getConfig(db, "promo.biller_code", "") === biller.code) {
      return 0;
    }
    if (service.type === "ELECTRICITY") {
      return toPiasters(getConfig(db, "fee.electricity.fixed", "2.50"));
    }
    if (service.type === "WATER") {
      return toPiasters(getConfig(db, "fee.water.fixed", "2.50"));
    }
    if (service.type === "MOBILE_TOPUP") {
      const pct = Number(getConfig(db, "fee.mobile.percentage", "1.5")) / 100;
      const minP = toPiasters(getConfig(db, "fee.mobile.min", "1.00"));
      return Math.max(Math.round(amountPiasters * pct), minP);
    }
    return amountPiasters <= 20000 ? 200 : 400;
  }

  function mockBillAmountPiasters(billerCode, inputFields) {
    if (billerCode === "ELECTROCO") {
      const map = {
        "EL-1001": 35000, "EL-1002": 18000, "EL-1003": 42050,
        "EL-1004": 9500, "EL-1005": 61000, "EL-1006": 27500, "EL-1007": 15000
      };
      return map[inputFields.meterNumber] || 35000;
    }
    if (billerCode === "AQUACO") {
      const map = { "200001": 12000, "200002": 21500, "200003": 8500 };
      return map[inputFields.accountNumber] || 12000;
    }
    return 10000;
  }

  function jsonResp(data, status = 200) {
    return new Response(JSON.stringify(data), {
      status,
      headers: { "Content-Type": "application/json" }
    });
  }

  const realFetch = window.fetch.bind(window);

  window.fetch = async function (input, init = {}) {
    const urlStr = typeof input === "string" ? input : input.url;
    const url = new URL(urlStr, window.location.origin);
    const path = url.pathname;
    const method = (init.method || "GET").toUpperCase();

    const isApi = path.startsWith("/auth/") || path.startsWith("/wallet/") || path.startsWith("/api/");
    if (!isApi) return realFetch(input, init);

    const db = loadDb();
    const headers = new Headers(init.headers || {});
    let body = {};
    if (init.body && typeof init.body === "string") {
      try { body = JSON.parse(init.body); } catch (_) {}
    }
    const user = getAuthUser(db, headers);

    // ==================== AUTH ====================
    if (path === "/auth/login" && method === "POST") {
      const found = db.users.find((u) => u.phoneNumber === body.phoneNumber && u.password === body.password);
      if (!found) return jsonResp({ error: "Invalid phone number or password." }, 401);
      if (found.status === "BLOCKED") return jsonResp({ error: "Account is blocked." }, 403);
      return jsonResp({ token: makeJwt(found) });
    }

    if (path === "/auth/register" && method === "POST") {
      if (db.users.some((u) => u.phoneNumber === body.phoneNumber)) {
        return jsonResp({ error: "Phone number already registered." }, 409);
      }
      const newUser = {
        id: uid("usr"),
        fullName: body.fullName || "Customer",
        phoneNumber: body.phoneNumber,
        email: body.email || "",
        password: body.password,
        role: "CUSTOMER",
        verificationLevel: "BASIC",
        status: "ACTIVE"
      };
      db.users.push(newUser);
      addAudit(db, newUser.phoneNumber, "REGISTER", "USER", newUser.id, "Customer registered");
      saveDb(db);
      return jsonResp({ id: newUser.id, role: newUser.role, verificationLevel: newUser.verificationLevel }, 201);
    }

    if (path === "/auth/register/agent" && method === "POST") {
      if (db.users.some((u) => u.phoneNumber === body.phoneNumber)) {
        return jsonResp({ error: "Phone number already registered." }, 409);
      }
      const newUser = {
        id: uid("agt"),
        fullName: body.fullName || "Agent",
        phoneNumber: body.phoneNumber,
        email: body.email || "",
        password: body.password,
        role: "AGENT",
        verificationLevel: "VERIFIED",
        status: "ACTIVE",
        agentCode: body.agentCode || "AG-DEMO"
      };
      db.users.push(newUser);
      addAudit(db, newUser.phoneNumber, "REGISTER_AGENT", "USER", newUser.id, "Agent registered");
      saveDb(db);
      return jsonResp({ id: newUser.id, role: newUser.role, verificationLevel: newUser.verificationLevel }, 201);
    }

    // Require auth for all other endpoints
    if (!user) return jsonResp({ error: "Unauthorized" }, 401);

    // ==================== WALLET ====================
    if (path === "/wallet/balance" && method === "GET") {
      const bal = getBalance(db, user.id);
      return jsonResp({
        available: toEgpStr(bal.availPiasters),
        held: toEgpStr(bal.heldPiasters),
        currency: "EGP"
      });
    }

    if (path === "/wallet/transactions" && method === "GET") {
      const rows = db.ledger
        .filter((e) => e.userId === user.id)
        .slice()
        .reverse()
        .map((e) => ({
          createdAt: e.createdAt,
          type: e.type,
          balanceBucket: e.balanceBucket,
          direction: e.direction,
          amount: toEgpStr(e.amountPiasters),
          currency: e.currency,
          billerName: e.billerName,
          referenceCode: e.referenceCode
        }));
      return jsonResp(rows);
    }

    if (path === "/wallet/topup" && method === "POST") {
      const amtP = toPiasters(body.amount);
      if (!amtP || amtP <= 0) return jsonResp({ error: "Top-up amount must be positive." }, 400);
      const ref = uid("TOP").toUpperCase();
      db.ledger.push({
        id: uid("led"),
        userId: user.id,
        type: "TOP_UP",
        balanceBucket: "AVAILABLE",
        direction: "CREDIT",
        amountPiasters: amtP,
        currency: "EGP",
        billerName: null,
        referenceCode: ref,
        createdAt: nowIso()
      });
      addAudit(db, user.phoneNumber, "TOP_UP", "WALLET", user.id, `Top-up ${toEgpStr(amtP)} EGP`);
      saveDb(db);
      const bal = getBalance(db, user.id);
      return jsonResp({ reference: ref, available: toEgpStr(bal.availPiasters) }, 201);
    }

    // ==================== BILLER CATALOG ====================
    if (path === "/api/billers" && method === "GET") {
      return jsonResp(db.billers.filter((b) => b.active));
    }

    const svcMatch = path.match(/^\/api\/billers\/([^/]+)\/services$/);
    if (svcMatch && method === "GET") {
      const billerId = svcMatch[1];
      return jsonResp(db.services.filter((s) => s.billerId === billerId));
    }

    // ==================== PAYMENTS ====================
    if (path === "/api/payments/inquire" && method === "POST") {
      const service = db.services.find((s) => s.id === body.serviceId);
      if (!service) return jsonResp({ error: "Service not found." }, 404);
      const biller = db.billers.find((b) => b.id === service.billerId);
      if (!biller || !biller.active || !service.active) {
        return jsonResp({ error: "Biller or service is currently disabled." }, 422);
      }
      const inputs = body.inputFields || {};
      const amountP = body.amount ? toPiasters(body.amount) : mockBillAmountPiasters(biller.code, inputs);
      if (!amountP || amountP <= 0) return jsonResp({ error: "Invalid amount." }, 400);
      const feeP = calcFeePiasters(db, biller, service, amountP);
      return jsonResp({
        amount: toEgpStr(amountP),
        fee: toEgpStr(feeP),
        total: toEgpStr(amountP + feeP),
        currency: "EGP",
        billerStatus: "BILL_FOUND",
        message: biller.code === "TOPUPNET" ? "Ready for async top-up." : "Bill retrieved from mock biller."
      });
    }

    if (path === "/api/payments" && method === "POST") {
      const idemKey = headers.get("Idempotency-Key");
      const fingerprint = JSON.stringify({ u: user.id, s: body.serviceId, a: body.amount, i: body.inputFields });
      if (idemKey && db.idempotencyKeys[idemKey]) {
        if (db.idempotencyKeys[idemKey].fingerprint !== fingerprint) {
          return jsonResp({ error: "Idempotency key conflict: parameters differ." }, 409);
        }
        return jsonResp(db.idempotencyKeys[idemKey].response, 200);
      }

      const service = db.services.find((s) => s.id === body.serviceId);
      const biller = service ? db.billers.find((b) => b.id === service.billerId) : null;
      if (!service || !biller || !biller.active || !service.active) {
        return jsonResp({ error: "Service unavailable." }, 422);
      }

      const amountP = toPiasters(body.amount);
      const feeP = calcFeePiasters(db, biller, service, amountP);
      const totalP = amountP + feeP;
      const paymentId = uid("pmt");
      const refCode = ("PAY-" + Math.random().toString(36).slice(2, 8)).toUpperCase();
      const bal = getBalance(db, user.id);

      const minP = toPiasters(getConfig(db, "limit.single.min", "5.00"));
      const maxP = toPiasters(getConfig(db, "limit.single.max", "10000.00"));
      const dailyP = toPiasters(user.verificationLevel === "VERIFIED"
        ? getConfig(db, "limit.daily.verified", "30000.00")
        : getConfig(db, "limit.daily.basic", "5000.00"));

      let rejectReason = null;
      if (user.status === "BLOCKED") rejectReason = "Account is blocked.";
      else if (amountP < minP || amountP > maxP) rejectReason = `Amount must be between ${toEgpStr(minP)} and ${toEgpStr(maxP)} EGP.`;
      else if (totalP > dailyP) rejectReason = `Exceeds daily limit of ${toEgpStr(dailyP)} EGP.`;
      else if (bal.availPiasters < totalP) rejectReason = "Insufficient available wallet balance.";

      const commissionP = (user.role === "AGENT")
        ? Math.round(feeP * Number(getConfig(db, "fee.agent.commission_rate", "0.40")))
        : 0;

      const payment = {
        paymentId,
        referenceCode: refCode,
        customerId: user.id,
        agentId: user.role === "AGENT" ? user.id : null,
        billerId: biller.id,
        billerCode: biller.code,
        billerName: biller.name,
        serviceId: service.id,
        serviceType: service.type,
        amountPiasters: amountP,
        feePiasters: feeP,
        totalPiasters: totalP,
        commissionPiasters: commissionP,
        amount: toEgpStr(amountP),
        feeAmount: toEgpStr(feeP),
        totalAmount: toEgpStr(totalP),
        total: toEgpStr(totalP),
        commissionAmount: toEgpStr(commissionP),
        currency: "EGP",
        state: "INITIATED",
        status: "INITIATED",
        createdAt: nowIso(),
        history: [{
          occurredAt: nowIso(),
          type: "STATE_TRANSITION",
          statusTransition: { fromState: null, toState: "INITIATED", reason: "Payment created" }
        }]
      };

      if (rejectReason) {
        payment.state = "REJECTED";
        payment.status = "REJECTED";
        payment.message = rejectReason;
        payment.history.push({
          occurredAt: nowIso(),
          type: "STATE_TRANSITION",
          statusTransition: { fromState: "INITIATED", toState: "REJECTED", reason: rejectReason }
        });
        db.payments.unshift(payment);
        addAudit(db, user.phoneNumber, "PAYMENT_REJECTED", "PAYMENT", refCode, rejectReason);
        saveDb(db);
        return jsonResp(payment, 201);
      }

      // Hold funds
      db.ledger.push(
        { id: uid("led"), userId: user.id, type: "HOLD_PLACED", balanceBucket: "AVAILABLE", direction: "DEBIT", amountPiasters: totalP, currency: "EGP", billerName: biller.name, referenceCode: refCode, createdAt: nowIso() },
        { id: uid("led"), userId: user.id, type: "HOLD_PLACED", balanceBucket: "HELD", direction: "CREDIT", amountPiasters: totalP, currency: "EGP", billerName: biller.name, referenceCode: refCode, createdAt: nowIso() }
      );
      payment.history.push(
        { occurredAt: nowIso(), type: "STATE_TRANSITION", statusTransition: { fromState: "INITIATED", toState: "FUNDS_HELD", reason: "Funds held" } },
        { occurredAt: nowIso(), type: "LEDGER", ledgerMovement: { entryType: "HOLD_PLACED", direction: "CREDIT", amount: toEgpStr(totalP), currency: "EGP", balanceBucket: "HELD" } }
      );

      // Complete payment (for demo, all billers confirm synchronously or immediately after hold)
      db.ledger.push(
        { id: uid("led"), userId: user.id, type: "HOLD_CONVERTED", balanceBucket: "HELD", direction: "DEBIT", amountPiasters: totalP, currency: "EGP", billerName: biller.name, referenceCode: refCode, createdAt: nowIso() }
      );
      if (commissionP > 0) {
        db.ledger.push(
          { id: uid("led"), userId: user.id, type: "COMMISSION", balanceBucket: "AVAILABLE", direction: "CREDIT", amountPiasters: commissionP, currency: "EGP", billerName: biller.name, referenceCode: refCode, createdAt: nowIso() }
        );
      }
      payment.state = "COMPLETED";
      payment.status = "COMPLETED";
      payment.message = biller.code === "TOPUPNET"
        ? "TopUpNet accepted and simulated callback completed."
        : "Biller confirmed payment.";
      payment.history.push(
        { occurredAt: nowIso(), type: "STATE_TRANSITION", statusTransition: { fromState: "FUNDS_HELD", toState: "SENT_TO_BILLER", reason: "Sent to " + biller.code } },
        { occurredAt: nowIso(), type: "STATE_TRANSITION", statusTransition: { fromState: "SENT_TO_BILLER", toState: "COMPLETED", reason: "Biller confirmed" } },
        { occurredAt: nowIso(), type: "NOTIFICATION", notificationOutcome: { channel: "SMS", status: "DELIVERED", retryCount: 0 } }
      );

      db.payments.unshift(payment);
      addAudit(db, user.phoneNumber, "PAYMENT_COMPLETED", "PAYMENT", refCode, `${biller.code} ${toEgpStr(totalP)} EGP`);
      if (idemKey) {
        db.idempotencyKeys[idemKey] = { fingerprint, response: payment };
      }
      saveDb(db);
      return jsonResp(payment, 201);
    }

    // Refund requests (customer)
    const refReqMatch = path.match(/^\/api\/payments\/([^/]+)\/refund-requests$/);
    if (refReqMatch) {
      const paymentId = refReqMatch[1];
      if (method === "GET") {
        return jsonResp(db.refundRequests.filter((r) => r.paymentId === paymentId));
      }
      if (method === "POST") {
        const payment = db.payments.find((p) => p.paymentId === paymentId);
        if (!payment) return jsonResp({ error: "Payment not found." }, 404);
        const req = {
          id: uid("ref"),
          paymentId: payment.paymentId,
          referenceCode: payment.referenceCode,
          reason: body.reason || "Customer requested refund",
          status: "PENDING",
          requestedAt: nowIso()
        };
        db.refundRequests.unshift(req);
        addAudit(db, user.phoneNumber, "REFUND_REQUESTED", "PAYMENT", payment.referenceCode, req.reason);
        saveDb(db);
        return jsonResp(req, 201);
      }
    }

    // ==================== ADMIN ====================
    if (path === "/api/admin/reports/daily" && method === "GET") {
      const byBiller = {};
      for (const p of db.payments) {
        if (!byBiller[p.billerCode]) {
          byBiller[p.billerCode] = { billerName: p.billerName, paymentCount: 0, fees: 0, comms: 0, failedCount: 0 };
        }
        const row = byBiller[p.billerCode];
        row.paymentCount += 1;
        if (p.status === "COMPLETED") {
          row.fees += p.feePiasters;
          row.comms += p.commissionPiasters;
        }
        if (p.status === "FAILED" || p.status === "REJECTED") {
          row.failedCount += 1;
        }
      }
      return jsonResp({
        rows: Object.values(byBiller).map((r) => ({
          billerName: r.billerName,
          paymentCount: r.paymentCount,
          feesEarned: toEgpStr(r.fees),
          commissionsPaid: toEgpStr(r.comms),
          failedCount: r.failedCount
        }))
      });
    }

    const adminPhoneMatch = path.match(/^\/api\/admin\/users\/by-phone\/([^/]+)$/);
    if (adminPhoneMatch && method === "GET") {
      const phone = decodeURIComponent(adminPhoneMatch[1]);
      const target = db.users.find((u) => u.phoneNumber === phone);
      if (!target) return jsonResp({ error: "Account not found." }, 404);
      return jsonResp({
        userId: target.id,
        fullName: target.fullName,
        phoneNumber: target.phoneNumber,
        role: target.role,
        status: target.status,
        verificationLevel: target.verificationLevel
      });
    }

    const adminVerifyMatch = path.match(/^\/api\/admin\/users\/([^/]+)\/verify$/);
    if (adminVerifyMatch && method === "POST") {
      const target = db.users.find((u) => u.id === adminVerifyMatch[1]);
      if (!target) return jsonResp({ error: "Account not found." }, 404);
      target.verificationLevel = "VERIFIED";
      addAudit(db, user.phoneNumber, "VERIFY_USER", "USER", target.id, "Upgraded to VERIFIED");
      saveDb(db);
      return jsonResp({ userId: target.id, verificationLevel: target.verificationLevel });
    }

    if (path === "/api/admin/config" && method === "GET") {
      return jsonResp(db.config);
    }

    if (path.startsWith("/api/admin/config/") && method === "PUT") {
      const key = decodeURIComponent(path.replace("/api/admin/config/", ""));
      const item = db.config.find((c) => c.key === key);
      if (!item) return jsonResp({ error: "Config key not found." }, 404);
      item.value = String(body.value);
      addAudit(db, user.phoneNumber, "CONFIG_UPDATE", "CONFIG", key, `Set to ${item.value}`);
      saveDb(db);
      return jsonResp(item);
    }

    if (path === "/api/admin/billers" && method === "GET") {
      return jsonResp(db.billers);
    }

    if (path === "/api/admin/billers" && method === "POST") {
      const newBiller = {
        id: uid("bil"),
        name: body.name,
        code: (body.code || "").toUpperCase(),
        active: true
      };
      db.billers.push(newBiller);
      addAudit(db, user.phoneNumber, "ADD_BILLER", "BILLER", newBiller.code, `Added ${newBiller.name}`);
      saveDb(db);
      return jsonResp(newBiller, 201);
    }

    const billerToggleMatch = path.match(/^\/api\/admin\/billers\/([^/]+)\/(enable|disable)$/);
    if (billerToggleMatch && method === "PATCH") {
      const b = db.billers.find((x) => x.id === billerToggleMatch[1]);
      if (!b) return jsonResp({ error: "Biller not found." }, 404);
      b.active = billerToggleMatch[2] === "enable";
      addAudit(db, user.phoneNumber, b.active ? "ENABLE_BILLER" : "DISABLE_BILLER", "BILLER", b.code, "Admin toggled status");
      saveDb(db);
      return jsonResp(b);
    }

    const addSvcMatch = path.match(/^\/api\/admin\/billers\/([^/]+)\/services$/);
    if (addSvcMatch && method === "POST") {
      const s = {
        id: uid("svc"),
        billerId: addSvcMatch[1],
        type: (body.type || "OTHER").toUpperCase(),
        minAmount: body.minAmount || "5.00",
        maxAmount: body.maxAmount || "10000.00",
        active: true,
        inputFields: []
      };
      db.services.push(s);
      saveDb(db);
      return jsonResp(s, 201);
    }

    const svcToggleMatch = path.match(/^\/api\/admin\/services\/([^/]+)\/(enable|disable)$/);
    if (svcToggleMatch && method === "PATCH") {
      const s = db.services.find((x) => x.id === svcToggleMatch[1]);
      if (!s) return jsonResp({ error: "Service not found." }, 404);
      s.active = svcToggleMatch[2] === "enable";
      saveDb(db);
      return jsonResp(s);
    }

    const svcFieldsMatch = path.match(/^\/api\/admin\/services\/([^/]+)\/input-fields$/);
    if (svcFieldsMatch && method === "PUT") {
      const s = db.services.find((x) => x.id === svcFieldsMatch[1]);
      if (!s) return jsonResp({ error: "Service not found." }, 404);
      s.inputFields = Array.isArray(body) ? body : [];
      saveDb(db);
      return jsonResp(s);
    }

    // Reconciliation
    if (path === "/api/admin/reconciliation" && method === "POST") {
      const report = {
        id: uid("rec"),
        discrepancyCount: 0,
        paylinkCount: db.payments.length,
        settlementCount: 0,
        parseErrors: [],
        discrepancies: []
      };
      if (init.body instanceof FormData) {
        const file = init.body.get("file");
        const billerId = init.body.get("billerId");
        const paylinkPmts = db.payments.filter((p) => !billerId || p.billerId === billerId);
        report.paylinkCount = paylinkPmts.length;
        if (file) {
          const text = await file.text();
          const lines = text.split(/\r?\n/).map((l) => l.trim()).filter((l) => l && !l.toLowerCase().startsWith("reference"));
          report.settlementCount = lines.length;
          for (const line of lines) {
            const [ref, amt, st] = line.split(",").map((s) => (s || "").trim());
            const p = paylinkPmts.find((x) => x.referenceCode === ref);
            if (!p) {
              report.discrepancies.push({ kind: "MISSING_IN_PAYLINK", referenceCode: ref, paylinkValue: null, settlementValue: `${amt} ${st}`, details: "Present in settlement CSV but not in PayLink." });
            } else if (p.status !== "COMPLETED" && st.toUpperCase() === "CONFIRMED") {
              report.discrepancies.push({ kind: "STATUS_MISMATCH", referenceCode: ref, paylinkValue: p.status, settlementValue: st, details: "Biller confirmed payment that PayLink did not complete." });
            }
          }
          report.discrepancyCount = report.discrepancies.length;
        }
      }
      db.reconciliationReports.unshift(report);
      saveDb(db);
      return jsonResp(report, 201);
    }

    const getReconMatch = path.match(/^\/api\/admin\/reconciliation\/([^/]+)$/);
    if (getReconMatch && method === "GET") {
      const r = db.reconciliationReports.find((x) => x.id === decodeURIComponent(getReconMatch[1]));
      if (!r) return jsonResp({ error: "Report not found." }, 404);
      return jsonResp(r);
    }

    // ==================== SUPPORT ====================
    const supPayMatch = path.match(/^\/api\/support\/payments\/([^/]+)$/);
    if (supPayMatch && method === "GET") {
      const ref = decodeURIComponent(supPayMatch[1]);
      const p = db.payments.find((x) => x.referenceCode === ref || x.paymentId === ref);
      if (!p) return jsonResp({ error: "Payment not found." }, 404);
      return jsonResp({ payment: p, history: p.history || [] });
    }

    const supAccPhoneMatch = path.match(/^\/api\/support\/accounts\/by-phone\/([^/]+)$/);
    if (supAccPhoneMatch && method === "GET") {
      const phone = decodeURIComponent(supAccPhoneMatch[1]);
      const target = db.users.find((u) => u.phoneNumber === phone);
      if (!target) return jsonResp({ error: "Account not found." }, 404);
      return jsonResp({
        accountId: target.id,
        fullName: target.fullName,
        phoneNumber: target.phoneNumber,
        role: target.role,
        accountStatus: target.status
      });
    }

    const supBlockMatch = path.match(/^\/api\/support\/accounts\/([^/]+)\/(block|unblock)$/);
    if (supBlockMatch && method === "POST") {
      const target = db.users.find((u) => u.id === supBlockMatch[1]);
      if (!target) return jsonResp({ error: "Account not found." }, 404);
      target.status = supBlockMatch[2] === "block" ? "BLOCKED" : "ACTIVE";
      addAudit(db, user.phoneNumber, supBlockMatch[2].toUpperCase(), "USER", target.id, body.reason || "Support action");
      saveDb(db);
      return jsonResp({ accountId: target.id, status: target.status });
    }

    if (path === "/api/support/refund-requests" && method === "GET") {
      const st = url.searchParams.get("status");
      const list = st ? db.refundRequests.filter((r) => r.status === st) : db.refundRequests;
      return jsonResp(list);
    }

    const supRefundActMatch = path.match(/^\/api\/support\/refund-requests\/([^/]+)\/(approve|reject)$/);
    if (supRefundActMatch && method === "POST") {
      const req = db.refundRequests.find((r) => r.id === supRefundActMatch[1]);
      if (!req) return jsonResp({ error: "Refund request not found." }, 404);
      const act = supRefundActMatch[2];
      req.status = act === "approve" ? "APPROVED" : "REJECTED";
      if (act === "approve") {
        const p = db.payments.find((x) => x.paymentId === req.paymentId);
        if (p && p.status === "COMPLETED") {
          p.status = "REFUNDED";
          p.state = "REFUNDED";
          db.ledger.push({
            id: uid("led"),
            userId: p.customerId,
            type: "REFUND",
            balanceBucket: "AVAILABLE",
            direction: "CREDIT",
            amountPiasters: p.totalPiasters,
            currency: "EGP",
            billerName: p.billerName,
            referenceCode: p.referenceCode,
            createdAt: nowIso()
          });
          p.history.push({
            occurredAt: nowIso(),
            type: "STATE_TRANSITION",
            statusTransition: { fromState: "COMPLETED", toState: "REFUNDED", reason: "Refund approved by support" }
          });
        }
      }
      addAudit(db, user.phoneNumber, `REFUND_${req.status}`, "REFUND_REQUEST", req.id, body.note || "");
      saveDb(db);
      return jsonResp(req);
    }

    return jsonResp({ error: `Mock endpoint not found: ${method} ${path}` }, 404);
  };

  window.PayLinkMock = {
    reset() {
      localStorage.removeItem(DB_KEY);
      window.location.reload();
    }
  };
})();
