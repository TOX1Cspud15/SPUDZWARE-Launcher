You are building a NEW production-quality desktop application called:

# SPUDZWARE Launcher

This is a premium Minecraft launcher, mod manager, modpack manager, instance manager, and VR Minecraft launcher.

The long-term goal is to create a platform in the same general product category as CurseForge, Prism Launcher, Modrinth App, ATLauncher, and other Minecraft launchers, but with a much more modern SPUDZWARE interface, easier setup, better instance management, excellent VR support, automatic troubleshooting, and a much smoother user experience.

DO NOT simply make a visual clone of CurseForge, Modrinth, Prism Launcher, Minecraft Launcher, or another copyrighted product.

SPUDZWARE must have its own design language, layout, icons, branding, animations, terminology, and user experience.

This must be a REAL WORKING APPLICATION.

Do not create fake buttons, placeholder launch functions, fake download progress, mocked Minecraft installations, or UI-only demonstrations.

Every implemented feature must actually function.

---

# 1. PRIMARY GOAL

Build a launcher that allows a normal user to:

1. Sign into Minecraft.
2. Install Minecraft versions.
3. Create separate Minecraft instances.
4. Install Fabric.
5. Install NeoForge.
6. Install Forge where appropriate.
7. Install Quilt where supported.
8. Browse mods.
9. Install mods.
10. Update mods.
11. Remove mods.
12. Enable/disable mods.
13. Create modpacks.
14. Install modpacks.
15. Import modpacks.
16. Export modpacks.
17. Manage worlds.
18. Manage resource packs.
19. Manage shader packs.
20. Manage screenshots.
21. Manage Java versions.
22. Change RAM allocation.
23. Change JVM arguments.
24. Configure Minecraft settings.
25. Launch Minecraft.
26. Launch Minecraft directly into VR when a compatible VR setup is available.
27. Automatically diagnose common Minecraft/mod problems.
28. Keep every instance completely separated from every other instance.

The experience should feel extremely polished and simple.

A new user should not need to understand:

- Java paths
- `.minecraft`
- Forge installers
- Fabric installers
- JVM arguments
- mod folders
- dependency mods
- version compatibility

SPUDZWARE Launcher should handle as much of this automatically as possible.

---

# 2. APPLICATION TECHNOLOGY

Prefer:

## Desktop

Tauri 2

## Frontend

React
TypeScript
Vite

## Styling

Modern CSS
CSS variables
Reusable design system
GPU-friendly animations

## Backend

Rust through Tauri commands.

Use Rust for:

- filesystem access
- downloads
- hashing
- extraction
- process management
- Minecraft launching
- Java detection
- Java installation
- instance management
- mod management
- logging
- authentication token storage
- update handling

Keep frontend and backend cleanly separated.

Structure the application like a real maintained product.

Do not put the entire project in a handful of giant files.

---

# 3. SPUDZWARE VISUAL IDENTITY

The launcher MUST look extremely good.

UI quality is a priority equal to functionality.

Do NOT make it look like:

- a generic Electron app
- an admin dashboard
- Bootstrap
- Windows Forms
- a school project
- plain rectangular boxes everywhere
- a normal website placed inside a desktop window

It should look like a premium gaming application.

## Main visual style

SPUDZWARE branding:

Near-black background.

Deep charcoal panels.

Dark purple surfaces.

Bright SPUDZWARE purple highlights.

Subtle violet accents.

Small amounts of white for important typography.

Avoid excessive neon.

The UI should look modern, cinematic, smooth, clean, and expensive.

Think:

gaming launcher
premium desktop software
modern GPU-control-panel polish
Steam-level responsiveness
smooth console-style transitions

while still being completely original.

---

# 4. APP WINDOW

Create a custom frameless desktop window.

Top bar:

SPUDZWARE logo

SPUDZWARE Launcher

Current account avatar

Notifications

Downloads

Settings

Minimize

Maximize

Close

Window controls must work properly.

Allow the window to be resized.

Minimum dimensions should prevent the UI from becoming unusable.

Remember previous window size and position.

---

# 5. SIDEBAR

Create a beautiful collapsible left navigation sidebar.

Sections:

Home

Library

Discover

Mods

Modpacks

VR

Servers

Downloads

Screenshots

