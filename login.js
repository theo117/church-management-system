import { saveToken } from "./js/auth.js";
import { authRequest, requestLogin } from "./js/api.js";
import {
  enhanceForm,
  validateForm,
  validateNewPassword,
} from "./js/forms.js";
import {
  setFormBusy,
  setFormFeedback,
  getRequestErrorMessage,
} from "./js/feedback.js";

const LINK_PREFIX = "#set-password=";
const byId = (id) => document.getElementById(id);
const notice = byId("authNotice");
const googleSignIn = byId("googleSignIn");
let googleClientId = "";
let linkToken = "";

function showView(name, message = "") {
  document.querySelectorAll("[data-auth-view]").forEach((view) => {
    view.hidden = view.dataset.authView !== name;
  });
  googleSignIn.hidden =
    !googleClientId || !["login", "register"].includes(name);
  byId("loginError").textContent = "";
  notice.textContent = message;
  notice.hidden = !message;
  document.querySelector(`[data-auth-view="${name}"] h2`).focus();
}

function startSession(session) {
  if (!session || typeof session.token !== "string" || !session.token)
    throw new Error("Invalid login response");
  saveToken(session.token);
  window.location.href = "index.html";
}

function setupForm(formId, isValid, submit, showError) {
  const form = byId(formId);
  enhanceForm(form);
  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (form.getAttribute("aria-busy") === "true" || !isValid(form)) return;
    setFormFeedback(form, "");
    setFormBusy(form, true);
    try {
      await submit(form);
    } catch (error) {
      showError(form, error);
    } finally {
      setFormBusy(form, false);
    }
  });
}

const showFormError = (form, error) =>
  setFormFeedback(form, getRequestErrorMessage(error), "error");

setupForm(
  "loginForm",
  validateForm,
  async () => {
    byId("loginError").textContent = "";
    startSession(
      await requestLogin({
        email: byId("email").value.trim(),
        password: byId("password").value,
      }),
    );
  },
  (form, error) => {
    byId("loginError").textContent =
      !error.detail &&
      ["HTTP 400", "HTTP 401", "HTTP 403"].includes(error.message)
        ? "Invalid email or password."
        : getRequestErrorMessage(error);
  },
);

setupForm(
  "registerForm",
  validateForm,
  async (form) => {
    const email = byId("registerEmail").value.trim();
    await authRequest("/register", {
      name: byId("registerName").value.trim(),
      email,
    });
    form.reset();
    showView(
      "login",
      `Check ${email} for a link to choose your password. It works for 1 hour.`,
    );
  },
  showFormError,
);

setupForm(
  "forgotForm",
  validateForm,
  async (form) => {
    const email = byId("forgotEmail").value.trim();
    await authRequest("/forgot-password", { email });
    form.reset();
    showView(
      "login",
      `If ${email} has an account, a link to choose a new password is on its way.`,
    );
  },
  showFormError,
);

setupForm(
  "setPasswordForm",
  (form) =>
    validateNewPassword(form, byId("newPassword"), byId("confirmPassword")),
  async (form) => {
    const result = await authRequest("/set-password", {
      token: linkToken,
      password: byId("newPassword").value,
    });
    linkToken = "";
    form.reset();
    showView(
      "login",
      result?.status === "PENDING_APPROVAL"
        ? "Your password is saved. An administrator still needs to approve your account before you can sign in."
        : "Your password is saved. You can now sign in.",
    );
  },
  showFormError,
);

document.querySelectorAll("[data-show-view]").forEach((button) => {
  button.addEventListener("click", () => showView(button.dataset.showView));
});

function openEmailedLink() {
  if (!window.location.hash.startsWith(LINK_PREFIX)) return;
  linkToken = window.location.hash.slice(LINK_PREFIX.length);
  // Keep the single-use token out of the address bar and browser history.
  window.history.replaceState(null, "", window.location.pathname);
  showView("set-password");
}

async function handleGoogleCredential({ credential }) {
  byId("loginError").textContent = "";
  notice.hidden = true;
  try {
    startSession(await authRequest("/google", { credential }));
  } catch (error) {
    const waiting = error.code === "PENDING_APPROVAL";
    showView("login", waiting ? error.detail : "");
    if (!waiting)
      byId("loginError").textContent = getRequestErrorMessage(error);
  }
}

function loadGoogleButton(clientId) {
  const script = document.createElement("script");
  script.src = "https://accounts.google.com/gsi/client";
  script.async = true;
  script.addEventListener("load", () => {
    window.google.accounts.id.initialize({
      client_id: clientId,
      callback: handleGoogleCredential,
    });
    googleClientId = clientId;
    const view = document.querySelector("[data-auth-view]:not([hidden])");
    googleSignIn.hidden = !["login", "register"].includes(
      view.dataset.authView,
    );
    window.google.accounts.id.renderButton(byId("googleButton"), {
      theme: "outline",
      size: "large",
      text: "continue_with",
      width: 300,
    });
  });
  document.head.append(script);
}

async function loadSignInOptions() {
  try {
    const config = await authRequest("/config");
    document.querySelectorAll("[data-needs-email]").forEach((element) => {
      element.hidden = config?.emailEnabled !== true;
    });
    if (config?.googleClientId) loadGoogleButton(config.googleClientId);
  } catch {
    // Password sign-in still works when the extra options cannot be loaded.
  }
}

openEmailedLink();
window.addEventListener("hashchange", openEmailedLink);
loadSignInOptions();
