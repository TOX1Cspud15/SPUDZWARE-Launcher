# QuestCraft-inspired runtime integration — plan before implementation

Status: DEVELOPMENT CANDIDATE, physical visibility unverified. Branch: `integration/questcraft-runtime`. Baseline commit: `87a42af8a8be858e38df3def624f73af5c1d935b`. No runtime edits preceded this plan. No installation is authorized by this plan.

## 1. Architecture and evidence

| Stage | Actual QuestCraft reference | Existing SPUDZWARE | First integration decision |
|---|---|---|---|
| Android host | Pojlib `UnityPlayerActivity.java` hosts Unity; QCXR `JNIStorage.cs` supplies UnityPlayer.currentActivity to InstanceHandler | QuestActivity and RuntimeGameActivity run in different ART processes; the latter is `:minecraft` | Optional private game Activity in the SAME application process and task; retain SPUDZWARE UI. This is two Activities, unlike QCXR's same Activity. |
| JVM | InstanceHandler.launchInstance → VLoader.setAndroidInitInfo → JREUtils.launchJavaVM → native JLI_Launch | Existing Pojav-derived JLI launcher, ARM64 Java21, authentic adapted Vivecraft/VLoader | Retain verified existing JVM/native bridge. Do not replace authentication or installation with Pojlib's unrelated services. |
| Graphics | egl_bridge.c resolves EGL hooks through libltw.so, creates ES3 pbuffer; VLoader supplies current display/context and ART Activity | System EGL ES3 pbuffer + MobileGlues2.0.0; existing VLoader supplies actual current EGL handles | Retain one provider, MobileGlues. LTW is NOT imported or claimed integrated. |
| Launcher XR | QCXR InstanceButton.cs observes gameReady, fades, then deinitializes Unity XR | Native SPUDZWARE home/loading XR has a serialized stop/handoff before the game creates XR | Preserve native stop barrier and loading panel; fence old home UI publications now that globals share a process. |
| Game XR | Quest-adapted Vivecraft owns game session, tracking/actions and stereo projection | Genuine Quest Vivecraft OpenXRStereoRenderer + existing OpenXR proxy, acquisition/release/end-frame | Retain exact game library and all original native ELFs. No second game session, texture experiment, composition change or forced focus. |
| Shutdown | Embedded JVM exit ends host; launcher resources belong to the same application | Separate process normally isolates JVM lifetime | One JVM entry per host process. Only an actual JLI return plus completed game AND launcher cleanup permits host retirement; uncertain cleanup must refuse retirement/re-entry. |

Source read in full where relevant: supplied Pojlib InstanceHandler.java, UnityPlayerActivity.java, JREUtils.java, jre_launcher.c, egl_bridge.c, vloader.cpp, Android.mk, build.gradle, API.java and licenses. Pojlib upstream reference `c6566d540a3ef530017f99b59f24d38121e3a5df`; QCXR current source reference `5aeb178085f36e3f4db70a548330d05f34bdf897`. The archived IL2CPP wrapper reference `159db0908b837f7bbf6630c7b36617f4e4b3b98e` is NOT a proven submodule pin of the supplied ZIP. Its .gitmodules declares a wrapper but the matching Pojlib tree contains no gitlink entry. Cached actual source is under Reports/recovery4078/reference and Build/questcraft4079/reference-dependencies.

The working 4065 observation is session `20261019-141623-ad3149fa-a681-48b8-b2ac-19621b6d9b18`: user confirmed playable both eyes, launcher22152/game1082. Exact restored4065 also produced black session `20261019-165508-51eaa5c7-ffb5-4450-8676-ac0ec68e0a1c`, launcher18919/game19210. Both completed surface detach/restore. 4077 live vrfocus independently showed Android foreground game17446 but immersive app launcher16067 while stereo frames advanced. This supports investigating split process ownership; it does NOT prove that process layout causes every black run, a PID selection algorithm, or that the visual update changed native rendering. Prior GPU completion/copy and composition experiments were physically black. They will not be repeated.

## 2. Components to integrate or replace