Settings

At the bottom:

Minecraft account

Launcher version

Connection indicator

Settings button

Sidebar should support collapsed icon-only mode.

Use smooth transitions.

Selected sections should use subtle purple illumination rather than giant solid-color blocks.

---

# 6. HOME SCREEN

Make the Home page visually impressive.

Top section should show:

# Welcome back, [Minecraft Username]

Under it:

Minecraft profile avatar/head.

Current active instance.

Minecraft version.

Mod loader.

Number of installed mods.

Last played.

Total playtime.

Large:

PLAY

button.

If VR mode is available:

PLAY VR

should appear beside it.

---

Below the hero area show:

Recently Played

Installed Instances

Recently Updated Mods

Recommended Mods

Recommended Modpacks

News

VR Status

Download Activity

Storage Usage

Do NOT make everything look like identical dashboard cards.

Use varied layouts and visual hierarchy.

---

# 7. HERO / PLAY PANEL

Create a high-quality central play panel.

Example:

SPUDZWARE SURVIVAL

Minecraft 1.xx.x

Fabric

83 Mods

Shaders Enabled

Last Played: Yesterday

[ PLAY ]

[ PLAY VR ]

[ ••• ]

Include a configurable background image or Minecraft screenshot.

Apply:

subtle gradient
blur
depth
soft lighting
small parallax effects

Do not overanimate.

---

# 8. INSTANCE SYSTEM

Instances are one of the most important features.

Each instance must have its own:

Minecraft version

mod loader

mods

configuration files

worlds

resource packs

shader packs

screenshots

Java version

RAM settings

JVM arguments

Minecraft settings

game directory

Instance examples:

Vanilla Survival

VR Minecraft

CrazyCraft

Performance

SMP

Create Instance button.

---

# 9. CREATE INSTANCE WIZARD

Create an extremely polished wizard.

Step 1:

Choose Minecraft Version

Release
Snapshot
Older Versions

Step 2:

Choose Loader

Vanilla
Fabric
NeoForge
Forge
Quilt

Only show loaders compatible with the selected version.

Step 3:

Instance name.

Step 4:

Optional icon.

Step 5:

Memory configuration.

Recommended automatically.

Step 6:

Create.

Show actual installation progress.

Example:

Creating instance...

Downloading Minecraft files

42%

Installing Fabric

Installing libraries

Verifying files

Complete

Never fake progress.

---

# 10. INSTANCE PAGE

Opening an instance should show a dedicated page.

Header:

Instance icon

Instance name

Minecraft version

Loader

Play

Play VR

Open Folder

•••

Tabs:

Overview

Mods

Worlds

Resource Packs

Shaders

Screenshots

Settings

Logs

---

# 11. MOD BROWSER

Build a full Discover Mods experience.

The layout should look like a premium game storefront.

Include:

search

categories

sort

filters

Minecraft version

loader

featured

popular

recently updated

client-side/server-side compatibility

Each mod card should show:

icon

name

description

author

downloads

supported versions

supported loaders

last updated

Install button

Clicking a mod opens its details page.

---

# 12. MOD DETAIL PAGE

Show:

large icon

name

author

description

screenshots when available

supported loaders

supported Minecraft versions

download count

date updated

dependencies

optional dependencies

version history

Install

Choose Version

Open Website

When the user clicks Install:

Automatically determine the correct version based on the selected Minecraft instance.

Automatically detect required dependencies.

Show:

Installing Sodium...

Dependency required:

Fabric API

[ Install Both ]

This dependency handling must actually work.

---

# 13. MOD SOURCES

Design a provider abstraction.

Example:

ModProvider

SearchMods()

GetMod()

GetVersions()

DownloadVersion()

GetDependencies()

Initially support public/legal APIs such as Modrinth where available.

Allow support for CurseForge API when valid API credentials and permission are available.

Do NOT scrape websites or bypass API restrictions.

Do NOT redistribute mod files against their licenses.

Make the provider architecture expandable so additional platforms can be integrated later.

---

# 14. INSTALLED MOD MANAGER

For each instance show installed mods.

Columns/cards should include:

Icon

Name

Version

Status

Update Available

Loader

Enabled

Actions

Allow:

Enable

Disable

Update

Delete

View Details

Open Config Folder

