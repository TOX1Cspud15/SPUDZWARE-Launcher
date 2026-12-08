# Discord Social SDK

`discord_partner_sdk.aar` is the unmodified release AAR from the official Discord
Developer Portal download supplied by the owner, SDK 1.10.19337:

- Download archive: `DiscordSocialSdk-1.10.19337.zip`
- Archive SHA-256: `d784097504685953849cc2842561d8a8013326fe0b8df65a1de63ddefde62045`
- Archive member: `discord_social_sdk/lib/release/discord_partner_sdk.aar`
- AAR SHA-256: `b1b2491f1e1848c79fd6f1986d5aa1e0c8019e88a6e62c7be06b89e8e4870933`

Open-source notices ship in the APK under `assets/licenses/`. SDK access and use
remain subject to the owner's accepted Discord terms. No SDK reimplementation,
bot token, OAuth client secret, microphone permission or voice service is used.

The isolated adapter uses the documented C ABI. The normal CMake target is
`spudzware_discord`; the preservation build compiles only that target through
`scripts/quest-grip4107/prepare_discord.py`, and reuses all 18 existing game native
libraries byte for byte. The release AAR's ARM64 SDK library is also unmodified.

Native RPC requires the signed-in Discord app exposing the official Android
`com.discord.socialsdk.rpc.IDiscordRpcService`. Absence never blocks Minecraft.
Physical Quest profile visibility has not yet been confirmed.
