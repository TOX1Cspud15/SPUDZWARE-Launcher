# Microsoft / Minecraft sign-in — 0.4.0 authentication update

Use **Settings → Accounts → Sign in with Microsoft**. Browser sign-in is the
recommended method. Microsoft handles passwords, MFA and consent in your system
browser. **Having trouble? → Use Device Code Instead** retains the existing
fallback. Both methods require SPUDZWARE's genuine public desktop registration.

## Publisher defaults and development overrides

| Configuration | Purpose |
|---|---|
| `SPUDZWARE_MICROSOFT_CLIENT_ID` at Rust build time | Public registered Application UUID used when the explicit development override is disabled |
| `SPUDZWARE_MICROSOFT_AUTHORITY` at build time | `consumers` by default; use `common` for a personal plus organizational registration |
| Settings → Advanced → Microsoft Authentication Setup → Application Client ID | Public development/testing override; only used when enabled |
| Settings → Advanced → Microsoft Authentication Setup → Account Audience | Registration audience for the saved override |

Personal-account-only registration uses `https://login.microsoftonline.com/consumers`.
An application supporting personal and organizational accounts uses
`https://login.microsoftonline.com/common`. Arbitrary tenant authorities and an
all-zero or invalid Application ID are rejected. No Microsoft client secret is
required or included. A missing ID starts neither browser OAuth nor Device Code. It displays
**Microsoft authentication is not configured in this build.** An intentional
development build/mode provides **Open Microsoft Setup**. Normal configured
release users do not enter an Application Client ID.

No publisher Application ID was supplied for this build. Configure your own
registration using [MICROSOFT_PUBLISHER_SETUP.md](MICROSOFT_PUBLISHER_SETUP.md). For a
public release, use `scripts/build_signed_release.ps1` with your registered public
UUID and matching audience; normal users then receive the build default.

## Browser flow

The existing implementation generates independent OAuth state and a PKCE verifier
using OS-backed cryptographic randomness, computes a SHA-256 S256 challenge and
opens the authorization URL in the system browser. It binds only `127.0.0.1` on
an ephemeral port, using `http://localhost:<port>/` as the redirect.
It never binds a public callback listener.

The native handler checks the exact callback path, localhost Host header and
OAuth state, rejecting missing or duplicated sensitive fields. Invalid requests
do not consume the legitimate attempt. Callback pages are static and include
no-cache, no-referrer and restrictive content-security headers. Temporary verifier,
state and code buffers are cleared on drop. Code exchange and all account-service
requests use HTTPS, bounded responses and deadlines, with redirects disabled.

Both sign-in methods retain the legitimate chain: Microsoft → Xbox Live → XSTS →
Minecraft Services → Java Edition entitlement verification → Minecraft profile.
An account without entitlement or required Xbox/application permissions cannot
become an authenticated Minecraft account.

## Cancellation and credential storage

Cancel, Escape, dismissal and changing sign-in method cancel the matching OAuth
attempt. Listener and callback socket ownership stays with the cancellable future,
so cancellation releases the local port. The browser callback has a five-minute
wait and the full browser verification a ten-minute ceiling. Opening the browser
has a thirty-second ceiling; individual HTTPS requests have connect, read and
thirty-second total deadlines. Device polling honors the provider interval without lowering it; each
`slow_down` adds five seconds. Returned verification URLs and expiration are
displayed directly. Expired and declined codes have distinct errors and Generate
New Code. A native expiration task clears a pending grant even if the UI stops
polling. Profile verification is bounded to 150 seconds.

After ownership verification, saving credentials is a short, bounded commit.
The dialog disables dismissal/switching during that commit. OS-keyring calls run
off the async runtime with ten-second caller deadlines and serialized access.
A timed-out or cancelled write is not accepted; its worker attempts to restore the previous
credential, or remove only the new credential, before releasing the IO gate.
Rollback itself can fail if the OS credential store is unavailable.
An OS API stuck inside the operating system cannot be forcibly interrupted by
Rust; the UI returns an error and later credential operations remain bounded.
There is no plaintext fallback.

Long-lived refresh/Minecraft tokens use Windows Credential Manager, macOS Keychain
or Linux Secret Service. SQLite/settings contain account identity, expiry and
reauthentication and Browser/Device Code metadata only. Client downloads
require a selected verified account; missing or revoked accounts stop before
game files are fetched. Browser storage, files, normal logs and crash
reports never receive credentials. Redaction covers Microsoft, Xbox, XSTS,
Minecraft, SPUDZWARE and hosting-agent fields. Minecraft receives its token through
the existing private stdin Java bootstrap, preserving the original loader entry
point and keeping credentials out of operating-system process arguments.

## Refresh and sign-out

Expired Minecraft sessions refresh before launch. New refresh tokens replace old
ones; if Microsoft omits a replacement, the existing refresh token is retained.
Credentials record the original public Application ID and audience so a later
Settings change does not send an existing grant to a different registration.
Legacy saved tokens remain readable. Revoked/expired grants mark the account
**Reauthentication Required**; transient failures leave the launcher usable.
Sign-out removes the OS credential and then its account metadata through bounded,
serialized operations. SPUDZWARE website/hosting accounts stay separate.

## Measured checks and remaining acceptance

Automated tests cover PKCE, state/callback validation, listener cleanup, token
redaction, malformed token bodies, refresh rotation, legacy credentials and late
credential-write rollback. The production SignIn component fixture covers browser
preference, cancellation, switching, bounded-commit dismissal protection and errors.
See [MICROSOFT_AUTH_TESTS.md](MICROSOFT_AUTH_TESTS.md). The prior
[AUTH_UPDATER_VERIFICATION.md](AUTH_UPDATER_VERIFICATION.md) records the previous
Windows package, which does not contain this checkpoint's changes.

Real Microsoft/Xbox/Minecraft login, your registered app's API access, native OS
keyring behavior and gameplay still require a legitimate Java-owning test account
on Windows. Configuration and the exact acceptance steps are in the Entra guide.

References: [Microsoft authorization code with PKCE](https://learn.microsoft.com/en-us/entra/identity-platform/v2-oauth2-auth-code-flow),
[localhost redirects](https://learn.microsoft.com/en-us/entra/identity-platform/reply-url),
[device-code flow](https://learn.microsoft.com/en-us/entra/identity-platform/v2-oauth2-device-code).

## Native mobile status

Android MSAL browser callbacks, Keystore storage and the Quest native Device Code
adapter remain pending. The desktop browser and credential adapters explicitly
reject Android targets; they cannot silently become mobile implementations.
The setup page labels these capabilities unavailable. Phase 1 remains open
until native authentication integration and acceptance are completed.
