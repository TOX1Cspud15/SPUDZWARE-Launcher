# SPUDZWARE password recovery — 0.4.0

Open Connect SPUDZWARE Account → Use email and password → Forgot password. Enter the SPUDZWARE email, submit the six-digit emailed code, and enter a matching new password and confirmation. Success returns to sign-in without logging in automatically. The flow changes only the SPUDZWARE password; it does not unlink Google login or change Microsoft/Minecraft accounts.

The native service checks recovery capabilities before requesting email. A missing, disabled or incompatible capability response keeps the form usable and reports that recovery is temporarily unavailable. The launcher does not simulate sent mail or successful password changes.

## Required backend contract

All routes are on the existing HTTPS API origin and have bounded responses and timeouts. These are implemented client expectations, not new server code or a claim that the production deployment supplies them.

| Method | Route | Payload / response |
|---|---|---|
| GET | `/api/auth/password/reset-capabilities` | Enabled capability with six-digit code length and bounded password policy |
| POST | `/api/auth/password/forgot` | Request `{email}`; response `{ok, expiresInSeconds}` |
| POST | `/api/auth/password/verify-code` | Request `{email, code}`; response `{ok, resetToken, expiresInSeconds}` |
| POST | `/api/auth/password/reset` | Request `{email, resetToken, newPassword}`; response `{ok}` |

The capability schema expected by this client is `enabled` (aliases `available` or `supported`), `codeLength` (default 6), `minPasswordLength` (default 8) and `maxPasswordLength` (default 1024). Unsupported policies fail closed. Code and grant expiry cannot exceed 600 seconds. The verified grant cannot extend the original recovery attempt's deadline. At most five code submissions are allowed per attempt.

Only email, a six-digit code, password input and public step metadata cross the frontend bridge. The grant stays in zeroizing Rust memory. Cancellation and expiry clear it; it is never written to the credential store. The final request consumes the grant once and commits the task before submission. An uncertain network result is not retried automatically: return to sign-in or request a new code. The password form prevents dismissal and duplicate submission while the request is committing.

Passwords and reset/link secrets are redacted from diagnostics and service failures. Confirmation is checked in both the interface and native code. Success clears the input fields. Neither a reset code nor a grant is saved in localStorage or a pack export.

## Acceptance status

Native HTTP fixtures verify the exact routes, payloads, single-use grant handling, cancellation and failed credential storage. Interface fixtures verify six-digit input, rejected-code retry, matching passwords, unavailable recovery, guarded submission and return to sign-in. No real recovery email was sent and no production password was changed. The supplied source contains no ServerPC backend implementation for these routes; production capability/mail/reset and rate-limit behavior still require backend acceptance. The safe temporary-unavailability behavior remains active when capabilities are missing.
