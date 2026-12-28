import { apiRequest } from "./api.js";
import { logout, saveToken } from "./auth.js";
import {
  getRequestErrorMessage,
  setFormBusy,
  setFormFeedback,
  showToast,
} from "./feedback.js";
import { enhanceForm, validateNewPassword } from "./forms.js";
import { setStaffAccess } from "./state.js";
import { escapeHtml } from "./ui.js";

const byId = (id) => document.getElementById(id);

async function loadSignups() {
  const status = byId("signupStatus");
  const list = byId("signupList");
  try {
    const signups = await apiRequest("/admin/signups");
    if (!Array.isArray(signups)) return;
    status.textContent = signups.length
      ? `${signups.length} waiting for approval.`
      : "No accounts are waiting for approval.";
    list.innerHTML = signups
      .map(
        (signup) => `
      <li>
        <strong>${escapeHtml(signup.name)}</strong>
        <p>${escapeHtml(signup.email)}${signup.google ? " (Google)" : ""}</p>
        <button type="button" class="action-btn" data-signup="approve" data-id="${escapeHtml(signup.id)}" aria-label="Approve ${escapeHtml(signup.name)}">Approve</button>
        <button type="button" class="action-btn delete" data-signup="decline" data-id="${escapeHtml(signup.id)}" aria-label="Decline ${escapeHtml(signup.name)}">Decline</button>
      </li>`,
      )
      .join("");
    return signups.length;
  } catch (error) {
    status.textContent = `Could not load new accounts. ${getRequestErrorMessage(error)}`;
  }
}

function setupSignups(refreshData) {
  byId("signupList").addEventListener("click", async (event) => {
    const button = event.target.closest("button[data-signup]");
    if (!button || button.disabled) return;
    const approve = button.dataset.signup === "approve";
    if (!approve && !confirm("Decline and delete this account request?"))
      return;
    const buttons = button.parentElement.querySelectorAll("button");
    buttons.forEach((item) => (item.disabled = true));
    try {
      const response = await apiRequest(
        `/admin/signups/${button.dataset.id}${approve ? "/approve" : ""}`,
        { method: approve ? "POST" : "DELETE" },
      );
      if (response === undefined) return; // Signed out.
      showToast(approve ? "Account approved." : "Account declined.");
      await loadSignups();
      byId("signupHeading").focus();
      if (approve) await refreshData();
    } catch (error) {
      buttons.forEach((item) => (item.disabled = false));
      showToast(getRequestErrorMessage(error), "error");
    }
  });
}

function setupPasswordForm() {
  const form = byId("changePasswordForm");
  enhanceForm(form);
  form.addEventListener("submit", async (event) => {
    event.preventDefault();
    const next = byId("accountNewPassword");
    if (
      form.getAttribute("aria-busy") === "true" ||
      !validateNewPassword(form, next, byId("accountConfirmPassword"))
    )
      return;
    setFormBusy(form, true);
    try {
      const session = await apiRequest(
        "/account/password",
        {
          method: "POST",
          body: JSON.stringify({
            currentPassword: byId("accountCurrentPassword").value,
            newPassword: next.value,
          }),
        },
        { readErrorDetails: true },
      );
      if (!session?.token) return; // Signed out.
      saveToken(session.token);
      form.reset();
      setFormFeedback(
        form,
        "Password changed. Other devices were signed out.",
        "success",
      );
    } catch (error) {
      setFormFeedback(form, getRequestErrorMessage(error), "error");
    } finally {
      setFormBusy(form, false);
    }
  });
}

export function setupAccount(refreshData) {
  byId("logoutBtn").addEventListener("click", logout);
  setupPasswordForm();
  setupSignups(refreshData);
}

export async function loadAccount() {
  try {
    // An API without this endpoint answers 401. If the session really has expired,
    // the requests that follow will sign the user out.
    const account = await apiRequest("/account", {}, { stayOnUnauthorized: true });
    if (!account?.role) return null;
    byId("accountName").textContent =
      `Signed in as ${account.name} (${account.email})`;
    // Hides what the API would refuse; the API still enforces the rules.
    const isStaff = account.role !== "MEMBER";
    setStaffAccess(isStaff);
    document.body.classList.toggle("read-only", !isStaff);
    return account;
  } catch {
    byId("accountName").textContent = "Your account could not be loaded.";
    return null;
  }
}

export async function showSignups(account) {
  if (account?.role !== "ADMIN") return;
  byId("signupPanel").hidden = false;
  const waiting = await loadSignups();
  if (waiting)
    showToast(
      `${waiting} new account${waiting === 1 ? " is" : "s are"} waiting for approval in Settings.`,
    );
}