Open Mod Website

Bulk actions:

Update All

Enable All

Disable All

Remove Selected

---

# 15. MOD COMPATIBILITY CHECKING

Before installing a mod, verify:

Minecraft version

loader

loader version

required dependencies

Java requirements when known

incompatible dependencies

duplicate mods

Do not knowingly install incompatible mod versions.

If there is a conflict, explain it clearly.

Example:

Cannot install Iris 1.x.

Your instance uses Minecraft 1.x.x.

Compatible Iris versions:

1.x.x

[ Install Compatible Version ]

---

# 16. MODPACK SYSTEM

Users should be able to browse and install modpacks.

Show:

Featured

Popular

Adventure

Technology

Magic

Performance

Vanilla+

Multiplayer

VR Compatible

Modpack page:

title

banner

description

screenshots

creator

Minecraft version

loader

mod count

estimated storage

estimated recommended RAM

Install

Installing a modpack should create a new isolated instance.

---

# 17. CREATE YOUR OWN MODPACK

Allow users to create custom modpacks.

Workflow:

Create Instance

Install mods

Configure settings

Add resource packs

Add shader packs

Add configuration files

Then:

Export Modpack

Export should produce a portable archive containing appropriate manifest/configuration information.

Respect mod distribution permissions.

Do not illegally bundle restricted mod files.

---

# 18. IMPORT

Support importing compatible formats where technically/legal possible.

Also support:

Import SPUDZWARE Pack

Drag and drop pack file.

Show a preview:

Pack name

Minecraft version

Loader

Number of mods

Required storage

Then:

IMPORT

---

# 19. VR MODE

VR SUPPORT IS A MAJOR SPUDZWARE FEATURE.

Create a dedicated:

# VR

section.

The goal is to make playing Minecraft VR drastically easier.

Do not hardcode claims that every newest Minecraft version automatically supports VR.

Instead dynamically determine compatible VR solutions and versions.

Use legitimate projects such as Vivecraft or other supported VR methods where appropriate.

Never redistribute copyrighted or restricted files without permission.

---

# 20. VR SETUP WIZARD

The user should see:

SPUDZWARE VR Setup

Detected Headset:

Meta Quest
SteamVR Headset
OpenXR Device
Unknown Headset

Detected VR Runtime:

SteamVR
OpenXR
Oculus/Meta Runtime

Then:

Recommended VR Minecraft Setup

Minecraft Version

VR Mod Version

Required Loader

Required Dependencies

[ INSTALL VR ]

SPUDZWARE should automatically create a dedicated VR instance if desired.

---

# 21. ONE-CLICK PLAY VR

Once setup:

User should be able to click:

PLAY VR

The launcher should:

verify headset/runtime

verify required mods

verify Java

verify instance

verify compatibility

launch the configured VR runtime when necessary

launch Minecraft

If something is missing, explain exactly what needs fixing.

Example:

SteamVR is not currently running.

[ START STEAMVR ]

instead of giving a confusing Java error.

---

# 22. VR STATUS PANEL

Show:

Headset

Connected / Disconnected

Runtime

Controller Status when detectable

Minecraft VR version

VR Mod

Loader

Render Resolution

Recommended Performance Mode

Allow:

VR Performance Profile

Balanced

Quality

Custom

---

# 23. QUEST SUPPORT

Design the architecture so Meta Quest users are clearly supported where technically possible.

Differentiate between:

PCVR through Quest Link / Air Link / Steam Link / similar PCVR solutions

and

standalone headset solutions.

Do not pretend a desktop launcher can directly install or launch unsupported standalone software.

Clearly explain which path the user's hardware supports.

---

# 24. JAVA MANAGER

Minecraft Java management should be almost invisible to normal users.

Detect installed Java runtimes.

Show:

Java 8

Java 17

Java 21

Java 25

etc.

Automatically choose the correct Java version based on the Minecraft instance.

If required Java isn't available, offer:

Install Recommended Java

The launcher should install/manage a private SPUDZWARE Java runtime when licensing permits.

Users can still specify custom Java.

---

# 25. RAM MANAGEMENT

Settings:

Automatic

2 GB

4 GB

6 GB

8 GB

12 GB

16 GB

Custom

Automatically recommend RAM based on:

