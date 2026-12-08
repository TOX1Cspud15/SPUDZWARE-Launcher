# SPUDZWARE ambient audio

Violet Valley (78 seconds) and Quiet Horizon (84 seconds) are original deterministic
ambient synthesizer studies created for this launcher. Five short original UI
chimes are also included. No samples, Mojang music, Minecraft audio downloads or
third-party soundtrack recordings were used.

Reproduce the assets with `python3 scripts/generate_quest_audio.py` (NumPy required).
The default music volume is 25%; UI sounds default to 20%. The engine uses a quiet
master gain, a soft entrance, six-second constant-sum crossfades and a launch fade.
Activity backgrounding, OpenXR focus loss and Android audio focus loss pause playback.

Replace tracks by placing legitimately licensed `.wav`/`.ogg` assets here and
editing `playlist.txt`, one lowercase filename per line. The playlist is bounded
and accepts only local filenames. WAV/OGG assets must remain uncompressed in the
APK for AssetFileDescriptor playback. Credits/license text for replacement assets
belong in this file. No actual Minecraft audio is bundled or copied into exports.

These are development compositions; professional music mastering and headset
listening acceptance remain pending.
