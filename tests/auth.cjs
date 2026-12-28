const { JSDOM, VirtualConsole } = require("jsdom");
const fs = require("node:fs");
const path = require("node:path");
const assert = require("node:assert/strict");
const { createModuleLoader, nextTurn } = require("./helpers.cjs");
process.chdir(path.resolve(__dirname, ".."));

async function openPage(file, { hash = "", respond, token }) {
  const dom = new JSDOM(fs.readFileSync(file, "utf8"), {
    url: `https://cms.test/${file}${hash}`,
    runScripts: "outside-only",
    virtualConsole: new VirtualConsole(),
  });
  const w = dom.window;
  const requests = [];
  w.structuredClone = structuredClone;
  w.confirm = () => true;
  if (token) w.localStorage.setItem("cms_jwt", token);
  w.fetch = async (url, options = {}) => {
    const endpoint = new URL(url).pathname.replace(/^\/api/, "");
    const method = options.method || "GET";
    const body = options.body && JSON.parse(options.body);
    requests.push({ endpoint, method, body });
    const [status, payload] = respond(endpoint, method, body) || [200, []];
    return {
      status,
      ok: status < 300,
      json: async () => structuredClone(payload),
    };
  };
  const settle = async () => {
    for (let i = 0; i < 4; i++) await nextTurn();
  };
  const { loadModule } = createModuleLoader(dom);
  await loadModule(file === "login.html" ? "login.js" : "js/app.js");
  await settle();
  const el = (id) => w.document.getElementById(id);
  return {
    w,
    el,
    requests,
    settle,
    submit: async (id, values) => {
      for (const [field, value] of Object.entries(values))
        el(field).value = value;
      el(id).dispatchEvent(
        new w.Event("submit", { bubbles: true, cancelable: true }),
      );
      await settle();
    },
    view: () =>
      w.document.querySelector("[data-auth-view]:not([hidden])").dataset
        .authView,
  };
}