system memory

mod count

modpack

Minecraft version

Example:

System RAM: 32 GB

Recommended:

8 GB

Never allocate nearly all system RAM.

Show warnings when users choose unsafe values.

---

# 26. PERFORMANCE PROFILES

Offer:

Vanilla

Balanced

High Performance

Maximum Visuals

VR Performance

Allow SPUDZWARE to recommend compatible optimization mods.

Do NOT silently install mods without permission.

Example:

Improve FPS

Recommended:

Sodium

Lithium

FerriteCore

ImmediatelyFast

[ Review ]

[ Install Selected ]

Always validate compatibility first.

---

# 27. SHADERS

Dedicated shader manager.

Browse compatible shader packs where APIs/licenses allow.

Installed shaders.

Enable/disable.

Open shader folder.

Detect Iris/OptiFine or appropriate shader support.

Warn when shader support is unavailable.

---

# 28. RESOURCE PACKS

Dedicated resource-pack manager.

Browse.

Install.

Enable.

Disable.

Reorder.

Update.

Delete.

Open folder.

---

# 29. WORLD MANAGER

Show worlds belonging to the selected instance.

World cards:

thumbnail

world name

game mode

last played

Minecraft version

size

Actions:

Play

Backup

Duplicate

Export

Open Folder

Delete

Before destructive operations:

create optional backup.

---

# 30. AUTOMATIC WORLD BACKUPS

Allow:

Backup every launch

Backup every shutdown

Daily

Manual only

Retention:

5

10

20

Custom

Display backups visually.

Restore should be simple.

---

# 31. SCREENSHOT LIBRARY

Create a beautiful screenshot browser.

Grid view.

Fullscreen preview.

Copy.

Save As.

Delete.

Open Folder.

Show:

instance

date

Minecraft version

Allow screenshots to be used as instance backgrounds.

---

# 32. SERVER SUPPORT

Include a lightweight Servers page.

Users can save:

Server name

IP/domain

Minecraft version

notes

favorite

Instance association

Example:

SPUDZWARE SMP

play.spudzware.net

Use with:

SPUDZWARE SMP Instance

[ PLAY ]

The PLAY action should start Minecraft using the appropriate instance.

Do not implement unauthorized server bypass mechanisms.

---

# 33. DOWNLOAD MANAGER

Downloads should continue while the user navigates around the app.

Top-right download button.

Opening it shows:

Current downloads

queued downloads

completed

failed

speed

ETA

file size

progress

Allow:

Pause when technically safe

Cancel

Retry

Clear Completed

Use concurrency limits.

Do not download the same artifact multiple times unnecessarily.

---

# 34. DOWNLOAD CACHE

Implement a shared cache for:

Minecraft assets

libraries

loader files

mods when permitted

Java downloads

Avoid wasting bandwidth between instances.

Verify downloads using available hashes.

Detect corrupted cache entries.

---

# 35. STORAGE MANAGER

Settings → Storage.

Show:

Minecraft versions

Mods

Modpacks

Worlds

Screenshots

Java runtimes

Caches

Backups

Total Usage

Provide safe:

Clear Cache

Remove Unused Versions

Remove Old Downloads

Never delete worlds/modpacks without clear confirmation.

---

# 36. MINECRAFT LOGIN

Implement proper Microsoft/Minecraft authentication using supported Microsoft authentication methods.

Never ask users to type Microsoft passwords directly into SPUDZWARE.

Use OAuth/device flow/browser authentication as appropriate.

Securely store tokens using operating-system credential/key storage when available.

Support multiple Minecraft accounts.

Account switcher:

avatar

username

ownership status

last used

---

# 37. LAUNCH PROCESS

A real Minecraft launch must:

resolve Minecraft version metadata

resolve libraries

resolve assets

resolve native libraries

determine classpath

determine game directory

determine Java executable

construct JVM arguments

construct Minecraft arguments

include authentication

handle mod-loader launch metadata

spawn Minecraft

capture logs

track process state

record playtime

detect exit code

Never use fake launching behavior.

---

# 38. LOG VIEWER

Provide live Minecraft logs.

Features:

search

pause

auto-scroll

copy

save

filters:

Info

Warning

Error

Crash

SPUDZWARE should recognize common problems and highlight them.