Integrate the single application-process ownership property of QCXR/Pojlib, explicit exclusive home/game ownership, pinned version admission and safe one-shot JVM lifetime. Replace only the optional launch route and process-liveness assumptions for that route. Existing separate-process route stays available when not selected. Existing original4065 surface experiment is preserved byte-for-byte, disabled during the isolated new route by an explicit configuration admission requirement, never silently rewritten.

This is a coherent host-ownership candidate, NOT a complete port of Unity or LTW and NOT a verified display repair. If ownership alignment fails physically, stop and assess measurements before importing another graphics provider.

## 3. Exact expected application files

- native/quest/build.gradle — capability, candidate versionCode4079 and test configuration.
- native/quest/src/main/AndroidManifest.xml — private optional same-process game entry.
- native/quest/src/main/java/net/spudzware/launcher/quest/QuestHostRuntimeActivity.java — new inherited runtime entry.
- native/shared/src/main/java/net/spudzware/nativecore/runtime/QuestRuntimeHost.java — new configuration, identity, profile and host ownership coordinator.
- native/quest/src/main/assets/quest-runtime-host-profile.json — new EXPERIMENTAL exact target profile.
- native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeGameActivity.java — optional route, identity/profile validation and completed-return cleanup coordination; preserve surface/EGL/XR methods.
- native/shared/src/main/java/net/spudzware/nativecore/runtime/QuestLaunchIdentity.java — persist host selection/PID in launch evidence.
- native/shared/src/main/java/net/spudzware/nativecore/runtime/QuestNativeDiagnostics.java — enforce isolated config again before JVM entry.
- native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java — stop old home painting/avatar/input after handoff; complete launcher cleanup before returned-JVM retirement; reject unsafe same-process retries.
- native/quest/src/main/java/net/spudzware/launcher/quest/QuestProcessLiveness.java — distinguish a particular hosted game attempt from the still-alive launcher PID.
- native/shared/src/main/java/net/spudzware/nativecore/MicrosoftAuth.java — add a bounded read-only wait for the already-closed account worker, used only by host retirement. Authentication/refresh/storage logic and existing close behavior stay unchanged.
- native/quest/src/visualTest/java/net/spudzware/launcher/quest/QuestRuntimeHostTest.java — host identity, config, exact stack, lifecycle/re-entry and manifest tests.
- native/THIRD_PARTY_NOTICES.md — reference attribution and explicit non-inclusion of LTW/Unity.

No C/C++, renderer libraries, gameplay JAR, controllers, account storage, desktop/phone-specific code, worlds, mods, production server or UI design changes are planned. Shared code paths remain no-ops outside the optional Quest mode.

## 4. Native requirements and retrieved dependencies

All18 native ELF entries will be staged from the protected4065 APK and compared byte-for-byte after packaging. Existing ARM64 Java21, MobileGlues2.0.0, LWJGL3.3.3 Android natives, Pojav JLI bridge, VLoader, OpenAL/FreeType/JNA/ByteHook and OpenXR loader1.1.53 remain. Exact Quest Vivecraft `6.0.1-1.21.11`, version1.21.11-1.3.7, upstream SHA256 `22eb7e3057b458d5d1eb0873b8298a3621e29be7544fa86c25ae7a457700d7dd`, source `80bcebb5507de0d053a2249aac3678ab9ad93d30`. Preserve existing documented Android adaptation.

Thirteen upstream Pojlib LFS native objects were downloaded to reference staging, each matched its pointer SHA256/size and ELF64 AArch64 machine183. They are NOT packaged or executed. Full receipt: DEPENDENCY_REFERENCE_RECEIPT.json. This prevents mistaking pointers for working libraries without introducing mismatched native generations. Existing SDK35/NDK27.2/CMake3.22.1/JDK17/Gradle8.11.1 suffice for Java/manifest candidate. Unity2022.3.62f3 is not installed; Unity6000.x is not treated as equivalent.

## 5. Licensing boundaries