(async () => {
  let config = { googleClientId: "client-1", emailEnabled: true };
  let google = [403, { code: "PENDING_APPROVAL", message: "Waiting." }];
  const respond = (endpoint) => {
    if (endpoint === "/auth/config") return [200, config];
    if (endpoint === "/auth/google") return google;
    if (endpoint === "/auth/set-password")
      return [200, { status: "PENDING_APPROVAL" }];
    if (endpoint === "/auth/login")
      return [429, { code: "TOO_MANY_ATTEMPTS", message: "Please wait." }];
    return [204, null];
  };

  let page = await openPage("login.html", { respond });
  const show = (name) =>
    page.w.document.querySelector(`[data-show-view="${name}"]`).click();
  assert.equal(page.view(), "login");
  await page.submit("loginForm", { email: "a@b.test", password: "x" });
  assert.equal(page.el("loginError").textContent, "Please wait.");
  show("register");
  await page.submit("registerForm", { registerName: "", registerEmail: "bad" });
  assert.equal(page.requests.at(-1).endpoint, "/auth/login");
  await page.submit("registerForm", {
    registerName: " New Person ",
    registerEmail: "new@example.test",
  });
  assert.deepEqual(page.requests.at(-1).body, {
    name: "New Person",
    email: "new@example.test",
  });
  assert.equal(page.view(), "login");
  assert.match(page.el("authNotice").textContent, /Check new@example\.test/);
  show("forgot");
  await page.submit("forgotForm", { forgotEmail: "new@example.test" });
  assert.equal(page.requests.at(-1).endpoint, "/auth/forgot-password");
  console.log("PASS create account, forgot password, server messages");

  let callback, buttons = 0;
  page.w.google = {
    accounts: {
      id: {
        initialize: (options) => {
          assert.equal(options.client_id, "client-1");
          callback = options.callback;
        },
        renderButton: () => (buttons += 1),
      },
    },
  };
  assert.equal(page.el("googleSignIn").hidden, true);
  page.w.document.querySelector("script[src*='accounts.google.com']")
    .dispatchEvent(new page.w.Event("load"));
  assert.equal(page.el("googleSignIn").hidden, false);
  assert.equal(buttons, 1);
  await callback({ credential: "id-token" });
  assert.deepEqual(page.requests.at(-1).body, { credential: "id-token" });
  assert.equal(page.el("authNotice").textContent, "Waiting.");
  assert.equal(page.w.localStorage.getItem("cms_jwt"), null);
  google = [200, { token: "google-session" }];
  await callback({ credential: "id-token" });
  assert.equal(page.w.localStorage.getItem("cms_jwt"), "google-session");
  console.log("PASS Google button, pending approval, sign-in");

  config = { googleClientId: "", emailEnabled: false };
  page = await openPage("login.html", {
    respond,
    hash: "#set-password=secret-link",
  });
  assert.equal(page.view(), "set-password");
  assert.equal(page.w.location.hash, "");
  assert.equal(page.w.document.querySelector("[data-needs-email]").hidden, true);
  assert.equal(page.w.document.querySelector("script[src*='google']"), null);
  const before = page.requests.length;
  await page.submit("setPasswordForm", {
    newPassword: "short",
    confirmPassword: "short",
  });
  await page.submit("setPasswordForm", {
    newPassword: "long-enough-password",
    confirmPassword: "different-password",
  });
  assert.equal(page.requests.length, before);
  await page.submit("setPasswordForm", {
    newPassword: "long-enough-password",
    confirmPassword: "long-enough-password",
  });
  assert.deepEqual(page.requests.at(-1).body, {
    token: "secret-link",
    password: "long-enough-password",
  });
  assert.match(page.el("authNotice").textContent, /administrator/);
  console.log("PASS emailed link, password rules, unavailable options hidden");

  let signups = [
    { id: 7, name: "<b>New</b>", email: "new@example.test", google: true },
    { id: 8, name: "Other", email: "other@example.test", google: false },
  ];
  const account = (role) => (endpoint, method, body) => {
    if (endpoint === "/account")
      return [200, { name: "Ann", email: "ann@example.test", role }];
    if (endpoint === "/account/password")
      return body.currentPassword === "right"
        ? [200, { token: "fresh" }]
        : [400, { code: "WRONG_PASSWORD", message: "Not correct." }];
    if (endpoint === "/admin/signups") return [200, signups];
    if (endpoint.startsWith("/admin/signups/")) {
      const id = Number(endpoint.split("/")[3]);
      signups = signups.filter((signup) => signup.id !== id);
      return [204, null];
    }
  };
  page = await openPage("index.html", { respond: account("ADMIN"), token: "t" });
  assert.equal(page.el("signupPanel").hidden, false);
  assert.equal(page.el("signupList").children.length, 2);
  assert.equal(page.el("signupList").querySelector("b"), null);
  page.el("signupList").querySelector("[data-signup=approve]").click();
  await page.settle();
  assert.ok(
    page.requests.some(
      (r) => r.endpoint === "/admin/signups/7/approve" && r.method === "POST",
    ),
  );
  page.el("signupList").querySelector("[data-signup=decline]").click();
  await page.settle();
  assert.ok(
    page.requests.some(
      (r) => r.endpoint === "/admin/signups/8" && r.method === "DELETE",
    ),
  );
  assert.match(page.el("signupStatus").textContent, /No accounts/);
  const passwords = {
    accountNewPassword: "long-enough-password",
    accountConfirmPassword: "long-enough-password",
  };
  await page.submit("changePasswordForm", {
    accountCurrentPassword: "wrong",
    ...passwords,
  });
  assert.equal(
    page.el("changePasswordFormFeedback").textContent,
    "Not correct.",
  );
  assert.equal(page.w.localStorage.getItem("cms_jwt"), "t");
  await page.submit("changePasswordForm", {
    accountCurrentPassword: "right",
    ...passwords,
  });
  assert.equal(page.w.localStorage.getItem("cms_jwt"), "fresh");
  page.el("logoutBtn").click();
  assert.equal(page.w.localStorage.getItem("cms_jwt"), null);

  // An older API has no /account endpoint and answers 401.
  page = await openPage("index.html", {
    respond: (endpoint) => endpoint === "/account" && [401, null],
    token: "t",
  });
  assert.equal(page.w.localStorage.getItem("cms_jwt"), "t");
  assert.equal(page.el("dataSourceBadge").textContent, "Data: API");
  // A session that has really expired still signs out.
  page = await openPage("index.html", { respond: () => [401, null], token: "t" });
  assert.equal(page.w.localStorage.getItem("cms_jwt"), null);

  page = await openPage("index.html", { respond: account("MEMBER"), token: "t" });
  assert.equal(page.el("signupPanel").hidden, true);
  assert.ok(page.w.document.body.classList.contains("read-only"));
  assert.ok(!page.requests.some((r) => r.endpoint.startsWith("/admin")));
  page.el("dashboardRefreshBtn").click();
  await page.settle();
  const requested = page.requests.map((r) => r.endpoint);
  assert.equal(requested.filter((e) => e === "/dashboard/kpis").length, 2);
  for (const endpoint of ["/donations", "/funds", "/care/alerts", "/reports"])
    assert.ok(!requested.includes(endpoint), endpoint);
  assert.equal(page.el("dataSourceBadge").textContent, "Data: API");
  assert.match(page.el("dashboardStatus").textContent, /up to date/);
  for (const id of ["careAlerts", "recentDonations"])
    assert.ok(page.el(id).closest("[data-staff-only]"));
  console.log("PASS approvals, password change, sign out, read-only members without giving or care data");
})().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
