/* Shared engine for the per-biller payment pages.
   Each page calls initBillerPage({ serviceId, nav, fields, amountMode, asyncHint })
   where fields = [{ name, label, placeholder }], amountMode = "required" | "hidden".
   "required"  : the user chooses the amount (mobile top-up) — sent with the inquiry.
   "hidden"    : the biller states the amount (bills) — omitted, amountDue is used. */
"use strict";

function initBillerPage(config) {
  PayLinkUI.requireAuth();
  PayLinkUI.header(config.nav);

  const panel = document.getElementById("paymentPanel");
  let currentInquiry = null;

  const fieldsHtml = (config.fields || []).map(field =>
      '<div><label>' + field.label + '</label>' +
      '<input id="field-' + field.name + '" placeholder="' + (field.placeholder || "") + '">' +
      '</div>').join("");

  const amountHtml = config.amountMode === "required"
      ? '<div class="row" style="margin-top:12px; align-items:end;">' +
        '<div style="flex:2"><label>Amount (EGP) *</label>' +
        '<input id="billerAmount" placeholder="5.00 – 10,000.00"></div></div>'
      : "";

  panel.innerHTML =
      '<div class="row">' + fieldsHtml + "</div>" + amountHtml +
      '<button class="primary" id="inquireButton">Check ' +
      (config.amountMode === "required" ? "top-up eligibility" : "bill") + "</button>" +
      '<div id="breakdown" class="hidden" style="margin-top:10px"></div>' +
      '<button id="payButton" class="primary hidden">Confirm &amp; pay</button>' +
      '<div id="billerMsg" class="msg"></div>' +
      (config.asyncHint
          ? '<p class="hint">' + config.asyncHint + "</p>" : "");

  const amountInput = document.getElementById("billerAmount");

  function fieldValue(name) {
    const input = document.getElementById("field-" + name);
    return input ? input.value.trim() : "";
  }
  function collectInputs() {
    const values = {};
    (config.fields || []).forEach(field => {
      const value = fieldValue(field.name);
      if (value !== "") values[field.name] = value;
    });
    return values;
  }

  document.getElementById("inquireButton").addEventListener("click", async () => {
    try {
      for (const field of config.fields || []) {
        if (fieldValue(field.name) === "") {
          PayLinkUI.msg("billerMsg", field.label + " is required", true);
          return;
        }
      }
      let amount = null;
      if (config.amountMode === "required") {
        amount = amountInput.value.trim();
        if (amount === "") {
          PayLinkUI.msg("billerMsg", "Amount is required for this service", true);
          return;
        }
      }
      currentInquiry = await PayLinkUI.api("/api/payments/inquire", {
        method: "POST", body: JSON.stringify({
          serviceId: config.serviceId, amount: amount,
          inputFields: collectInputs() }) });

      const currency = currentInquiry.currency || "EGP";
      document.getElementById("breakdown").innerHTML =
          "<div><span>Amount</span><span>" + currentInquiry.amount + " " + currency +
          "</span></div>" +
          "<div><span>Service fee</span><span>" + currentInquiry.fee + " " + currency +
          "</span></div>" +
          '<div class="total"><span>Total</span><span>' + currentInquiry.total + " " +
          currency + "</span></div>" +
          "<div><span>Biller status</span><span>" + currentInquiry.billerStatus +
          "</span></div>" +
          (currentInquiry.message
              ? '<div class="hint">' + currentInquiry.message + "</div>" : "");
      document.getElementById("breakdown").classList.remove("hidden");
      document.getElementById("payButton").classList.remove("hidden");
      PayLinkUI.msg("billerMsg", "");
    } catch (e) { PayLinkUI.msg("billerMsg", e.message, true); }
  });

  document.getElementById("payButton").addEventListener("click", async () => {
    if (!currentInquiry) return;
    try {
      const body = await PayLinkUI.api("/api/payments", {
        method: "POST",
        headers: PayLinkUI.headers({ "Idempotency-Key": crypto.randomUUID() }),
        body: JSON.stringify({
          serviceId: config.serviceId, amount: currentInquiry.amount,
          inputFields: collectInputs() }) });

      const badgeClass =
          (body.state === "COMPLETED" || body.state === "REFUNDED") ? "badge badge-ok"
          : (body.state === "FAILED" || body.state === "REJECTED") ? "badge badge-err"
          : "badge badge-warn";
      const stateBadge = '<span class="' + badgeClass + '">' + body.state + "</span>";
      const inProgress = ["INITIATED", "FUNDS_HELD", "SENT_TO_BILLER"]
          .indexOf(body.state) >= 0;
      document.getElementById("resultPanel").innerHTML =
          "<h2>Result</h2>" + stateBadge +
          " Reference " + body.referenceCode + " — total " + body.total + " " +
          (body.currency || "EGP") +
          (body.message ? "<br>" + body.message : "") +
          (inProgress && config.asyncHint
              ? '<p class="hint">' + config.asyncHint + "</p>" : "") +
          (body.state === "COMPLETED"
              ? '<div style="margin-top:14px"><label>Request a refund</label>' +
                '<input id="refundReason" placeholder="Why do you need a refund?">' +
                '<button class="primary" id="refundButton" style="margin-top:8px">' +
                "Request refund</button><div id=\"refundMsg\" class=\"msg\"></div></div>"
              : "") +
          '<br><button class="primary" id="againButton">Make another payment</button>';
      document.getElementById("resultPanel").classList.remove("hidden");
      panel.classList.add("hidden");
      document.getElementById("againButton").addEventListener("click", () => {
        document.getElementById("resultPanel").classList.add("hidden");
        panel.classList.remove("hidden");
        currentInquiry = null;
      });

      // FR-27: the customer asks, support decides — the payment stays COMPLETED
      // until approval.
      const refundButton = document.getElementById("refundButton");
      if (refundButton && body.paymentId) {
        refundButton.addEventListener("click", async () => {
          const reason = document.getElementById("refundReason").value.trim();
          if (reason === "") {
            PayLinkUI.msg("refundMsg", "A reason is required.", true);
            return;
          }
          try {
            await PayLinkUI.busy(refundButton, (async () => {
              await PayLinkUI.api("/api/payments/" + body.paymentId + "/refund-requests",
                  { method: "POST", body: JSON.stringify({ reason: reason }) });
              const requests = await PayLinkUI.api(
                  "/api/payments/" + body.paymentId + "/refund-requests");
              const latest = requests.length > 0 ? requests[0] : null;
              PayLinkUI.msg("refundMsg",
                  "Refund request " + (latest ? latest.status : "PENDING")
                  + " — a support employee will review it. The payment stays "
                  + "COMPLETED until approval.");
            })());
          } catch (e) {
            PayLinkUI.msg("refundMsg", "Refund request failed: " + e.message, true);
          }
        });
      }
    } catch (e) { PayLinkUI.msg("billerMsg", e.message, true); }
  });
}
