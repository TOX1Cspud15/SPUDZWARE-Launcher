# Current production correction — 2026-10-10

The publisher reports https://spudzware.net/link does not exist. The instructions
below describe a historical experimental device-link implementation, not a working
production page. Native linking is now hard-disabled; Android/Quest use the same
existing POST /api/auth/login email/password and secure session contract as the
Windows email-sign-in path. Microsoft Device Code remains independent.
Windows legacy device-link source is retained; use its existing email-sign-in option
until that desktop capability is gated against actual production availability.
No new ServerPC linking backend/page is included or assumed.

---

## Historical experimental linking notes

# SPUDZWARE account linking — 0.4.0

Open Settings → Accounts or Servers → Local Hosting → Connect SPUDZWARE Account. **Link with code (recommended)** requests a public `SPUD-…` code for this Gaming PC. Copy it, open `https://spudzware.net/link`, sign in on the website and approve the device. The launcher polls at 5–30-second intervals and displays the connected email and device after the session has been saved successfully.

The alternate email/password form and Forgot password action remain available. These are SPUDZWARE service accounts; Microsoft sign-in for owned Minecraft Java Edition remains on its existing account controls. Disconnect ends SPUDZWARE tunnels. Locally owned Java servers still have their Stop controls.

## Native service contract

Requests use only `https://api.spudzware.net`, no redirects, bounded response bodies and deadlines. Mutating calls are not automatically retried.

| Method | Path | Request | Expected response |
|---|---|---|---|
| POST | `/api/launcher/link/start` | `deviceId`, `deviceName: "Gaming PC"` | `ok`, private `linkId`, public `code`, `verificationUrl`, `expiresInSeconds`, optional `interval` |
| POST | `/api/launcher/link/status` | private `linkId` | `status: pending / approved / expired / cancelled`; approval includes `sessionToken` and `account` |
| POST | `/api/auth/login` | Existing email/password fields | Existing native session contract |

The visible code must have the `SPUD-` prefix; expiry is bounded to ten minutes. The verification URL must equal the official website link page. Approved account data includes email, optional ID and display name; email supplies the identity when the backend omits an ID. A visible code alone never authorizes an account.

The frontend sends a fresh canonical attempt UUID to native start, poll and cancel actions. It receives public code, time and connected-account information. The pending `linkId`, session token and HTTP authentication stay in Rust. Cancellation, switching screens, closing, expiry and unmount discard the pending attempt; late replies cannot revive a cancelled attempt. Start requests are locally throttled, poll requests are serialized, and 429 responses increase the native polling interval.

Approved sessions use the existing `net.spudzware.launcher` / `spudzware-services-session` OS credential entry. There is no token in browser storage, plaintext account files, instance exports or command-line arguments. A locked, unavailable or damaged credential store produces an error; it does not report successful connection or silently fall back to a file.

## Verification and rollout

Native tests use an isolated loopback HTTP service and in-memory test credential store; production builds cannot select that origin or store. Interface tests render the real React component against an isolated bridge fixture. They check cancellation races, approval, code copy/open, expiry, recovery, redaction and no browser credential persistence. Production website approval and a Windows credential store need acceptance with a real SPUDZWARE account. No real account was linked during this build.

Backend deployment is outside this source package. Missing or incompatible routes show a temporary-unavailability error. See V0.4_VERIFICATION.md for measured results and PASSWORD_RECOVERY.md for recovery requirements.
