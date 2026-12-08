# Microsoft and Minecraft publisher setup

SPUDZWARE requires its own registered Microsoft application. This repository does not ship someone else's client ID.

1. Register a Microsoft Entra application capable of authenticating personal Microsoft accounts. Record its Application (client) ID.
2. Add the Mobile and desktop applications redirect `http://localhost/spudzware-auth` for the recommended system-browser authorization-code flow with PKCE. The callback uses an ephemeral loopback port. Enable public-client authorization for the existing device-code fallback. The launcher uses the `consumers` authority and the `XboxLive.signin offline_access` scope. Never create or distribute a client secret for this desktop app.
3. Follow Minecraft's current third-party application access process and obtain access for this exact application identity. A successful Microsoft device flow does not alone grant Minecraft API access. Consult the official Microsoft/Minecraft publisher guidance; requirements can change.
4. Open Settings → Accounts, enter the UUID, and save settings.
5. Choose Sign in with Microsoft. The system browser handles Microsoft login and returns through the loopback callback. If needed, choose Use Device Code Instead and enter the displayed code only on Microsoft's HTTPS website. SPUDZWARE never handles Microsoft passwords.

The flow exchanges Microsoft access for Xbox user authorization, XSTS, Minecraft services authentication, current entitlements, and a Java profile. Accounts without current entitlement or without an Xbox profile cannot launch. Family restrictions may require action in the account's normal Microsoft/Xbox settings.

The Rust keyring stores the refresh token and Minecraft token. SQLite contains account ID, username, expiry, and last-use metadata, without tokens. If the credential store fails, sign-in fails visibly instead of writing plaintext secrets. Refresh happens before launch when needed; logout removes the credential entry.

Windows uses its native credential manager, macOS its Keychain, and Linux a Secret Service-compatible store. Linux needs an unlocked session keyring. Never use a launcher client ID borrowed from an unrelated application to avoid the registration process.

No user's Microsoft account or approved application identity was supplied for an end-to-end sign-in test. Release acceptance must verify browser and device authorization, entitlement checks, refresh and revocation, logout, token redaction, OS keyring access, and an actual Minecraft session. Minecraft launch tokens now pass through a private stdin pipe rather than OS process arguments.

Full publisher steps: [MICROSOFT_ENTRA_SETUP.md](../MICROSOFT_ENTRA_SETUP.md). Implementation and deadlines: [MICROSOFT_LOGIN.md](../MICROSOFT_LOGIN.md).

References: [Microsoft authorization code flow](https://learn.microsoft.com/en-us/entra/identity-platform/v2-oauth2-auth-code-flow), [redirect URI rules](https://learn.microsoft.com/en-us/entra/identity-platform/reply-url), and [device authorization flow](https://learn.microsoft.com/en-us/entra/identity-platform/v2-oauth2-device-code).