---

# 39. CRASH DOCTOR

This should be a standout feature.

When Minecraft crashes:

DO NOT simply display:

Exit Code 1

Instead analyze:

latest.log

debug.log where available

crash reports

Java errors

mod loader errors

common dependency problems

duplicate mods

wrong versions

missing libraries

RAM failures

GPU-related warnings

Then show:

Minecraft couldn't start.

Likely cause:

Mod conflict

Detected:

Mod A requires Fabric API 0.xx+

Installed:

Fabric API 0.yy

Recommended Fix:

[ UPDATE FABRIC API ]

Other actions:

View Logs

Open Mods

Launch Safe Mode

Copy Diagnostic Report

Do not claim certainty when the diagnosis is uncertain.

Show confidence such as:

Likely

Possible

Unknown

---

# 40. SAFE MODE

When an instance repeatedly crashes:

Offer:

Launch Safe Mode

Safe Mode should temporarily disable optional mods without deleting them.

Allow the user to restore normal mode afterwards.

---

# 41. CONFLICT DETECTION

Before launch, scan for:

duplicate mod IDs

obvious incompatible versions

wrong loader

missing dependencies

mods for wrong Minecraft version

corrupt JAR files

invalid configuration where detectable

Warn the user before wasting time launching.

---

# 42. UPDATE SYSTEM

SPUDZWARE Launcher itself needs an updater.

Check for launcher updates.

Download update.

Verify update integrity.

Install update safely.

Provide release notes.

Never destroy user instances during updates.

Keep user data separate from application files.

---

# 43. NOTIFICATIONS

Small toast notifications.

Examples:

Sodium updated.

Minecraft installation complete.

VR headset connected.

World backup complete.

Mod conflict detected.

Launcher update available.

Avoid annoying constant notifications.

---

# 44. THEME SYSTEM

Default:

SPUDZWARE DARK

Potential future themes:

Midnight

Purple Neon

OLED

Halloween

Christmas

Allow theme structure to be expanded later.

Default must be extremely polished.

---

# 45. MICROINTERACTIONS

Use subtle animations:

hover lighting

button press feedback

progress transitions

panel transitions

download animation

play-button pulse

sidebar animation

modal transitions

loading skeletons

Do not animate everything constantly.

Target smooth 60 FPS interaction.

Respect reduced-motion OS accessibility preference.

---

# 46. BUTTON DESIGN

Primary buttons should feel substantial.

Example:

PLAY

large rounded rectangular button

purple gradient/glow

small play icon

subtle hover lift

subtle lighting movement

Do not make buttons look like basic HTML.

---

# 47. MODAL DESIGN

Use custom in-app dialogs.

Do not rely on ugly browser:

alert()

confirm()

prompt()

unless absolutely necessary for debugging.

All normal interactions must use polished SPUDZWARE dialogs.

---

# 48. EMPTY STATES

Every page should have a designed empty state.

Example:

NO INSTANCES YET

Create your first Minecraft installation.

[ CREATE INSTANCE ]

Do not show blank white space.

---

# 49. LOADING STATES

Use skeleton placeholders and meaningful progress indicators.

Do not freeze the entire UI during downloads or filesystem operations.

Long-running work belongs in async background tasks.

---

# 50. ERROR STATES

Errors should be understandable.

Bad:

Error 0x8003.

Good:

Minecraft files couldn't be downloaded.

The connection to the download server timed out.

[ RETRY ]

[ VIEW DETAILS ]

---

# 51. ACCESSIBILITY

Support:

keyboard navigation

visible focus states

screen-reader labels where practical

text scaling

reduced motion

good contrast

---

# 52. SETTINGS

Categories:

General

Minecraft

Java

Memory

Downloads

Storage

VR

Appearance

Accounts

Privacy

Advanced

About

---

# 53. GENERAL SETTINGS

Options:

Start launcher with Windows

Close launcher after Minecraft starts

Minimize launcher while playing

Keep launcher open

Check updates automatically

Enable notifications

Remember last instance

---

# 54. ADVANCED SETTINGS

Include:

Custom Java

Custom JVM arguments

Concurrent downloads

Download cache

Network timeout

Instance directory

Debug logging

Developer diagnostics

Do not expose confusing advanced options to normal users by default.

