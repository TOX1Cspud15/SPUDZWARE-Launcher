# Microsoft publisher configuration still required

Current full publisher instructions: [MICROSOFT_PUBLISHER_SETUP.md](MICROSOFT_PUBLISHER_SETUP.md).
Current test and checkpoint status: [MICROSOFT_AUTH_TESTS.md](MICROSOFT_AUTH_TESTS.md) and [PROGRESS.md](PROGRESS.md).

This build needs SPUDZWARE's own genuine public Application (client) ID and the
required Xbox/Minecraft service authorization. The UUID is public configuration;
a client secret must never be distributed with this desktop application.

1. Register the SPUDZWARE application in Microsoft Entra with personal Microsoft
   accounts supported. Personal-only uses **consumers**; personal plus
   organizational accounts uses **common**. Organization-only/tenant-specific
   registrations do not fit the supported account audience.
2. Record the **Application (client) ID** UUID.
3. Add **Mobile and desktop applications**, with redirect URI
   `http://localhost`. The app uses the root path `/` with an ephemeral
   port. Localhost matching ignores the port; the path must match. Avoid duplicate
   localhost redirect entries differing only by port. Do not configure this as a
   browser SPA or add a public website callback.
4. Enable public-client flows for device-code fallback. Browser login uses PKCE
   S256 with authorization code. The requested scope remains
   `XboxLive.signin offline_access`.
5. Obtain the required Minecraft Services third-party application approval for
   this exact Application ID. Microsoft consent alone does not prove Minecraft API
   access. Application rejection is reported without an ownership bypass.
6. For testing, enable the development override and save the UUID and matching audience in **Settings → Advanced → Microsoft Authentication Setup**.
   For distribution, pass them to `scripts/build_signed_release.ps1` so new and
   existing installations with a blank override use the publisher defaults.

The callback is private loopback HTTP. Account-service traffic is HTTPS. No router
rule, public inbound callback, ServerPC deployment or port change is required.

## Windows/account acceptance

- Complete browser sign-in with a legitimate Minecraft Java Edition account;
  confirm the correct profile is selected and a real installed instance launches.
- Restart SPUDZWARE and confirm the saved account remains available; exercise
  refresh after expiration and verify refresh-token rotation.
- Revoke the application's access in Microsoft account settings. Confirm a later
  refresh displays **Reauthentication Required** and allows a fresh sign-in.
- Cancel while the browser waits and during a partial callback, then retry. Confirm
  the port is released. Complete the device-code fallback separately.
- Sign out and verify both native credentials and account metadata are removed.
- Lock/disable the OS credential store; verify a bounded, actionable error and no
  plaintext credential fallback. Check logs, diagnostics, browser storage and
  process arguments for credential redaction.
- Check both consumers/common only against registrations with the corresponding
  audience. Keep Local Hosting's separate SPUDZWARE account connected during these
  checks to confirm the accounts remain independent.

No registered publisher ID or real account was supplied here. Automated/build
results are in [MICROSOFT_AUTH_TESTS.md](MICROSOFT_AUTH_TESTS.md).

Official references: [register an app](https://learn.microsoft.com/en-us/entra/identity-platform/quickstart-register-app),
[desktop registration](https://learn.microsoft.com/en-us/entra/identity-platform/scenario-desktop-app-registration),
[PKCE](https://learn.microsoft.com/en-us/entra/identity-platform/v2-oauth2-auth-code-flow),
[redirect rules](https://learn.microsoft.com/en-us/entra/identity-platform/reply-url).