Pojlib and QCXR source are LGPL3; genuine Quest Vivecraft is LGPL3. Existing Pojav source is LGPL3 with the JLI GPL2+ClasspathException pieces documented separately. Existing MobileGlues is LGPL2.1; OpenXR Apache2; LWJGL BSD3; other native notices/source-relink archives already accompany this tree. Preserve all notices and corresponding-source/relink materials for redistribution.

Pojlib's README separately identifies LTW as PolyForm Shield. Its LGPL license does not sublicense LTW. The historical BigTinyWrapper source URL returns404; no complete matching LTW implementation/redistribution grant was established. Do not bundle the retrieved LTW binary or represent it as LGPL. Unity engine terms are separate from the wrapper's LGPL. No Unity engine/runtime binary is included. References: https://github.com/QuestCraftPlusPlus/Pojlib ; https://github.com/QuestCraftPlusPlus/QCXR-XR-Wrapper ; https://polyformproject.org/licenses/shield/1.0.0/ . This is a technical license inventory, not a declaration of legal clearance for a future LTW/Unity release.

Important Vivecraft source correspondence limit: the existing catalogue's `sourceRevision`80bcebb... is the upstream release tag revision, NOT proof of corresponding source for every shipped1.21.11 class. The fetched tag archive declares older version properties and lacks the OpenXR provider directory present in the authenticated release JAR. The actual1.21.11 JAR and adapter/rendering bytecode were inspected and hashed;1.21.10 OpenXR source is a separate architectural reference, not claimed identical source. This candidate preserves the installed artifact/adaptation and does not add a Vivecraft JAR to the APK. A public redistribution/source-compliance review must resolve matching upstream corresponding source before claiming a complete independently rebuildable Vivecraft distribution. The host profile records this as a release-tag revision, not a verified corresponding-source revision.

## 6. Migration and acceptance

1. Preserve baseline in Git and re-hash protected ZIP/APK; keep Old untouched.
2. Implement optional capability default OFF, selected only by a private explicit config flag in a diagnostic build. Exact profile remains EXPERIMENTAL. Reject other versions or concurrent legacy interventions before JVM entry. Do not change existing profile VERIFIED claims or installed data.
3. Stop/join original home XR through existing barrier. Record same PID/task and exclusive home/game ownership. Start existing loading panel → game handoff without changing its native implementation. Block stale home UI publications in the shared native engine.
4. Validate host/session/component/profile again before Java entry. Preserve existing game arguments and genuine runtime. Do not allow a second embedded JVM in the same process. Retire host only after normal JLI return and completed cleanup, never to transfer foreground while Minecraft runs.
5. Run meaningful host/lifecycle/manifest tests. Build one signed candidate with conservative memory, original18ELFs/assets. Compare package ID, signature, manifest, native hashes, protected archive hashes and diff scope.
6. Request separate approval for exact APK and one temporary isolated host configuration. No device change occurs now. Physical test: visible both eyes during normal gameplay, usable menu, world load, tracking/controllers, graceful exit, cold reopen and repeat launch. Record user observation timestamps separately from XR frame acceptance. No success claim from build or frames.
7. Only after repeated physical acceptance consider broader version profiles, release default changes or diagnostic cleanup. None are in this candidate.

## 7. Rollback

Source rollback is the preserved87a42af commit on existing recovery branch. Protected4065 ZIP/APK are never overwritten. Runtime selection is reversible by restoring the previous private diagnostics configuration after an approved test; disabling selection restores original separate-process route on this candidate. A running JVM cannot migrate processes: exit normally before changing mode. Reinstalling an older APK is a separate approved action; if Android rejects version downgrade, stop—no uninstall/data reset or unapproved version-bumped substitute. Original surface-lifetime implementation and previous configuration remain recoverable. No account/instance/world migrations are introduced.

Protected SHA256: sourceZIP `323b02c172e483c9773af0c27c1e7c28ec2ecb0e571d7c5f5b948b077406a435`; APK `2fe5c606550dec14fc9cde393ecd9edd8d0efe2ef9485190e9db57e80a96daa7`. Existing signing certificate SHA256 `fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0`, package `net.spudzware.launcher.quest`.