---

# 55. PRIVACY

Do not collect telemetry without informing the user.

Any future analytics should be opt-in or clearly disclosed.

Never collect Microsoft passwords.

Do not upload logs automatically without explicit consent.

---

# 56. SECURITY

Use secure token storage.

Validate downloaded archives before extraction.

Protect against ZIP path traversal.

Sanitize filenames.

Verify hashes/signatures where available.

Never execute downloaded arbitrary binaries automatically.

Treat third-party files as untrusted.

Do not disable antivirus/firewall/security software.

---

# 57. FILE LAYOUT

Use something similar to:

SPUDZWARE/

launcher/

instances/

downloads/

cache/

java/

logs/

backups/

settings/

Each instance:

instances/{instance-id}/

.minecraft/

mods/

config/

resourcepacks/

shaderpacks/

saves/

screenshots/

logs/

instance.json

Keep metadata stable and migration-friendly.

---

# 58. DATABASE

Use SQLite for application metadata where appropriate.

Potential tables:

accounts

instances

mods

mod_versions

downloads

play_sessions

servers

settings

backups

notifications

Do not store giant binary files inside SQLite.

---

# 59. SEARCH

Global search accessible near the top.

Search:

Instances

Mods

Modpacks

Servers

Settings

Example:

Ctrl + K

opens:

SPUDZWARE Search

---

# 60. COMMAND PALETTE

Add an optional command palette.

Ctrl + K

Commands:

Launch Instance

Launch VR

Create Instance

Open Mods

Check Updates

Open Minecraft Folder

Open Logs

Settings

This would make the launcher feel exceptionally polished.

---

# 61. FIRST-RUN EXPERIENCE

On first launch:

SPUDZWARE logo animation.

Welcome to SPUDZWARE Launcher.

Buttons:

GET STARTED

Then:

1. Sign into Minecraft
2. Detect Java
3. Detect existing Minecraft installation
4. Detect system RAM
5. Detect VR hardware/runtime
6. Choose storage location
7. Finish

If an existing `.minecraft` installation is found:

Offer:

Import Existing Installation

Do NOT modify/delete the original without permission.

---

# 62. SYSTEM DETECTION

Detect:

Operating system

CPU

GPU

RAM

Storage

Java versions

Minecraft installations

VR runtimes where practical

Graphics vendor

Use this for recommendations.

Do NOT make unsupported hardware assumptions.

---

# 63. EXISTING MINECRAFT IMPORT

Allow users to import:

Worlds

Screenshots

Resource Packs

Shader Packs

Mods

Existing installations

Preview exactly what will be imported before copying anything.

---

# 64. PERFORMANCE

The launcher itself must remain lightweight.

Avoid:

gigantic memory consumption

constant CPU usage

excessive polling

unnecessary network calls

large DOM trees

unoptimized animation loops

Target fast startup and responsive interaction.

---

# 65. OFFLINE BEHAVIOR

Users who have previously authenticated and are legally permitted to launch offline should have reasonable offline behavior where Minecraft authentication rules allow.

Cached instances should remain visible without internet.

Mod browsing can show:

You're offline.

Installed Minecraft versions can still be managed.

Do not bypass ownership/authentication requirements.

---

# 66. ARCHITECTURE

Organize features into services.

Examples:

AuthService

MinecraftService

InstanceService

JavaService

LoaderService

DownloadService

ModService

ModpackService

ProviderService

VRService

WorldService

BackupService

CrashAnalysisService

SettingsService

UpdateService

LoggingService

Do not tightly couple everything to React components.

---

# 67. PROVIDER INTERFACE

Example conceptual interface:

interface ModProvider {
search(...)
getProject(...)
getVersions(...)
getDependencies(...)
download(...)
}

Then providers such as:

ModrinthProvider

CurseForgeProvider

FutureProvider

The launcher should not require rewriting the entire mod system when another provider is added.

---

# 68. VR PROVIDER SYSTEM

Use a similar abstraction.

Example:

VRProvider

detectCompatibility()

getSupportedVersions()

install()

validate()

launchRequirements()

This makes VR implementation expandable.

---

# 69. DESIGN DETAIL

Use premium visual components such as:

frosted/translucent panels sparingly

deep gradients

soft borders

