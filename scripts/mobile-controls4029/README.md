# Phone 4029 landscape and Xbox controls

Baseline: commit3c2989575a2080dbe679e0db945e9b82be1bc1c0, tag
checkpoint/android4028-user-reported-working. The user confirmed4028's
Minecraft26.3/Fabric0.19.5 menu is visible and usable. World gameplay has not been
confirmed. The exact signed4028 APK remains immutable in Output.

The phone requested landscape initially. During the approved4028 run, SDL logged
requestedOrientation=7, width320, height480, resizable=false, empty orientation
hint at14:27:24.115 MDT. SDLActivity.setOrientationBis derives SENSOR_PORTRAIT
from that temporary window's aspect ratio and calls the external game Activity.
Android display evidence shows1080x2340 portrait afterward. The user explicitly
wants sideways landscape. RuntimeGameActivity now constrains phone game orientation
requests to SENSOR_LANDSCAPE, allowing either landscape direction. Unknown/Quest
intents retain the original request. The SDL orientation-selection, graphics and native surface code is
unchanged. The launcher and touch editor orientation are unchanged.

PhoneGamepad maps Android Xbox-style events through the existing GameInput/SDL/GLFW
bridge. In a world: left stick moves, right stick looks, A jumps, Y opens inventory,
X swaps offhand, LT uses/places, RT attacks/breaks, LB/RB cycle hotbar, left stick
click holds sprint, right stick click holds sneak, B/Start send Escape, Select sends
Tab. In menus, a stick moves the mouse and A selects; D-pad keys/hat navigate focus
and A then confirms with Enter. B/Start back out. Keyboard/mouse inputs retain the
existing path. Dead zones use the controller's Android motion ranges, with a
minimum threshold. RX/RY fallback and BRAKE/GAS trigger aliases support alternate
Android controller layouts. Overlapping digital/analog holds are coalesced.

A separate scoped ART notification connects successful SDL mouse-mode commands
to CallbackBridge.grabbing for the phone game Activity. SDL's original capture
call/return are preserved, no duplicate GLFW capture callback is invoked, and
Quest/generic SDL contexts keep their original behavior. The recorded source
gap is reproduced by the actual SDL mode API: the phone flag test fails before
this change, while the Quest/generic scope cases pass. All3 pass afterward.

PhoneControllerUi registers an Android InputManager listener while the phone game
Activity lives. An already connected pad hides touch buttons before the first game
frame; connect/change/disconnect callbacks refresh visibility. A keyboard or mouse
alone does not hide the HUD. Removing one of multiple controllers keeps it hidden;
removing the last restores it. Held actions are released on disconnect, focus loss,
pause, mode changes and listener cleanup. Saved touch layouts/preferences are not
modified. The existing phone touch overlay and control editor remain available.

The implementation follows Android's controller source, axis and event interfaces:
https://developer.android.com/games/sdk/game-controller/controller-input
No third-party controller binary, new service, permission or dependency is added.

All changes are guarded to phone game operation; Quest keeps its existing inputs,
orientation requests and lifecycle behavior. Existing36 native libraries, the
corrected35504ed0... shader provider, e088 Java bridge and every asset/resource
must compare byte-identical against4028. The manifest contract must match except
version. No graphics, Vivecraft/OpenXR, account, runtime configuration, hosting,
world/instance/mod, RAM or saved diagnostic setting changes are part of this update.

PhoneControlsTest uses actual Android MotionEvent/KeyEvent inputs, real Activity
orientation/dispatch methods and a real touch View. Its device inventory/callbacks
are synthetic, not physical Xbox hardware. The initial fake-device lookup did not
resolve through Robolectric; those failures are retained separately. A supplied
device lookup now makes that fixture deterministic; production uses Android's
InputDevice.getDevice. No physical controller-support success is claimed from tests.

Build with the existing Gradle project, external signing input, one worker,
1024MiB build heap and384MiB test heap. verify.py checks signature, application ID,
manifest, preserved payloads, focused controls/Play tests and account/runtime/hosting
regressions, then refuses to overwrite any already delivered APK with other bytes.
No new MobileGlues source ZIP is needed:4029 uses the identical4028 provider and
its already delivered LGPL corresponding source.

Installation and one phone landscape/controller test require permission for the
exact signed4029 APK. Before updating, the user must exit a running game normally.
Never uninstall/reset or clear accounts, worlds, instances, mods or touch settings.
No install or phone-setting change is authorized by running these scripts.