# Actual presentation path and the integration boundary

This is a source/bytecode trace, not a diagnosis that texture submission is broken. No frame-submission implementation is replaced in candidate4079.

## References actually inspected

Supplied Pojlib ZIP: InstanceHandler.java, UnityPlayerActivity.java, JREUtils.java, egl_bridge.c, jre_launcher.c, vloader.cpp. Current QCXR source: Assets/Scripts/InstanceButton.cs and JNIStorage.cs at5aeb178.... Exact authenticated1.21.11 Vivecraft artifact SHA25622eb7e...: OpenXRStereoRenderer, MCOpenXR and DeviceCompat.Mobile bytecode, previously compared against installed adapted classes. Local disassembly: workspace/work/vivecraft-openxr-bytecode.txt and vivecraft-runtime-bytecode.txt. The1.21.10 Java source at0747838... is supporting architecture reference, not claimed exact source of1.21.11. See the source-correspondence limitation in INTEGRATION_PLAN.md.

SPUDZWARE source: native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeNativeBridge.java; RuntimeGameActivity.java; QuestLaunchPresenter.java; native/quest/src/main/java/net/spudzware/launcher/quest/QuestLaunchUi.java; native/shared/src/main/cpp/pojav/egl_bridge.c; spudzware_vloader.c; spudzware_openxr.cpp; openxr_handoff.cpp; openxr_visual_trace.cpp; native/quest/src/main/cpp/vr_home.cpp.

## JVM, EGL and Android binding

Pojlib InstanceHandler.launchInstance gives the host Activity to VLoader.setAndroidInitInfo before invoking JREUtils.launchJavaVM. JREUtils loads JLI/JVM dependencies and VMLauncher enters JLI_Launch on an attached worker. Its EGL bridge loads LTW EGL entry points, creates an ES3 pbuffer and makes the context current on the game thread. VLoader reports current EGL display/context/config and ART VM/Activity to DeviceCompat.Mobile.

SPUDZWARE already follows this embedded JVM/current-context pattern using its Pojav-derived bridge and system EGL + MobileGlues. The game renders through an offscreen pbuffer. The Android SurfaceView is a separate native-window/lifecycle resource; swapping the pbuffer does not itself display VR. The existing VLoader binds the actual game Activity and game current context. There is no source evidence that importing a second EGL provider would fix the measured ownership discrepancy. Prior provider and GPU-completion experiments stayed black.

QCXR passes UnityPlayer.currentActivity within the same ART application process. SPUDZWARE's original route crosses into `:minecraft`. Candidate4079 changes this host identity boundary only, retaining two Activities within one process. It does not reproduce Unity's Activity implementation or blindly copy its2500ms timing delay.

## Launcher-to-game XR ownership

QCXR InstanceButton observes Pojlib API.gameReady set by VLoader.setupAndroid, fades the launcher, waits briefly and deinitializes Unity's XR loader before the game session takes over. This stops launcher XR; it is not a copy of Unity's camera into Vivecraft's eyes.

SPUDZWARE first serializes nativeStop of the old home XR worker before dispatching the runtime Activity. Its temporary SPUDZWARE loading panel is then owned by the runtime presenter. spudzware_openxr.cpp intercepts xrInitializeLoaderKHR/xrCreateInstance and calls releasePanel through openxr_handoff.cpp. Duplicate active game initialization is rejected. Candidate4079 keeps these native barriers unchanged. Because native launcher globals now share a process, it adds Java guards that prevent paused/late home draw, avatar, action, back and scroll callbacks from publishing into the loading/game host. It blocks home XR restart while the host owns or has entered a JVM.

## Game frame sequence

