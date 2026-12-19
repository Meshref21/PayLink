/* Shared helpers for the PayLink admin pages. Requires common.js. */
"use strict";

const PayAdmin = {
  pages: [
    ["admin-report", "Daily report"],
    ["admin-verify", "Verify users"],
    ["admin-config", "Configuration"],
    ["admin-billers", "Biller catalog"],
    ["admin-reconciliation", "Reconciliation"]
  ],

  /** Hides the console and shows the access notice when the role is not ADMIN;
      shows the console when it is. Returns whether admin APIs may be used. */
  guard() {
    const allowed = PayLinkUI.role() === "ADMIN";
    const notice = document.getElementById("accessNotice");
    const text = document.getElementById("accessText");
    const consoleEl = document.getElementById("console");
    if (!allowed) {
      if (text) {
        text.textContent = PayLinkUI.token
          ? "This console requires the ADMIN role. Sign in with the seeded admin "
            + "account (phone 01000000000) to manage PayLink."
          : "Sign in with an admin account (seeded: phone 01000000000) to manage PayLink.";
      }
      if (notice) notice.classList.remove("hidden");
      if (consoleEl) consoleEl.classList.add("hidden");
    } else if (consoleEl) {
      consoleEl.classList.remove("hidden");
    }
    return allowed;
  },

  /** Renders the admin tab bar with the given page marked active. */
  subnav(active) {
    const el = document.getElementById("subnav");
    if (!el) return;
    el.innerHTML = this.pages.map(([page, label]) =>
        '<a href="' + page + '.html"' +
        (page === active ? ' class="active"' : "") + ">" + label + "</a>").join("");
  }
};