purple accent lighting

high-quality icons

large artwork

beautiful typography

soft shadows

layered surfaces

animated progress bars

smooth scroll behavior

custom scrollbars

Context menus should also follow the SPUDZWARE theme.

---

# 70. HOME BACKGROUND

Create a subtle animated background.

Possible effect:

very dark purple-black gradient

slow-moving blurred purple light

tiny distant particles

extremely subtle grid/noise texture

Do NOT create distracting RGB gamer effects.

Do NOT constantly flash.

---

# 71. SPUDZWARE LOGO

Make a clean placeholder component if the actual logo asset isn't present.

Create a dedicated asset location so I can replace it easily:

assets/branding/spudzware-logo.*

Never hardcode the logo into random components.

---

# 72. UI SCALE

Must look good at:

1920x1080

2560x1440

3840x2160

1366x768

Also handle Windows display scaling.

---

# 73. CONTEXT MENUS

Right-click instance:

Play

Play VR

Edit

Duplicate

Export

Open Folder

Create Backup

Delete

Right-click mod:

Enable

Disable

Update

Open Page

Open Config

Remove

---

# 74. DRAG AND DROP

Support drag/drop where helpful.

Examples:

Drop a mod JAR into an instance.

Drop modpack archive into launcher.

Drop resource pack.

Drop shader pack.

Validate files before installing.

---

# 75. FAVORITES

Users can favorite:

Instances

Mods

Modpacks

Servers

---

# 76. PLAYTIME

Track local playtime per instance.

Show:

Last Played

Total Time

Number of Sessions

Example:

48h 32m

Do not fabricate data.

---

# 77. INSTANCE DUPLICATION

Allow:

Duplicate Instance

Options:

Include Worlds

Include Mods

Include Config

Include Resource Packs

Include Screenshots

Useful for experimenting without breaking a working setup.

---

# 78. SNAPSHOTS

Add instance snapshots.

Before major mod updates:

Create Snapshot

A snapshot records:

mod versions

loader version

Minecraft version

configs where appropriate

Allow restore.

This should make updating heavily modded Minecraft safer.

---

# 79. UPDATE PREVIEW

Before Update All:

Show:

12 updates available.

Sodium
0.x → 0.y

Fabric API
x → y

Iris
x → y

Potential compatibility warnings:

2

Buttons:

UPDATE SAFE ITEMS

REVIEW ALL

Do not blindly update incompatible mods.

---

# 80. VR PROFILE

A VR instance can have additional settings:

VR runtime

resolution scale

performance profile

VR-specific mods

seated/standing preference where supported

controller bindings link/instructions

Do not invent unsupported runtime settings.

Only expose settings actually supported by the VR integration.

---

# 81. SPUDZWARE SMART SETUP

Add:

SMART SETUP

The user selects:

I want:

Best FPS

Best Graphics

VR

Shaders

Modded Survival

Vanilla+

Then SPUDZWARE recommends a configuration.

Example:

VR Performance Setup

Minecraft [supported version]

Fabric

Vivecraft-compatible setup

Sodium

Lithium

FerriteCore

Recommended memory:

6 GB

[ REVIEW ]

[ CREATE INSTANCE ]

Never automatically install a huge list without allowing review.

---

# 82. TROUBLESHOOTER

Create a Troubleshoot button.

Checks:

Minecraft files

Java

RAM

disk space

instance metadata

mod compatibility

loader

authentication state

network

VR runtime

file permissions

Then display:

System Check

✓ Java

✓ Minecraft Files

✓ Authentication

✓ Fabric

⚠ 2 Mod Updates

✕ Missing Dependency

Button:

FIX SELECTED

Only auto-fix safe/reversible problems.

---

# 83. APPLICATION LOGS

Launcher logs should be separate from Minecraft logs.

Provide:

launcher.log

download.log

minecraft launch logs

crash reports

Do not log authentication secrets.

---

# 84. TESTING

Create automated tests where practical.

Especially test:

version comparison

dependency resolution

instance metadata

download verification

archive extraction security

path validation

mod compatibility

configuration parsing

Do not claim something has been tested if it has not been tested.

---

# 85. DEVELOPMENT MODE

Include a developer mode that can be enabled through configuration.

Show:

API responses

download tasks