1. Genuine MCOpenXR performs xrWaitFrame; reads predictedDisplayTime and shouldRender; calls xrBeginFrame and locates the stereo views for the frame time.
2. OpenXRStereoRenderer allocates two projection views. For each eye independently it acquires an image from that eye's swapchain, waits with XR_INFINITE_DURATION, and stores the returned swapIndex[eye].
3. Enumerated swapchain GL textures are wrapped in genuine Vivecraft VRTextureTargets. getLeftEyeTarget selects leftFramebuffers[swapIndex[0]], and the right getter independently selects rightFramebuffers[swapIndex[1]]. The projection views use the corresponding eye's swapchain, located pose and FOV. Rect offset is0,0 and extent is the provider width/height. Per-eye chains have one array layer; the zero-initialized subimage array index is0.
4. endFrame releases each eye's acquired/waited image. It creates one XrCompositionLayerProjection with the app reference space and the two projection views, then puts its pointer in a one-element layer buffer.
5. XrFrameEndInfo uses MCOpenXR.time from predictedDisplayTime, environmentBlendMode1 (OPAQUE) and that layer buffer. Projection layer flags are zero-initialized; no source-alpha flag is added by this path. There is no second overlay layer in the normal game submission.
6. xrEndFrame refers to each swapchain and subimage rectangle, NOT a directly supplied acquired image index. The runtime consumes the last released image of that swapchain. Index correspondence must therefore be established through acquire/wait/render/release evidence; reading an “index in xrEndFrame” is not possible because the API has no such field.
7. SPUDZWARE's normal spudzware_openxr.cpp frame wrapper forwards the same session and XrFrameEndInfo pointer to the loader. Existing visual/index metadata observers wrap these calls; they are not replaced in this integration. Optional color/copy/completion experiments are refused alongside the host candidate.

OpenXR acceptance, current-context checks and recognizable eye images are useful evidence but cannot establish which pixels Meta ultimately showed. 4055's completion/copy comparison reported matching numeric image results with completion waits, yet both physical eyes stayed blank. 4056's flat-layer alternative also stayed blank. These results do not justify another unconditional flush, alpha rewrite or texture copy as a repair.

## Gameplay versus exit

The source identifies these distinct changes during exit: Android focus/activity visibility, SurfaceView destruction/native-window release, game XR STOPPING/end/destroy, launcher XR recovery, and Meta's own loading/foreground transition. They are not interchangeable events. Historical user reports repeatedly place visibility after confirming Meta Quit, so exit-only pixels are not acceptance.

The latest confirmed playable4065 session and restored black4065 session both completed the surface-lifetime experiment with focused advancing game frames. Thus detach/restore or loading-panel fade alone is not a reliable diagnosis. The live4077 capture explicitly separated Window/Foreground Activity(gamePID17446) from Immersive App(launcherPID16067). First playable4065 captures explicitly selected the game process; later black captures often retained the old launcher client. This supports the shared-host experiment without proving Meta's internal loading policy or a PID-order rule.

## Candidate measurements and possible decisions

- Admission facts record selected session, same launcher/runtime PID, same task, EXPERIMENTAL exact profile and JVM entry. Original lifecycle/focus/native-window/XR and frame evidence continue with wall and boot-clock timestamps. No new image capture is introduced.
- If both-eye gameplay becomes reliably visible with one host PID, repeat normal exit/cold reopen/relaunch and world/controller tests before accepting process ownership as sufficient. Correlation from one run remains provisional.
- If same-process identity is verified but Meta loading persists, this candidate is insufficient. Compare Meta immersive-client/loading transitions and the preserved game submission facts rather than altering texture code blindly.
- If no game XR session starts, use the first failed launch/handoff fact and restore the previous route after normal exit; do not label it a display repair.
- If startup/profile/cleanup is refused, no duplicate JVM or forced process retirement is allowed. The precise refusal is saved. No version is promoted to VERIFIED.

Any physical visibility observation must be supplied by the user and timestamped separately. No candidate installation or headset test has occurred as part of this implementation.


# Targeted validation-to-loading continuity candidate4080

User request: prevent the abrupt blank immediately after controller/Vivecraft validation. This authorizes preparation/build of this targeted handoff change; installing any new APK still requires separate approval. Protected4065 and delivered4079 APK/source commit f236170 remain checkpoints.

