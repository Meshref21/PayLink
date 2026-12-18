/* Shared helpers for the PayLink demo UI. Loaded on every page. */
"use strict";

const PayLinkUI = {
  get token() { return sessionStorage.getItem("paylink.token"); },
  set token(value) { sessionStorage.setItem("paylink.token", value); },
  clear() { sessionStorage.removeItem("paylink.token"); },

  /** One-shot message shown on the landing page after a redirect. */
  setNotice(text) { sessionStorage.setItem("paylink.notice", text); },
  takeNotice() {
    const notice = sessionStorage.getItem("paylink.notice");
    sessionStorage.removeItem("paylink.notice");
    return notice;
  },

  /** Decoded JWT payload: sub (user id), role, ver. */
  payload() {
    if (!this.token) return {};
    try {
      const part = this.token.split(".")[1];
      return JSON.parse(atob(part.replace(/-/g, "+").replace(/_/g, "/")));
    } catch (e) { return {}; }
  },
  role() { return this.payload().role || null; },
  isStaff() {
    const role = this.role();
    return role === "ADMIN" || role === "SUPPORT";
  },

  /** Redirects to the landing page when there is no session. Call on page load. */
  requireAuth() {
    if (!this.token) window.location.replace("index.html");
  },

  headers(extra) {
    const h = { "Content-Type": "application/json" };
    if (this.token) h["Authorization"] = "Bearer " + this.token;
    return Object.assign(h, extra || {});
  },

  /** Fetch wrapper: JSON in/out, throws an Error with the server's message.
      A 401 on an authenticated page means the session ended — redirect with a
      notice. A 401 from the auth endpoints themselves is just wrong credentials:
      let that error reach the form. */
  async api(path, options) {
    const res = await fetch(path, Object.assign({ headers: this.headers() }, options || {}));
    let body = null;
    try { body = await res.json(); } catch (e) { /* empty body */ }
    if (!res.ok) {
      const isAuthCall = path.startsWith("/auth/");
      if (res.status === 401 && !isAuthCall) {
        this.clear();
        this.setNotice("Your session ended — log in again to continue.");
        window.location.replace("index.html");
        throw new Error("Your session ended — log in again.");
      }
      const message = body && (body.error || body.message)
        ? (body.error || body.message) : (res.status + " " + res.statusText);
      throw new Error(message);
    }
    return body;
  },

  /** Disables a button while a promise runs, so double clicks can't stack calls. */
  busy(button, work) {
    if (button) button.disabled = true;
    return Promise.resolve(work).finally(() => {
      if (button) button.disabled = false;
    });
  },

  msg(id, text, isErr) {
    const el = document.getElementById(id);
    el.textContent = text;
    el.className = "msg " + (isErr ? "err" : "ok");
  },

  fmt(when) { return (when || "").replace("T", " ").slice(0, 19); },

  /** Wires the shared header: role-filtered nav links, identity, logout. */
  header(activePage) {
    const role = this.payload().role || null;
    document.querySelectorAll("[data-nav]").forEach(link => {
      const page = link.dataset.nav;
      if (page === activePage) link.classList.add("active");
      link.href = page === "home" ? "index.html" : page + ".html";
      // Role filtering: links with data-roles show only for those roles.
      const roles = (link.dataset.roles || "").split(" ").filter(r => r !== "");
      if (roles.length > 0 && (role === null || !roles.includes(role))) {
        link.classList.add("hidden");
      } else {
        link.classList.remove("hidden");
      }
    });
    const logoutButton = document.getElementById("logoutButton");
    if (logoutButton) {
      logoutButton.addEventListener("click", () => {
        this.clear();
        window.location.replace("index.html");
      });
    }
    const whoami = document.getElementById("whoami");
    const payload = this.payload();
    const level = payload.ver ? " · " + payload.ver.toLowerCase() : "";
    if (whoami && payload.role) {
      whoami.textContent = payload.role.toLowerCase() + level;
    }
  }
};