instance metadata

Minecraft arguments with authentication secrets REDACTED

VR detection details

Java detection

Never expose authentication tokens.

---

# 86. BUILD

Project should build on Windows.

Provide:

README.md

BUILDING.md

ARCHITECTURE.md

CHANGELOG.md

Include exact commands.

For example:

npm install

npm run tauri dev

npm run tauri build

Adjust commands based on the actual final implementation.

---

# 87. RELEASE OUTPUT

At the end, produce:

complete source code

working development build

production Windows installer/build where environment permits

README

build instructions

architecture documentation

known limitations

Do not only return code snippets.

---

# 88. DEVELOPMENT ORDER

DO NOT try to implement the entire platform chaotically at once.

Build in phases.

## Phase 1 — Foundation

Tauri application

SPUDZWARE design system

sidebar

navigation

settings

database

logging

downloads architecture

instance architecture

## Phase 2 — Minecraft Launcher

version metadata

Java detection

Minecraft installation

instance creation

Microsoft authentication

launching

logs

## Phase 3 — Mod Management

Fabric

NeoForge/Forge where supported

provider architecture

Modrinth integration

mod installation

dependency handling

updates

## Phase 4 — Modpacks

browse

install

create

import

export

snapshots

## Phase 5 — VR

VR hardware/runtime detection

VR provider architecture

compatible Minecraft VR setup

one-click VR instance setup

Play VR

VR troubleshooting

## Phase 6 — Polish

Crash Doctor

Smart Setup

world backups

screenshots

storage management

animations

performance

installer

---

# 89. FIRST VERSION SCOPE

The first genuinely usable release should focus on:

Windows 10/11

Minecraft Java Edition

Microsoft authentication

Vanilla

Fabric

NeoForge/Forge where reliably supported

Modrinth browsing

Mods

Instances

Java management

World management

Downloads

Logs

Basic Crash Doctor

VR instance support

Premium SPUDZWARE UI

Do this extremely well before adding twenty experimental features.

---

# 90. IMPORTANT RULES

DO NOT:

fake features

fake downloads

fake Minecraft launches

hardcode one Minecraft version

hardcode one Java version

claim unsupported VR compatibility

scrape services against their terms

steal CurseForge UI/assets

redistribute restricted mods

store passwords

disable security software

delete user worlds unexpectedly

put all code into giant files

replace working systems with placeholder implementations

---

# 91. CODE QUALITY

Use:

strict TypeScript

typed Rust structures

clear error types

async-safe background tasks

structured logs

reusable components

service-based architecture

central configuration

schema migrations

safe filesystem handling

atomic writes for important configuration files

backup-before-migration where appropriate

---

# 92. USER EXPERIENCE PRINCIPLE

The entire philosophy should be:

Minecraft modding without the annoying parts.

A user should be able to go from:

"I want Minecraft VR with mods."

to:

playing Minecraft VR

with the minimum number of confusing steps possible.

SPUDZWARE should handle technical complexity behind the scenes while still giving advanced users full control.

---

# 93. VISUAL QUALITY REQUIREMENT

Do not treat UI polish as something to add at the end.

Build the design system FIRST.

Every page should look intentional.

If a screen currently looks like a generic web dashboard, redesign it.

Use visual hierarchy.

Use whitespace.

Use artwork.

Use icons.

Use responsive layouts.

Use smooth motion.

Use consistent typography.

Use high-quality loading states.

Use beautiful dialogs.

The launcher should look good enough that screenshots of it could be used on the SPUDZWARE website as actual product marketing.

---

# 94. FINAL PRODUCT FEEL

When someone launches this application for the first time, I want the reaction to be:

"Wait... this is a Minecraft launcher?"

It should feel significantly more premium than a basic mod manager.

The main selling points should become:

SPUDZWARE Launcher

Minecraft.
Mods.
Modpacks.
VR.
One Launcher.

---

Start by inspecting the development environment and creating the full project architecture.

Then implement Phase 1 properly.

Continue into the later phases while keeping the project buildable after every meaningful milestone.

Whenever you finish a feature:

compile it

test it

fix errors

verify it

then continue.

Do not leave broken compilation behind while moving onto another feature.

Preserve working code as the project expands.

Create real working functionality rather than visual placeholders.