Measured source issue: QuestActivity currently stops native home XR without a fade after validation, then the runtime Activity constructs a second loading-panel XR session. In optional single-process host mode this teardown/recreation is unnecessary. The proposed change retains the existing launcher XR instance/session/swapchains and panel images through the Android Activity transition. The runtime loading presenter adopts ONLY the Java callbacks and panel role on the original native XR worker, between frames. No game session is added. The original Android Activity reference used to create the launcher XR instance remains alive until its normal release; OpenXR does not offer an API to rebind an existing instance to a new Activity. Whether Meta keeps this retained session visible across the Activity transition remains physically unverified.

The normal final fade/release when Vivecraft requests xrInitializeLoaderKHR/xrCreateInstance stays mandatory. It is unsafe to keep launcher and game sessions competing. This candidate removes the FIRST stop/restart gap; it does not promise that Meta will display Minecraft or remove the final exclusive handoff transition.

Scope: same-process host only, explicit existing questcraftRuntimeHost opt-in; legacy separate-process path stays unchanged. Refuse adoption on wrong process/owner, existing game transfer, stopped worker, timed-out/cancelled transfer, or invalid callback target. Perform JNI reference transfer on the worker, with a bounded5s wait off Android's UI thread. Runtime must refuse JVM startup if an expected retained panel cannot be adopted; never silently create a competing session. Cancellation before runtime dispatch restores ordinary home ownership. Original focus/session event handling and surface safety checks stay.

Expected files: QuestActivity.java (retain instead of stop only in host mode), QuestLaunchVr.java and QuestLaunchUi.java (explicit native adoption), RuntimeGameActivity.java (fail closed for host panel failures), vr_home.cpp and new vr_panel_adoption.h (bounded worker-owned callback transfer and reference cleanup), quest/build.gradle (4080), targeted native/header and Java integration tests, integration documentation. No game C++/VLoader/OpenXR proxy/EGL/MobileGlues/Vivecraft/native assets change. Rebuild ONLY libspudzware_quest.so; preserve all other17 original4065 native ELF entries byte-for-byte.

Validation: native queue tests cover acceptance/refusal/deadline/races/cleanup; ARM64 native compilation; host tests cover retained versus legacy route, cancellation, adoption failure, original SurfaceView/game presentation/auth boundaries; package/signature/native and protected-backup hash comparison. Keep distinct evidence for panel adoption, final fade, launcher XR release, game session creation and physical visibility. Do not call a build a display repair.

Rollback: f236170 remains exact4079 source;4079 and protected4065 APKs are not overwritten. Disable optional host selection only after normal game exit to use legacy routing. No headset install/configuration change occurs during preparation. A future4080 installation/test needs exact artifact approval, never uninstall/reset. Runtime/world/account data formats do not change.


#4080 — continuous SPUDZWARE panel through validation handoff

Status: signed development candidate, NOT installed and NOT physically verified. This targets the abrupt first blank after “Validating: OpenXR controller bindings and Vivecraft configuration.” It does not claim the persistent gameplay black screen is fixed.

Previously, successful validation triggered stopVrHome/nativeStop, destroying the current launcher XR session; the runtime then started a new loading-panel XR session. In the optional same-process host route,4080 retains the current launcher XR instance/session/swapchains and panel images. The runtime loading presenter adopts callback ownership on that same native XR worker between frames. The Android Activity reference originally used to initialize the retained XR instance stays alive until normal release; it is not falsely represented as a rebound OpenXR instance.

The code therefore removes that explicit first stop/restart. Physical continuity across Android's Activity transition still depends on Meta's runtime and requires a headset check. The genuine game's final exclusive OpenXR handoff and500ms launcher fade remain unchanged: the game cannot safely wait for its first XR frame while a competing launcher session keeps ownership indefinitely.

Safety: transfer requires the existing same-process host selection and matching launcher ownership. Pending transfer has a5s deadline off the Android main thread. Expired/rejected payloads cannot be applied on a later frame. Native callback references are adopted/cleaned by the worker. A failed expected adoption refuses JVM startup instead of silently starting another panel/session. Original XR focus handling, surface lifetime controller, game SurfaceView callbacks and lifecycle safety checks remain.

The candidate requires explicit private selection `{"profile":"baseline","questcraftRuntimeHost":true}`. Installing the APK alone does NOT enable that mode and preserves the current settings. It must not be combined with surfaceLifetimeTest or other old interventions. An approved test must save and later restore the exact prior diagnostic configuration. Legacy separate-process launches preserve their previous handoff behavior. This remains an isolated development candidate rather than a release-default switch.

APK: `C:/SPUDZWARE/New/Output/SPUDZWARE-QUEST-4080-CONTINUOUS-LOADING-CANDIDATE-SIGNED.apk`.

SHA256: `32af4e01388dc49659b7dcedf5b82d3aa02ac4270fe7e7c96750025e89bbf786`.

Same package and signing certificate as4065/4079. Only `libspudzware_quest.so`, the launcher/loading-panel library, was rebuilt. The other17 packaged native libraries, all80 original assets, all17 resource entries and resources.arsc match original4065. Vivecraft, VLoader, MobileGlues, game EGL and game OpenXR proxy libraries were not replaced or modified. No world/instance/account migration or production-server work.

Verification:50 selected Java checks pass, including real lifecycle route/cancellation callbacks, ownership/manifest/profile/shutdown and protected4065 compiled-method comparisons;7 native production-queue cases pass using WSL g++ with warnings treated as errors. The launcher library compiled for Android29 ARM64 with existing NDK27.2, linked to the existing OpenXR loader1.1.53 and libc++ shared runtime. Signature/alignment/packaging were checked. These tests do NOT verify Meta compositor continuity or gameplay visibility.

Protected4065 sourceZIP/APK and delivered4079 APK have not been overwritten.4079 source remains commit f2361701213f09014fec0f0a6a04579dbbbb938c.4080 changes remain on integration/questcraft-runtime with a new checkpoint. No headset changes or automatic game launch occurred. The earlier4079 installation approval does not authorize4080 installation.

Next acceptance, only with new exact-APK approval: install in place; select isolated host mode with prior configuration backed up; user launches the existing1.21.11/Fabric0.19.5 instance; check whether the SPUDZWARE panel remains visible after validation and its logs continue, then correlate XR_LOADING_PANEL_RETAINED_BEFORE_ACTIVITY, XR_LOADING_PANEL_ADOPTED_KEEP_SESSION, final fade/release and game XR frame events. Ask the user for first physical visibility time and both-eye result. Distinguish “panel continuity fixed” from “Minecraft playable.” If game remains black, stop and retain the precise last visible/ownership evidence. Restore previous config without clearing app data. No test is automatically started by this build.


#4081 — make panel continuity apply to ordinary Quest Play

User reports the same blackout at validation and requests removal of that transition.4080's retention path was runtime opt-in; an in-place/manual installation preserved the prior diagnostics file and ordinary launches could still take stopVrHome. We have no authorized device capture identifying which APK/mode the user just ran. This plan addresses the verified routing limitation, not a proven cause of every persistent black screen.

Deliver a separate signed4081 candidate with the existing same-process loading-host capability AND a manifest default enabled. Normal Play no longer needs a private flag to retain the existing SPUDZWARE panel after successful validation. Preserve explicit legacy opt-out for rollback. Do not silently change the saved diagnostics JSON. When using the default path, admit the original baseline/surfaceLifetimeTest4065 configuration without disabling that preserved experiment; refuse other concurrent interventions visibly before dispatch rather than silently mixing EGL/copy/colour modes. Explicit pre4081 opt-in behaviour remains available when the manifest default is off.

Changes: QuestRuntimeHost.java (resolve default/explicit activation, persist and verify it per attempt), quest/build.gradle and AndroidManifest.xml (default metadata, version4081), QuestRuntimeHostTest.java (normal route with absent config and original surface setting, explicit opt-out, invalid combinations), integration documentation. Existing retained-session native code from4080 stays byte-identical. No additional renderer, controller, SurfaceView, EGL, Vivecraft or OpenXR game changes. Exact1.21.11/Fabric0.19.5/Vivecraft1.3.7/Java21 admission stays; no additional version VERIFIED claim.

Verify the default is baked into the actual signed APK, not merely supplied to build tests; exercise production intent routing with no config file and with the historical4065 surface-lifetime config. Re-run existing host, shutdown, native-library, original presentation/auth boundary tests. All native ELF entries must equal4080,17 still equal4065. Preserve protected4065 ZIP/APK and delivered4079/4080 APKs. Preserve current Git checkpoint5b533c1.

Files only: no installation, headset setting change or test is authorized now. The final launcher-to-game exclusive OpenXR release/fade remains necessary and unchanged. Physical panel continuity/gameplay remain unverified until a separately approved headset test.


#4081 — ordinary Play selects the retained loading panel

Status: built/signed/host-checked; files only; NOT installed or physically verified.

4080's retained loading path required `questcraftRuntimeHost:true`. Installing4080 by itself preserved the old saved config and could still use the abrupt launcher XR teardown after validation. We cannot identify the user's just-observed installed APK or route: USB remains unauthorized and no new headset test is authorized. The verified defect in delivery was that the proposed continuity change did not apply to ordinary Play by default.

4081 bakes `spudzware.quest.runtimeHostDefault=true` into the actual signed APK manifest. For normal Quest launches, an absent config file or the historical `{"profile":"baseline","surfaceLifetimeTest":true}` now selects the same-process host and its retained-panel handoff. No hidden enable flag or diagnostic launch button is required. The existing surface-lifetime selection is preserved, not silently removed or disabled. No private JSON file is rewritten by this decision. Explicit `questcraftRuntimeHost:false` remains a deliberate legacy rollback; other concurrent interventions are refused before dispatch rather than silently combining graphics experiments.

With the default route, completion of controller/Vivecraft validation does not choose the old stopVrHome/nativeStop path. The existing SPUDZWARE launcher XR panel stays alive, its runtime loading presenter adopts callbacks on the existing XR worker, and the UI can continue updating. This removes the explicit first XR stop/restart in code. Meta can independently change session visibility during Android lifecycle events, so physically continuous display is not established by host tests.

The final500ms fade/exclusive release when Vivecraft requests its own game OpenXR instance remains unchanged. No claim is made that every later transition will be gapless or that persistent gameplay blackness is repaired. Exact1.21.11 / Fabric0.19.5 / Vivecraft1.21.11-1.3.7 / Android ARM64 Java21 admission stays EXPERIMENTAL. Other versions are not newly verified or expanded.

APK: `C:/SPUDZWARE/New/Output/SPUDZWARE-QUEST-4081-NORMAL-LOADING-CANDIDATE-SIGNED.apk`.

SHA256: `40a23f76fbca06c5e6c892d002191663bb11d0ff60d7c47e91d048898fd96e04`.

All55 selected host checks passed, including production intent routing with NO private config, routing with historical4065 surface settings, saved-config byte preservation, explicit legacy opt-out, invalid combination rejection, manifest default metadata, identity/ownership/shutdown and original4065 compiled presentation/auth boundaries. The actual packaged manifest was independently inspected and confirms default=true. All18 native ELF entries are byte-for-byte4080;17 remain byte-for-byte original4065. No additional native rebuild or game renderer change. All original4065 assets/resources and resources.arsc are preserved; the same4079 experimental profile asset remains. Package and signing certificate match protected4065.

Protected4065 ZIP/APK and delivered4079/4080 APKs were preserved. Source remains on integration/questcraft-runtime with prior checkpoint5b533c1. No app data, accounts, worlds, instances, mods, headset setting or installed APK was modified by this preparation. The first768MB packaging attempt exhausted its Java heap; the serial1GB retry passed. No running app was forcibly stopped.

Physical acceptance remains required: normal Play on the exact existing instance, SPUDZWARE panel visible/logs updating past validation, then genuine Minecraft menu/world/gameplay visible in BOTH eyes, controller/tracking, normal exit, reopen launcher for a fresh JVM and repeat. Panel continuity and game visibility are separate findings. User's files-only instruction remains in force; any installation/test requires new explicit permission.
