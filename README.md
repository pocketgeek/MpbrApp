# MPBR Calculator

An Android and iOS app that computes Maximum Point Blank Range (MPBR), modeled after
shooterscalculator.com's MPBR tool. Uses a point-mass exterior ballistics
simulator with G1 or G7 drag, and supports altitude / temperature / humidity
atmospheric corrections, full-value crosswind drift, and headwind/tailwind drag effects.

Includes 363 factory ammo presets organized into color-coded categories
(rifle, rimfire, pistol, shotgun) and 135 scope reticles, with a configurable
trajectory table (default 0–500 yd in 50 yd steps, max 2,000 yd). DOPE charts
can be saved to your photos, shared, or printed, optionally with a scope
reticle illustration showing
color-coded holdover callouts — positioned at the bullet's actual 2D location
on the reticle (elevation + crosswind drift) for every range that fits within
the reticle's extent.

## Screenshots

Android screenshots below; the iOS App Store screenshots are in
`iosApp/AppStore/screenshots/`.

<table>
<tr>
<td align="center"><img src="screenshots/Screenshot_20260829-102300.MPBR%20Calculator.png" width="190"><br><em>Main input screen (M80 preset)</em></td>
<td align="center"><img src="screenshots/Screenshot_20260829-102900.MPBR%20Calculator.png" width="190"><br><em>Ammo preset dropdown (rimfire section)</em></td>
<td align="center"><img src="screenshots/Screenshot_20260829-102400.MPBR%20Calculator.png" width="190"><br><em>Reticle picker: Vendor → Reticle → Version</em></td>
</tr>
<tr>
<td align="center"><img src="screenshots/Screenshot_20260829-102401.MPBR%20Calculator.png" width="190"><br><em>SFP reticle selected (Vortex Dead-Hold BDC on a Crossfire II 4-12x44) with the Current Magnification field set to 6× on a 12×-calibrated scope</em></td>
<td align="center"><img src="screenshots/Screenshot_20260829-102402.MPBR%20Calculator.png" width="190"><br><em>Atmosphere and trajectory table settings</em></td>
<td align="center"><img src="screenshots/Screenshot_20260829-102500.MPBR%20Calculator.png" width="190"><br><em>Results: holdover dots rescaled for 6× (half the reticle's 12× calibration), labeled "@ 6×" above the scope circle</em></td>
</tr>
<tr>
<td align="center"><img src="screenshots/Screenshot_20260829-102600.MPBR%20Calculator.png" width="190"><br><em>Trajectory table and Save DOPE Chart</em></td>
<td align="center"><img src="screenshots/DOPE_M80__7_62_51_NATO__20261221_122358.jpg" width="190"><br><em>Exported DOPE chart JPEG</em></td>
<td align="center"><img src="screenshots/DOPE_M80__7_62_51_NATO__20261221_122358_p2.jpg" width="190"><br><em>Page 2 for SFP reticles: holdovers at each magnification</em></td>
</tr>
</table>

## Opening in Android Studio

1. Clone the repository (or unzip a copy) somewhere on your machine.
2. In Android Studio: **File → Open** → pick the `MpbrApp` folder (the one
   containing `settings.gradle.kts`).
3. Android Studio will sync Gradle and download dependencies. First sync
   takes a few minutes.
4. If prompted about a missing Android SDK, accept the offer to install it.
5. Click ▶️ Run.

Tested with Android Studio Meerkat (2024.3) or later. Builds against Android
SDK 37, supports devices from Android 7 (API 24) up.

Build toolchain: Kotlin 2.3.21 · AGP 9.3.2 · Gradle 9.5.0. The Kotlin
Compose compiler plugin (`org.jetbrains.kotlin.plugin.compose`) is now
separate from the Kotlin plugin — required since Kotlin 2.x. Compose
Multiplatform 1.12.2.

## Building the iOS app

Needs a Mac with Xcode. Open `iosApp/iosApp.xcodeproj` and run the `iosApp`
scheme on a simulator. The Xcode build calls Gradle to compile the `shared`
Kotlin framework, so the first build takes a few minutes. Requires iOS 18.5
or later. iOS targets only compile on macOS; on Linux and Windows they're
skipped.

## Tests

```bash
./gradlew :shared:testAndroidHostTest       # any host
./gradlew :shared:iosSimulatorArm64Test     # macOS only, same suite on Kotlin/Native
```

The tests cover the drag tables against published factory velocity tables,
the atmosphere model, unit conversions, input validation, session JSON, that
every ammo preset produces a valid result, and that every reticle draws on the
on-screen card, the DOPE chart and the SFP magnification page.

## What's where

The app is Kotlin Multiplatform + Compose Multiplatform: the solver, the whole
UI and the chart/reticle drawing live in `shared/` and run on both Android and
iOS. `app/` and `iosApp/` are thin platform shells.

```
MpbrApp/
├── settings.gradle.kts          ← root project config
├── build.gradle.kts             ← top-level plugin versions
├── gradle.properties
├── gradle/wrapper/              ← Gradle wrapper jar + properties
├── gradlew, gradlew.bat         ← wrapper launchers
├── shared/                      ← Kotlin Multiplatform module (Android + iOS)
│   ├── build.gradle.kts
│   └── src/
│       ├── commonMain/kotlin/com/example/mpbr/
│       │   ├── Ballistics.kt    ← G1/G7 drag, atmosphere, MPBR solver, ammo + reticle presets
│       │   ├── MpbrScreen.kt    ← the whole Compose UI
│       │   ├── ChartDrawing.kt  ← reticle illustration + DOPE chart drawing
│       │   ├── ChartCanvas.kt   ← small canvas API the drawing code targets
│       │   ├── MpbrPlatform.kt  ← platform interface (storage, save/share/print, sound)
│       │   ├── Sessions.kt      ← session save/load (JSON)
│       │   ├── Fmt.kt           ← locale-independent number formatting
│       │   ├── Gunshot.kt, MpbrIcons.kt
│       ├── androidMain/         ← Android canvas + platform bits
│       ├── iosMain/             ← Skia canvas + iOS platform (Photos, share, print)
│       ├── commonTest/          ← BallisticsTest, SessionsJsonTest
│       ├── androidHostTest/     ← FmtMatchesJavaTest
│       └── iosTest/             ← IosRenderDumpTest
├── app/                         ← Android app shell
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/example/mpbr/
│       │   │   └── MainActivity.kt  ← hosts MpbrScreen; Android storage/save/share/print
│       │   └── res/             ← icons, theme, strings, backup rules, FileProvider paths
│       └── androidTest/         ← RenderDumpTest (drawing regression PNGs)
├── iosApp/                      ← iOS app (Xcode project, no Gradle module)
│   ├── iosApp.xcodeproj
│   ├── iosApp/                  ← iOSApp.swift, Info.plist, icon, privacy manifest
│   ├── iosAppUITests/           ← UI flow test + App Store screenshot capture
│   ├── AppStore/                ← listing copy and screenshots
│   └── upload-testflight.sh
├── upload_to_play.py            ← Play Console closed-testing upload
└── PRIVACY.md                   ← privacy policy
```

The interesting code lives in `Ballistics.kt`, `MpbrScreen.kt` and
`ChartDrawing.kt`; everything else is platform plumbing.

## Default sanity check

App opens with the M80 (7.62×51 NATO) preset at 2231 ft / 70°F / 25% RH
(Parma, ID defaults), 6" vital zone:

- Near zero ≈ 40 yd
- Far zero ≈ 245 yd
- Max ordinate ≈ 3.0" @ 145 yd
- MPBR ≈ 284 yd

These numbers are pinned by the unit test
`BallisticsTest.m80DefaultScenarioMatchesDocumentedNumbers` — if the engine
changes behaviour, that test fails and this section must be updated with it.

## Inputs

**Ammo preset** — 363 factory loads picked via a three-step Type → Caliber →
Load cascade instead of one long scrolling list: pick a category (Rifle
green, Rimfire blue, Pistol amber, Shotgun purple, or Custom), then a caliber
within that category, then the specific load. Selecting a load populates all
bullet and sight fields. Editing a Bullet & Sight field (velocity, BC, weight,
sight height, vital zone) keeps the load selected: each field has a
**Default** button beside it that lights up once the value differs from the
load's and restores it. Switching the G1/G7 drag model does switch to
"Custom", since a load's BC belongs to its own model. With **Custom** selected,
a **Load Name** field names the load for the DOPE chart, its file name and the
session name; left blank, a custom load is "Bubba's Pissin' Hot Loads".

Shotgun notes: smoothbore slug presets use 0.5" sight height (bead) and an 8"
vital zone (deer); sabot presets use 1.5" (scoped rifled barrel). Buckshot
presets model a single pellet's ballistics with a 4" vital zone — useful for
gauging effective range but not pattern spread.

**Reticle** — optional scope reticle for the DOPE chart illustration. Defaults
to "None". Picked in up to three steps, like the ammunition: **Vendor** (the
maker; military sights and other one-offs are under "Other") → **Reticle** (the
reticle type as its maker names it, e.g. EBR-7C) → **Version** (unit and focal
plane, e.g. "MRAD, FFP"). A step with only one answer is filled in for you, so
most reticles take two picks. A version names a particular scope only where the
same reticle really differs between scopes; an SFP reticle's calibrated
magnification shows in the Current Magnification field. Selecting a reticle
also removes the redundant MOA or MIL column from the trajectory table
(whichever unit the reticle doesn't use). Available presets are all real
manufacturer scopes:

**Current Magnification** — appears only when the selected reticle is SFP
(second focal plane) with a known calibrated magnification (the "SFP (N×)"
tag in the table below). SFP subtensions are only physically accurate at
that one calibrated magnification; at any other power a fixed etched mark
subtends a different real-world angle. Defaults to the reticle's calibrated
magnification (edit it to your scope's actual current power) and rescales
where each range's holdover/drift dot lands on the reticle illustration
accordingly — e.g. at half the calibrated magnification, a given holdover
lands at half the distance from center it would at full power. Only the dot
positions move; the printed range/holdover labels next to each dot always
show the true (unscaled) values, and the trajectory table numbers are
unaffected either way — this only changes where the reticle illustration
draws the callouts. FFP reticles and fixed/1× "always accurate" reticles
don't show this field since their subtensions are correct at any/every
magnification. When this field applies, the reticle illustration's title
also prints the magnification it was drawn at (e.g. "Reticle: Vortex
Dead-Hold BDC (MOA, SFP — Crossfire II 4-12x44) @ 6×"), on-screen and in the exported/printed
DOPE chart, so it's never ambiguous which power a saved chart reflects.
SFP reticles also add a second **Holdovers by Magnification** page to the DOPE
chart (see below).

Presets by manufacturer. A preset's name is what the picker says — vendor, reticle and version — and is
what the illustration and the DOPE chart print; the scope its subtensions were taken from is in the
Details column:

| Preset | Unit | Focal plane | Style | Details |
|---|---|---|---|---|
| <img src="screenshots/reticles/84_Aimpoint_PRO_2_MOA_dot.png" width="90"> Aimpoint PRO (2 MOA dot) | MOA | 1× (always accurate) | Red dot | Patrol Rifle Optic — plain 2 MOA dot ("Dot size" on aimpoint.com) |
| <img src="screenshots/reticles/85_Aimpoint_CompM5_2_MOA_dot.png" width="90"> Aimpoint CompM5 (2 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 2 MOA dot ("Dot size" on aimpoint.com) |
| <img src="screenshots/reticles/86_Aimpoint_Micro_T_2_2_MOA_dot.png" width="90"> Aimpoint Micro T-2 (2 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 2 MOA dot ("Dot size" on aimpoint.com) |
| <img src="screenshots/reticles/87_Aimpoint_Micro_H_2_2_MOA_dot.png" width="90"> Aimpoint Micro H-2 (2 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 2 MOA dot (the Micro H-2 is sold with a 2, 4 or 6 MOA dot — aimpoint.com) |
| <img src="screenshots/reticles/88_Aimpoint_Micro_H_2_4_MOA_dot.png" width="90"> Aimpoint Micro H-2 (4 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 4 MOA dot (the Micro H-2 is sold with a 2, 4 or 6 MOA dot — aimpoint.com) |
| <img src="screenshots/reticles/89_Aimpoint_ACRO_P_2_3_5_MOA_dot.png" width="90"> Aimpoint ACRO P-2 (3.5 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 3.5 MOA dot ("Dot size" on aimpoint.com; also sold with 2.5 and 9 MOA dots) |
| <img src="screenshots/reticles/135_Athlon_BDC_600_IR_MOA_SFP_Talos_3_12x40.png" width="90"> Athlon BDC 600 IR (MOA, SFP — Talos 3-12x40) | MOA | SFP (12×) | Athlon BDC 600 | Talos 3-12x40, valid at 12×. 0.3 MOA stadia with 1 MOA drop dots 1.5 / 3.5 / 6.25 / 9.5 MOA below center, the stadia ending at 13.6 MOA; windage hashes at ±2 / ±4 / ±6 MOA (0.8 / 1 / 1.2 MOA tall); 4 MOA stub above center; 0.8 MOA posts with pointed tips. Lettered values from Athlon's BDC 600 IR reticle manual; the stadia's and posts' ends measured from its vector diagram |
| <img src="screenshots/reticles/136_Athlon_BDC_600_IR_MOA_SFP_Talos_4_16x40.png" width="90"> Athlon BDC 600 IR (MOA, SFP — Talos 4-16x40) | MOA | SFP (16×) | Athlon BDC 600 | Talos 4-16x40, valid at 16×. 0.3 MOA stadia with 1 MOA drop dots 1.5 / 3.5 / 6.25 / 9.5 MOA below center, the stadia ending at 13.6 MOA; windage hashes at ±2 / ±4 / ±6 MOA (0.8 / 1 / 1.2 MOA tall); 4 MOA stub above center; 0.8 MOA posts with pointed tips. Lettered values from Athlon's BDC 600 IR reticle manual; the stadia's and posts' ends measured from its vector diagram |
| <img src="screenshots/reticles/137_Athlon_BDC_600_IR_MOA_SFP_Talos_6_24x50.png" width="90"> Athlon BDC 600 IR (MOA, SFP — Talos 6-24x50) | MOA | SFP (18×) | Athlon BDC 600 | Talos 6-24x50, valid at 18× (Athlon's manual: 18×, not the top power). 0.3 MOA stadia with 1 MOA drop dots 1.5 / 3.5 / 6.25 / 9.5 MOA below center, the stadia ending at 13.6 MOA; windage hashes at ±2 / ±4 / ±6 MOA (0.8 / 1 / 1.2 MOA tall); 4 MOA stub above center; 0.8 MOA posts with pointed tips. Lettered values from Athlon's BDC 600 IR reticle manual; the stadia's and posts' ends measured from its vector diagram |
| <img src="screenshots/reticles/02_Burris_Ballistic_E3_MOA_SFP.png" width="90"> Burris Ballistic E3 (MOA, SFP) | MOA | SFP (12×) | Ballistic E3 | Fullfield 3-12×42. Thin vertical (scope top → D=1 MOA stub above center) → thick horizontal bars (±4 MOA gap, ticks at 1/2/3/4 MOA) → BDC marks at 1.49/4.31/7.18 MOA (line widths ±1.5/2.5/3.5 MOA, windage dots ±1.54/2.42/3.38 MOA) → thick bottom post |
| <img src="screenshots/reticles/01_Burris_Plex_MOA_SFP.png" width="90"> Burris Plex (MOA, SFP) | MOA | SFP (8×) | Duplex | Fullfield 2-8×35. Classic duplex: thick tapered posts tapering to short thin center crosshair; gap 0.35 MOA, post half-height 0.93 MOA, extends to ±10.6 MOA. Source: Burris subtension diagram |
| <img src="screenshots/reticles/03_Burris_RT_3_Ballistic_3X_MOA_3.png" width="90"> Burris RT-3 Ballistic 3X (MOA, 3×) | MOA | 3× fixed (always accurate) | Ballistic 3X | Broken circle (300° arc, 60° gap at bottom) + center dot; thin BDC post with crossbar ticks at 6.1/9.5 MOA (400/500 yd, both 1.25 MOA half-width); graduated windage arms out to ±5 MOA, ticked every 1 MOA. Circle/dot size measured proportionally from the diagram (not dimensioned in Burris's own table); crossbar depths, half-widths, and post width read directly off the table. Source: burrisoptics.com/reticles/ballistic-3x (model AR-332) |
| <img src="screenshots/reticles/04_Burris_Ballistic_AR_MIL_SFP.png" width="90"> Burris Ballistic AR (MIL, SFP) | MIL | SFP (6×) | Ballistic 3X | RT-6 1-6×24. Same broken-circle + BDC-post + windage-arm family as the RT-3 above, in mils. Circle: 1.125 mil radius, 0.125 mil center dot (both explicitly dimensioned, unlike RT-3's). BDC crossbars at 0.96/1.77/2.76 mil (300/400/500 yd) with per-row half-widths 0.75/1.25/1.0 mil — unlike RT-3 these are *not* uniform. Windage arms out to ±5 mil, ticked every 1 mil. Reticle renamed "Ballistic 5X" on Burris's current site but same design (confirmed via the diagram's own filename, `ballistic-ar-subtensions.png`). Source: burrisoptics.com/reticles/ballistic-5x |
| <img src="screenshots/reticles/42_Burris_Ballistic_Plex_MOA_SFP_Fullfield_II_3_9x40.png" width="90"> Burris Ballistic Plex (MOA, SFP — Fullfield II 3-9x40) | MOA | SFP (9×) | Burris Ballistic Plex | Fullfield II 3-9x40 (the Droptine of the same size has the same table), valid at 9×. Plex posts with three holdover hashes on the lower stadia at 1.6 / 4.3 / 7.2 MOA and the tip of the bottom post at 10.5 MOA — Burris's 200 / 300 / 400 / 500 yd holds for a standard cartridge zeroed at 100 yd. Thin line 0.31 MOA, posts 0.83 MOA, 7.1 MOA between the side post tips. Numbers as printed in the Fullfield II and Droptine user guides; the hash length is not published (drawn 0.9 MOA). Burris's catalog image prints the first hash as 1.4 MOA |
| <img src="screenshots/reticles/43_Burris_Ballistic_Plex_MOA_SFP_Fullfield_II_3_9x50.png" width="90"> Burris Ballistic Plex (MOA, SFP — Fullfield II 3-9x50) | MOA | SFP (9×) | Burris Ballistic Plex | Fullfield II 3-9x50 (the Droptine of the same size has the same table), valid at 9×. Plex posts with three holdover hashes on the lower stadia at 1.6 / 4.3 / 7.2 MOA and the tip of the bottom post at 10.5 MOA — Burris's 200 / 300 / 400 / 500 yd holds for a standard cartridge zeroed at 100 yd. Thin line 0.29 MOA, posts 0.79 MOA, 6.8 MOA between the side post tips. Numbers as printed in the Fullfield II and Droptine user guides; the hash length is not published (drawn 0.9 MOA). Burris's catalog image prints the first hash as 1.4 MOA |
| <img src="screenshots/reticles/44_Burris_Ballistic_Plex_MOA_SFP_Fullfield_II_4_5_14x42.png" width="90"> Burris Ballistic Plex (MOA, SFP — Fullfield II 4.5-14x42) | MOA | SFP (14×) | Burris Ballistic Plex | Fullfield II 4.5-14x42 (the Droptine of the same size has the same table), valid at 14×. Plex posts with three holdover hashes on the lower stadia at 1.6 / 4.3 / 7.2 MOA and the tip of the bottom post at 10.5 MOA — Burris's 200 / 300 / 400 / 500 yd holds for a standard cartridge zeroed at 100 yd. Thin line 0.19 MOA, posts 0.52 MOA, 6.2 MOA between the side post tips. Numbers as printed in the Fullfield II and Droptine user guides; the hash length is not published (drawn 0.9 MOA). Burris's catalog image prints the first hash as 1.4 MOA |
| <img src="screenshots/reticles/45_Burris_Ballistic_CQ_MIL_prism_3_5.png" width="90"> Burris Ballistic CQ (MIL, prism 3× / 5×) | MIL | fixed prism (always accurate) | Burris Ballistic CQ | AR-332 (3×) and AR-536 (5×) prism sights. Dimensioned by Burris in mils: ring 7 mil inside / 9 mil outside diameter; 2/3 mil center dot (center = 100 yd, lower edge = 200 yd); windage bars and a top bar from 1 to 2.5 mil with 0.75 mil end pieces, 0.2 mil thick; holdover dots at 3.3 / 6.1 / 9.6 / 13.6 MOA (300 / 400 / 500 / 600 yd, 5.56 or 7.62), the last an opening in the ring. Measured from the vector drawing in the AR-536 user guide |
| <img src="screenshots/reticles/46_Burris_Ballistic_CQ_MIL_SFP_MTAC_1_4x24.png" width="90"> Burris Ballistic CQ (MIL, SFP — MTAC 1-4x24) | MIL | SFP (4×) | Burris Ballistic CQ | MTAC 1-4×24, "calibrations for high power" (4×). Dimensioned by Burris in mils: ring 7 mil inside / 9 mil outside diameter; 2/3 mil center dot (center = 100 yd, lower edge = 200 yd); windage bars and a top bar from 1 to 2.5 mil with 0.75 mil end pieces, 0.2 mil thick; holdover dots at 3.3 / 6.1 / 9.6 / 13.6 MOA (300 / 400 / 500 / 600 yd, 5.56 or 7.62), the last an opening in the ring. Measured from the vector drawing in the AR-536 user guide |
| <img src="screenshots/reticles/47_Burris_FastFire_3_3_MOA_dot.png" width="90"> Burris FastFire 3 (3 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 3 MOA dot (the FastFire 3 is sold with a 3 MOA or an 8 MOA dot — burrisoptics.com) |
| <img src="screenshots/reticles/48_Burris_FastFire_3_8_MOA_dot.png" width="90"> Burris FastFire 3 (8 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 8 MOA dot (the FastFire 3 is sold with a 3 MOA or an 8 MOA dot — burrisoptics.com) |
| <img src="screenshots/reticles/05_EOTech_HC1_MOA_SFP.png" width="90"> EOTech HC1 (MOA, SFP) | MOA | SFP (9×) | EOTech HC1 | Vudu 3-9×32. 1.2 MOA center dot, open center (arms start 2 MOA out); short hashes every 2 MOA at 4–10 MOA left/right/up and 4–20 MOA down; arms end in long bars at 12 MOA (left/right/top) and 22 MOA (bottom), plus a long bar at 12 MOA below. Source: EOTech sell sheet EOTKC02 (9× subtension table + artwork) and the HC1 reticle manual |
| <img src="screenshots/reticles/34_EOTech_MD6_MOA_SFP.png" width="90"> EOTech MD6 (MOA, SFP) | MOA | SFP (9×) | EOTech MD6 | Vudu 3-9×32. Thin full crosshair, no center dot; short hashes at 2.5/7.5 MOA, long at every 5 MOA, 1 MOA fine marks over the last 4 MOA before tapered thick posts at 15 MOA (sides) and 30 MOA (bottom); plain top line. Source: EOTech sell sheet EOTKC02 |
| <img src="screenshots/reticles/06_EOTech_MR5_MRAD_FFP.png" width="90"> EOTech MR5 (MRAD, FFP) | MIL | FFP (all mags) | EOTech MR5 tree | Vudu 4-12×36 FFP. 0.2 MRAD dot, open center, 4-segment speed ring (r 1.9 MRAD); numbered stadia 2–8 MRAD with half-MRAD ticks, tapered thick posts from ±8; capped top stub 1–3 MRAD; below center T-cap at 1, crosses at 2–7, cap at 8, half-MRAD dots between; dot tree to row 8, widest at ±4 MRAD. Measured from EOTech's own vector artwork (eotechinc.com product SVG) |
| <img src="screenshots/reticles/35_EOTech_MR5_MRAD_SFP.png" width="90"> EOTech MR5 (MRAD, SFP) | MIL | SFP (9×) | EOTech MR5 tree | Same etched MR5 reticle on the Vudu 3-9×32 SFP, accurate at 9×. Source: EOTech sell sheet EOTKC02 |
| <img src="screenshots/reticles/90_EOTech_HWS_1_MOA_dot_68_MOA_ring.png" width="90"> EOTech HWS (1 MOA dot / 68 MOA ring) | MOA | 1× (always accurate) | EOTech HWS | Holographic weapon sights with the "0 reticle" (EXPS, XPS, 512, 552 families): 68 MOA ring with quadrant ticks and a 1 MOA dot — the two sizes EOTech publishes; line weight and tick size are not published and are drawn schematically. EOTech's example (.223, 62 gr, 2900 fps): dot = 50 / 200 yd, bottom of the ring = 7 yd |
| <img src="screenshots/reticles/09_German_ZB26_ZB30_AA_Spider_Sight_MOA_1.png" width="90"> German ZB26/ZB30 AA Spider Sight (MOA, 1×) | MOA | 1× (always accurate) | Spider Sight | Outer ring + 4 crosshair spokes + small center ring + beads on all 4 spokes at ~45% radius + 4 diagonal tick marks at 45° on outer ring. Outer ring ≈ 370 MOA (7.92mm at 775 m/s, 300 km/h aircraft). Values estimated from physics and product photos — source document not located. Source: IMA/Aubrey product photos |
| <img src="screenshots/reticles/07_Firefield_Circle_Dot_MOA_SFP.png" width="90"> Firefield Circle Dot (MOA, SFP) | MOA | SFP (6×) | Firefield Circle Dot | RapidStrike 1-6×24. Ring open at the bottom (8.75 MOA across its centerline, 5.73 MOA opening = 18" IPSC target at 300 yd) + 1.34 MOA center dot (0–200 yd); thin post whose tip in the opening is the 300-yd hold; three hashes at 6.6/10.1/14.7 MOA for 400/500/600 yd, each one IPSC shoulder width wide at its range; thick bottom post. Measured from the vector diagram in the FF13070K user manual pp.11–12 |
| <img src="screenshots/reticles/08_Firefield_CR1_MOA_SFP.png" width="90"> Firefield CR1 (MOA, SFP) | MOA | SFP (10×) | Firefield Circle Dot | RapidStrike 1-10×24. Same etched design as the 1-6×24 Circle Dot, with the same MOA values at 10×: ring open at the bottom (5.73 MOA opening = 18" IPSC target at 300 yd) + 1.34 MOA center dot (0–200 yd); post tip in the opening is the 300-yd hold; hashes at 6.6/10.1/14.7 MOA for 400/500/600 yd; thick bottom post. Measured from the vector diagram in the FF13075 user manual p.14 |
| <img src="screenshots/reticles/12_Holosun_507_COMP_2_MOA_dot_8_20_32_MOA_rings.png" width="90"> Holosun 507 COMP (2 MOA dot / 8-20-32 MOA rings) | MOA | 1× (always accurate) | Circle-dot | Three concentric rings at 8/20/32 MOA + 2 MOA center dot; cardinal tick marks on outermost ring. CRS lets shooter select any single ring or combine all three |
| <img src="screenshots/reticles/13_Holosun_507_COMP_32_MOA_ring_only.png" width="90"> Holosun 507 COMP (32 MOA ring only) | MOA | 1× (always accurate) | Circle-dot | 32 MOA ring only, no center dot; cardinal tick marks at 12/3/6/9 o'clock |
| <img src="screenshots/reticles/14_Holosun_507K_2_MOA_dot_32_MOA_ring.png" width="90"> Holosun 507K (2 MOA dot / 32 MOA ring) | MOA | 1× (always accurate) | Circle-dot | 32 MOA ring + 2 MOA center dot; cardinal tick marks at 12/3/6/9 o'clock |
| <img src="screenshots/reticles/15_Holosun_507K_32_MOA_ring_only.png" width="90"> Holosun 507K (32 MOA ring only) | MOA | 1× (always accurate) | Circle-dot | 32 MOA ring only, no center dot; cardinal tick marks at 12/3/6/9 o'clock |
| <img src="screenshots/reticles/10_Holosun_510C_2_MOA_dot_65_MOA_ring.png" width="90"> Holosun 510C (2 MOA dot / 65 MOA ring) | MOA | 1× (always accurate) | Circle-dot | 65 MOA ring + 2 MOA center dot + cardinal tick marks at 12/3/6/9 o'clock |
| <img src="screenshots/reticles/11_Holosun_510C_65_MOA_ring_only.png" width="90"> Holosun 510C (65 MOA ring only) | MOA | 1× (always accurate) | Circle-dot | 65 MOA ring only, no center dot; cardinal tick marks at 12/3/6/9 o'clock |
| <img src="screenshots/reticles/16_Leupold_MOA_Ring_MOA_SFP.png" width="90"> Leupold MOA-Ring (MOA, SFP) | MOA | SFP (4×) | Ring BDC | VX-Freedom 1.5-4×20. 40 MOA ring + 3.4 MOA center circle + full crosshair; lead/windage tick marks at ±6.5 and ±13.0 MOA on H arm; fine BDC ticks at 5 MOA spacing (5–35 MOA); tapered thick post from 40 MOA (4.5 MOA wide) to scope edge (8.9 MOA wide). Source: Leupold MOA-Ring reticle diagram (2021) |
| <img src="screenshots/reticles/49_Leupold_Duplex_MOA_SFP_VX_Freedom_2_7x.png" width="90"> Leupold Duplex (MOA, SFP — VX-Freedom 2-7x) | MOA | SFP (7×) | Leupold Duplex | VX-Freedom 2-7x row of Leupold's Duplex spec sheet (leupold.com, ©2021), valid at 7×: heavy line 1 MOA, thin line 0.3 MOA, thin opening 7.6 MOA from post tip to post tip. Four posts that taper to the thin crosshair; the post tips are the only hold points. The illustration is a close-up of the center |
| <img src="screenshots/reticles/50_Leupold_Duplex_MOA_SFP_VX_Freedom_3_9x.png" width="90"> Leupold Duplex (MOA, SFP — VX-Freedom 3-9x) | MOA | SFP (9×) | Leupold Duplex | VX-Freedom 3-9x row of Leupold's Duplex spec sheet (leupold.com, ©2021), valid at 9×: heavy line 0.8 MOA, thin line 0.3 MOA, thin opening 5.9 MOA from post tip to post tip. Four posts that taper to the thin crosshair; the post tips are the only hold points. The illustration is a close-up of the center |
| <img src="screenshots/reticles/51_Leupold_Duplex_MOA_SFP_VX_Freedom_4_12x.png" width="90"> Leupold Duplex (MOA, SFP — VX-Freedom 4-12x) | MOA | SFP (12×) | Leupold Duplex | VX-Freedom 4-12x row of Leupold's Duplex spec sheet (leupold.com, ©2021), valid at 12×: heavy line 0.6 MOA, thin line 0.2 MOA, thin opening 4.4 MOA from post tip to post tip. Four posts that taper to the thin crosshair; the post tips are the only hold points. The illustration is a close-up of the center |
| <img src="screenshots/reticles/52_Leupold_Duplex_MOA_SFP_VX_3HD_3_5_10x.png" width="90"> Leupold Duplex (MOA, SFP — VX-3HD 3.5-10x) | MOA | SFP (10×) | Leupold Duplex | VX-3HD 3.5-10x row of Leupold's Duplex spec sheet (leupold.com, ©2021), valid at 10×: heavy line 0.7 MOA, thin line 0.2 MOA, thin opening 5.1 MOA from post tip to post tip. Four posts that taper to the thin crosshair; the post tips are the only hold points. The illustration is a close-up of the center |
| <img src="screenshots/reticles/53_Leupold_Duplex_MOA_SFP_VX_3HD_4_5_14x.png" width="90"> Leupold Duplex (MOA, SFP — VX-3HD 4.5-14x) | MOA | SFP (14×) | Leupold Duplex | VX-3HD 4.5-14x row of Leupold's Duplex spec sheet (leupold.com, ©2021), valid at 14×: heavy line 0.5 MOA, thin line 0.2 MOA, thin opening 5.3 MOA from post tip to post tip. Four posts that taper to the thin crosshair; the post tips are the only hold points. The illustration is a close-up of the center |
| <img src="screenshots/reticles/54_Leupold_Hunt_Plex_MOA_SFP_VX_Freedom_2_7x.png" width="90"> Leupold Hunt-Plex (MOA, SFP — VX-Freedom 2-7x) | MOA | SFP (7×) | Leupold Hunt-Plex | VX-Freedom 2-7x row of Leupold's Hunt-Plex spec sheet (leupold.com, ©2024), valid at 7×: heavy line 2.3 MOA, thin line 0.4 MOA, 19.8 MOA between the left and right post tips. Wedge posts on the left, right and bottom, plain thin line to the top; the bottom post's tip is not dimensioned and is drawn as far out as the side ones, as on the sheet |
| <img src="screenshots/reticles/55_Leupold_Hunt_Plex_MOA_SFP_VX_Freedom_3_9x.png" width="90"> Leupold Hunt-Plex (MOA, SFP — VX-Freedom 3-9x) | MOA | SFP (9×) | Leupold Hunt-Plex | VX-Freedom 3-9x row of Leupold's Hunt-Plex spec sheet (leupold.com, ©2024), valid at 9×: heavy line 1.7 MOA, thin line 0.3 MOA, 15 MOA between the left and right post tips. Wedge posts on the left, right and bottom, plain thin line to the top; the bottom post's tip is not dimensioned and is drawn as far out as the side ones, as on the sheet |
| <img src="screenshots/reticles/56_Leupold_Hunt_Plex_MOA_SFP_VX_Freedom_4_12x.png" width="90"> Leupold Hunt-Plex (MOA, SFP — VX-Freedom 4-12x) | MOA | SFP (12×) | Leupold Hunt-Plex | VX-Freedom 4-12x row of Leupold's Hunt-Plex spec sheet (leupold.com, ©2024), valid at 12×: heavy line 1.3 MOA, thin line 0.3 MOA, 11.6 MOA between the left and right post tips. Wedge posts on the left, right and bottom, plain thin line to the top; the bottom post's tip is not dimensioned and is drawn as far out as the side ones, as on the sheet |
| <img src="screenshots/reticles/57_Leupold_Tri_MOA_MOA_SFP_VX_Freedom_3_9x40.png" width="90"> Leupold Tri-MOA (MOA, SFP — VX-Freedom 3-9x40) | MOA | SFP (9×) | Leupold Tri-MOA | VX-Freedom 3-9x40. 1 MOA hashes out to 9 MOA on the left, right and bottom stadia (2 MOA long at 5 MOA, 1 MOA otherwise), 1 MOA heavy posts from 10 MOA on all four arms, 0.2 MOA lines, no hashes on the top arm. Leupold gives one set of MOA values for the VX-Freedom 3-9x40, 4-12x40 and 6-18x40, each valid at its own highest power — this preset is the 9× one. Measured from the vector artwork of Leupold's Tri-MOA spec sheet |
| <img src="screenshots/reticles/58_Leupold_Tri_MOA_MOA_SFP_VX_Freedom_4_12x40.png" width="90"> Leupold Tri-MOA (MOA, SFP — VX-Freedom 4-12x40) | MOA | SFP (12×) | Leupold Tri-MOA | VX-Freedom 4-12x40. 1 MOA hashes out to 9 MOA on the left, right and bottom stadia (2 MOA long at 5 MOA, 1 MOA otherwise), 1 MOA heavy posts from 10 MOA on all four arms, 0.2 MOA lines, no hashes on the top arm. Leupold gives one set of MOA values for the VX-Freedom 3-9x40, 4-12x40 and 6-18x40, each valid at its own highest power — this preset is the 12× one. Measured from the vector artwork of Leupold's Tri-MOA spec sheet |
| <img src="screenshots/reticles/59_Leupold_Tri_MOA_MOA_SFP_VX_Freedom_6_18x40.png" width="90"> Leupold Tri-MOA (MOA, SFP — VX-Freedom 6-18x40) | MOA | SFP (18×) | Leupold Tri-MOA | VX-Freedom 6-18x40. 1 MOA hashes out to 9 MOA on the left, right and bottom stadia (2 MOA long at 5 MOA, 1 MOA otherwise), 1 MOA heavy posts from 10 MOA on all four arms, 0.2 MOA lines, no hashes on the top arm. Leupold gives one set of MOA values for the VX-Freedom 3-9x40, 4-12x40 and 6-18x40, each valid at its own highest power — this preset is the 18× one. Measured from the vector artwork of Leupold's Tri-MOA spec sheet |
| <img src="screenshots/reticles/60_Leupold_Wind_Plex_MOA_SFP_VX_3HD_4_5_14x40.png" width="90"> Leupold Wind-Plex (MOA, SFP — VX-3HD 4.5-14x40) | MOA | SFP (14×) | Leupold Wind-Plex | VX-3HD 4.5-14x40. Wind hashes on the horizontal stadia only: every 1 MOA out to 10 MOA, 2 MOA tall at 5 and 10, 1 MOA otherwise; 1 MOA heavy posts from 10 MOA on all four arms, 0.2 MOA lines. Valid at 14× (the scope's highest power). Measured from the vector artwork of Leupold's Wind-Plex spec sheet (©2021, headed "VX-5HD, VX-3HD") |
| <img src="screenshots/reticles/61_Leupold_Wind_Plex_MOA_SFP_VX_5HD_3_15x44.png" width="90"> Leupold Wind-Plex (MOA, SFP — VX-5HD 3-15x44) | MOA | SFP (15×) | Leupold Wind-Plex | VX-5HD 3-15x44. Wind hashes on the horizontal stadia only: every 1 MOA out to 10 MOA, 2 MOA tall at 5 and 10, 1 MOA otherwise; 1 MOA heavy posts from 10 MOA on all four arms, 0.2 MOA lines. Valid at 15× (the scope's highest power). Measured from the vector artwork of Leupold's Wind-Plex spec sheet (©2021, headed "VX-5HD, VX-3HD") |
| <img src="screenshots/reticles/121_Leupold_Boone_Crockett_MOA_SFP_VX_3HD_4_5_14x40.png" width="90"> Leupold Boone & Crockett (MOA, SFP — VX-3HD 4.5-14x40) | MOA | SFP (14×) | Leupold Boone & Crockett | VX-3HD 4.5-14x40, valid at 14×. Plex posts (0.7 MOA heavy, 0.2 MOA fine lines) with two wedge-shaped holdover bars 2.2 and 4.8 MOA below center (reaching 2.2 and 3.0 MOA either side — Leupold's 10 mph wind marks), a tick at 6.3 MOA and the tip of the bottom post at 7.8 MOA. Printed values from Leupold's Boone & Crockett spec sheet; the side and top post tips (2.5 MOA) are measured from its vector drawing, Leupold does not dimension them |
| <img src="screenshots/reticles/122_Leupold_Boone_Crockett_MOA_SFP_VX_5HD_3_15x44.png" width="90"> Leupold Boone & Crockett (MOA, SFP — VX-5HD 3-15x44) | MOA | SFP (15×) | Leupold Boone & Crockett | VX-5HD 3-15x44, valid at 15×. Plex posts (0.7 MOA heavy, 0.2 MOA fine lines) with two wedge-shaped holdover bars 2.2 and 4.8 MOA below center (reaching 2.2 and 3.0 MOA either side — Leupold's 10 mph wind marks), a tick at 6.3 MOA and the tip of the bottom post at 7.8 MOA. Printed values from Leupold's Boone & Crockett spec sheet; the side and top post tips (2.5 MOA) are measured from its vector drawing, Leupold does not dimension them |
| <img src="screenshots/reticles/123_Leupold_TMR_MIL_FFP.png" width="90"> Leupold TMR (MIL, FFP) | MIL | FFP (all mags) | Leupold TMR | FFP TMR (MK) of the Mark 5HD and Mark 4HD. Open center (0.10 mil aperture); on every arm a fine .05 mil line to 5 mil with hashes every 0.5 mil (0.2 mil at the halves, 0.4 mil at whole mils) and 0.2 mil ticks from 4 to 5; a medium 0.20 mil line from 5 to 10 with a hash at every mil; heavy 0.40 mil lines from 10 mil out, hashed every 2.5 mil and numbered at 10 / 20 / 30. Measured from the vector detail drawings of Leupold's FFP TMR (MK) spec sheet, which match its printed values. The illustration shows the inner 11 mil |
| <img src="screenshots/reticles/91_Nightforce_MOAR_MOA_FFP_30_MOA_scale.png" width="90"> Nightforce MOAR (MOA, FFP — 30 MOA scale) | MOA | FFP (all mags) | Nightforce MOAR | ATACR 4-16×42 F1 and SHV 4-14×50 F1. Floating 2 × 2 MOA center cross; 1 MOA hashes numbered at the 10s — 20 MOA of windage scale either side, 30 MOA of elevation scale below, 10 MOA above; pointed 1.72 MOA posts 1 MOA beyond the scales on the left, right and bottom. Measured from the vector diagram of Nightforce's MOAR reticle sheet (2026), which matches its printed table; the first focal plane sheet (2017) prints the same table |
| <img src="screenshots/reticles/92_Nightforce_MOAR_MOA_FFP_20_MOA_scale.png" width="90"> Nightforce MOAR (MOA, FFP — 20 MOA scale) | MOA | FFP (all mags) | Nightforce MOAR | ATACR 5-25×56 F1 and B.E.A.S.T. 5-25×56 F1. Floating 2 × 2 MOA center cross; 1 MOA hashes numbered at the 10s — 20 MOA of windage scale either side, 20 MOA of elevation scale below, 10 MOA above; pointed 1.72 MOA posts 1 MOA beyond the scales on the left, right and bottom. Measured from the vector diagram of Nightforce's MOAR reticle sheet (2026), which matches its printed table; the first focal plane sheet (2017) prints the same table |
| <img src="screenshots/reticles/93_Nightforce_MOAR_MOA_SFP_NXS_2_5_10x42.png" width="90"> Nightforce MOAR (MOA, SFP — NXS 2.5-10x42) | MOA | SFP (10×) | Nightforce MOAR | NXS 2.5-10x42, calibrated at 10×. Floating 2 × 2 MOA center cross; 1 MOA hashes numbered at the 10s — 20 MOA of windage scale either side, 30 MOA of elevation scale below, 10 MOA above; pointed 0.75 MOA posts 1 MOA beyond the scales on the left, right and bottom. Measured from the vector diagram of Nightforce's MOAR reticle sheet (2026), which matches its printed table |
| <img src="screenshots/reticles/94_Nightforce_MOAR_MOA_SFP_NXS_3_5_15x50.png" width="90"> Nightforce MOAR (MOA, SFP — NXS 3.5-15x50) | MOA | SFP (15×) | Nightforce MOAR | NXS 3.5-15x50, calibrated at 15×. Floating 2 × 2 MOA center cross; 1 MOA hashes numbered at the 10s — 20 MOA of windage scale either side, 30 MOA of elevation scale below, 10 MOA above; pointed 1.72 MOA posts 1 MOA beyond the scales on the left, right and bottom. Measured from the vector diagram of Nightforce's MOAR reticle sheet (2026), which matches its printed table |
| <img src="screenshots/reticles/95_Nightforce_MOAR_MOA_SFP_ATACR_5_25x56.png" width="90"> Nightforce MOAR (MOA, SFP — ATACR 5-25x56) | MOA | SFP (25×) | Nightforce MOAR | ATACR 5-25x56, calibrated at 25×. Floating 2 × 2 MOA center cross; 1 MOA hashes numbered at the 10s — 20 MOA of windage scale either side, 20 MOA of elevation scale below, 10 MOA above; pointed 1.72 MOA posts 1 MOA beyond the scales on the left, right and bottom. Measured from the vector diagram of Nightforce's MOAR reticle sheet (2026), which matches its printed table |
| <img src="screenshots/reticles/124_Nightforce_MIL_C_MIL_FFP.png" width="90"> Nightforce MIL-C (MIL, FFP) | MIL | FFP (all mags) | Nightforce MIL-C | ATACR, NX8 and NX6 F1 scopes. 0.05 mil center dot; a tick every 0.2 mil (alternating sides) and a 0.6 mil hash at every whole mil, numbered — 5 mil of windage scale either side, 5 mil above and the elevation scale running on below; pointed hollow posts from 5.2 mil left and right; a 2 mil ranging scale in 0.1 mil ticks below right of center. Measured from the vector diagram of Nightforce's MIL-C reticle sheet (2026), which matches its printed table. The lower end of the elevation scale is outside the view and was not measured |
| <img src="screenshots/reticles/96_Nikon_BDC_MOA_SFP_2_7x32.png" width="90"> Nikon BDC (MOA, SFP — 2-7x32) | MOA | SFP (7×) | Nikon BDC | 2-7x32 models (PROSTAFF / Buckmasters II family), values at 7×. Four open circles on the lower stadia, centered 2.00 / 4.50 / 7.00 / 11.00 in at 100 yd below the crosshair (1.91 / 4.30 / 6.68 / 10.50 MOA), 2 in across, and the tip of the bottom post at 15.00 in (14.32 MOA); square posts left and right 10 in apart, plain thin line to the top. Nikon's own table (inches at 100 yd), converted; its loads: ~2800 fps zeroed at 100 yd → 200 / 300 / 400 / 500 yd, ~3000 fps zeroed at 200 yd → 300 / 400 / 500 / 600 yd |
| <img src="screenshots/reticles/97_Nikon_BDC_MOA_SFP_3_9x40.png" width="90"> Nikon BDC (MOA, SFP — 3-9x40) | MOA | SFP (9×) | Nikon BDC | 3-9x40 models (PROSTAFF / Buckmasters II family), values at 9×. Four open circles on the lower stadia, centered 2.00 / 4.50 / 7.00 / 11.00 in at 100 yd below the crosshair (1.91 / 4.30 / 6.68 / 10.50 MOA), 2 in across, and the tip of the bottom post at 15.00 in (14.32 MOA); square posts left and right 8 in apart, plain thin line to the top. Nikon's own table (inches at 100 yd), converted; its loads: ~2800 fps zeroed at 100 yd → 200 / 300 / 400 / 500 yd, ~3000 fps zeroed at 200 yd → 300 / 400 / 500 / 600 yd |
| <img src="screenshots/reticles/98_Nikon_BDC_MOA_SFP_4_12x40.png" width="90"> Nikon BDC (MOA, SFP — 4-12x40) | MOA | SFP (12×) | Nikon BDC | 4-12x40 models (PROSTAFF / Buckmasters II family), values at 12×. Four open circles on the lower stadia, centered 2.00 / 4.50 / 7.00 / 11.00 in at 100 yd below the crosshair (1.91 / 4.30 / 6.68 / 10.50 MOA), 2 in across, and the tip of the bottom post at 15.00 in (14.32 MOA); square posts left and right 6 in apart, plain thin line to the top. Nikon's own table (inches at 100 yd), converted; its loads: ~2800 fps zeroed at 100 yd → 200 / 300 / 400 / 500 yd, ~3000 fps zeroed at 200 yd → 300 / 400 / 500 / 600 yd |
| <img src="screenshots/reticles/99_Nikon_BDC_MOA_SFP_4_16x42.png" width="90"> Nikon BDC (MOA, SFP — 4-16x42) | MOA | SFP (16×) | Nikon BDC | 4-16x42 models (PROSTAFF / Buckmasters II family), values at 16×. Four open circles on the lower stadia, centered 2.00 / 4.50 / 7.00 / 11.00 in at 100 yd below the crosshair (1.91 / 4.30 / 6.68 / 10.50 MOA), 2 in across, and the tip of the bottom post at 15.00 in (14.32 MOA); square posts left and right 4 in apart, plain thin line to the top. Nikon's own table (inches at 100 yd), converted; its loads: ~2800 fps zeroed at 100 yd → 200 / 300 / 400 / 500 yd, ~3000 fps zeroed at 200 yd → 300 / 400 / 500 / 600 yd |
| <img src="screenshots/reticles/100_Nikon_Nikoplex_MOA_SFP_PROSTAFF_P3_3_9x40.png" width="90"> Nikon Nikoplex (MOA, SFP — PROSTAFF P3 3-9x40) | MOA | SFP (9×) | Nikon Nikoplex | PROSTAFF P3 3-9x40, values at 9×. Four posts with chamfered tips: post 0.86 in, thin line 0.22 in, 7.92 in between the side post tips at 100 yd (0.82 / 0.21 / 7.56 MOA) — Nikon's table. The illustration is a close-up of the center |
| <img src="screenshots/reticles/101_Nikon_Nikoplex_MOA_SFP_PROSTAFF_P3_4_12x40.png" width="90"> Nikon Nikoplex (MOA, SFP — PROSTAFF P3 4-12x40) | MOA | SFP (12×) | Nikon Nikoplex | PROSTAFF P3 4-12x40, values at 12×. Four posts with chamfered tips: post 0.65 in, thin line 0.17 in, 5.94 in between the side post tips at 100 yd (0.62 / 0.16 / 5.67 MOA) — Nikon's table. The illustration is a close-up of the center |
| <img src="screenshots/reticles/125_Nikon_BDC_600_MOA_SFP_P_TACTICAL_223_3_9x40.png" width="90"> Nikon BDC 600 (MOA, SFP — P-TACTICAL .223 3-9x40) | MOA | SFP (9×) | Nikon BDC 600 | P-TACTICAL .223 3-9x40, values at 9×. Small open circles at 200 / 300 / 400 / 500 / 600 yd (1.50 / 3.75 / 6.50 / 10.25 / 14.75 in at 100 yd below the crosshair) with hash marks at the 50 yd steps between them, post tip at 17.00 in; square side posts 8.00 in apart. Nikon's table (inches at 100 yd), converted to MOA; Nikon's load: .223 Rem 55 gr at 3240 fps, 100 yd zero |
| <img src="screenshots/reticles/126_Nikon_BDC_600_MOA_SFP_P_TACTICAL_223_4_12x40.png" width="90"> Nikon BDC 600 (MOA, SFP — P-TACTICAL .223 4-12x40) | MOA | SFP (12×) | Nikon BDC 600 | P-TACTICAL .223 4-12x40, values at 12×. Small open circles at 200 / 300 / 400 / 500 / 600 yd (1.50 / 3.75 / 6.50 / 10.25 / 14.75 in at 100 yd below the crosshair) with hash marks at the 50 yd steps between them, post tip at 17.00 in; square side posts 8.00 in apart. Nikon's table (inches at 100 yd), converted to MOA; Nikon's load: .223 Rem 55 gr at 3240 fps, 100 yd zero |
| <img src="screenshots/reticles/37_Primary_Arms_ACSS_CQB_M5_5_56_MOA_2.png" width="90"> Primary Arms ACSS CQB-M5 5.56 (MOA, 2×) | MOA | 2× fixed (always accurate) | ACSS CQB-M5 | GLx 2X Prism. Thick horseshoe (12.1–16.6 MOA radius, open at bottom; outer edge = 8.6 mph lead) around a 2.9 MOA wide chevron (tip = 50/200 yd zero, leg bottoms = 300 yd); BDC dots at 5.0/8.6 MOA (400/500 yd); ranging bars at 20.0/25.6/28.9 MOA (base bar at 42.3 MOA, off-view). Measured from the GLx 2X reticle manual artwork, scaled by the 18" ranging bars |
| <img src="screenshots/reticles/134_Primary_Arms_ACSS_Raptor_5_56_MOA_3.png" width="90"> Primary Arms ACSS Raptor 5.56 (MOA, 3×) | MOA | 3× fixed (always accurate) | ACSS Raptor | SLx 3x MicroPrism, yard version. Thick horseshoe (13.6–17.1 MOA radius, open at the bottom) centered on the tip of a 5.7 MOA wide chevron (tip = 100 yd zero, base = 18 in at 300 yd); 0.4 MOA stadia with hashes 6.0 / 9.6 / 14.2 MOA below the tip (400 / 500 / 600 yd, each 18 in wide at its range) and 5 / 10 mph wind dots. Primary Arms publishes no subtension table: every value is measured from the vector artwork of its reticle manual, scaled by the 18 in ranging marks (all four agree to 0.5%) |
| <img src="screenshots/reticles/17_SIG_Sauer_BDC1_MOA_SFP.png" width="90"> SIG Sauer BDC1 (MOA, SFP) | MOA | SFP (4×) | BDC | Tango SPR 1-4×24. Thick H posts at ±10 MOA; holdover marks at 3.75/6.50/9.50/14.50 MOA; thin crosshair with 0.25 MOA ticks. Source: Tango SPR manual p.16 |
| <img src="screenshots/reticles/18_SIG_Sauer_FL_4_MOA_SFP.png" width="90"> SIG Sauer FL-4 (MOA, SFP) | MOA | SFP (4×) | FL-4 | Tango SPR 1-4×24. Thin crosshair with two filled horizontal reference triangles per side at ±3.13/±5.95 MOA, plus plain hashes at ±9.37/±13.48 MOA (9.37 was missing until a 400 DPI re-check of the manual); lower BDC stadia at 2.86/3.44/4.30/5.73 MOA with 0.75 MOA half-widths; lower post to 20.22 MOA with 15° included tip angle. Open outlines in the source diagram are dimensional callouts, not reticle artwork. Source: Tango-SPR manual (25SIG3843_TANGO-SPR_Manual_7405579-01_R11.pdf) p.17 |
| <img src="screenshots/reticles/19_SIG_Sauer_Milling_2_0_MRAD_FFP.png" width="90"> SIG Sauer Milling 2.0 (MRAD, FFP) | MIL | FFP (all mags) | SIG MRAD Milling | Tango-MSR. Fine ladder crosshair: 0.2 MIL minor ticks, numbered every 2 MIL out to ±14; short 4 MIL top post; thin vertical drop-lines hanging from each major windage tick straight down to 14 MIL (no horizontal rungs — not a mesh); thick outer posts beyond ±14 MIL. Dedicated drawing style, verified pixel-by-pixel against the manual diagram. Source: TANGO-MSR Operator's Manual p.28 |
| <img src="screenshots/reticles/20_SIG_Sauer_Milling_2_0_MOA_FFP.png" width="90"> SIG Sauer Milling 2.0 (MOA, FFP) | MOA | FFP (all mags) | SIG MOA Milling | Tango-MSR. Plain 4-way ladder/comb crosshair — no drop-lines, distinct design from the MRAD version: 0.5 MOA minor ticks, numbered every 2 MOA out to ±30; short 10 MOA top post, long 32 MOA bottom post (hardcoded from the diagram); thick outer posts beyond ±30 MOA / 32 MOA below center. Source: TANGO-MSR Operator's Manual p.30 |
| <img src="screenshots/reticles/62_SIG_Sauer_BDC6_MOA_SFP.png" width="90"> SIG Sauer BDC6 (MOA, SFP) | MOA | SFP (6×) | SIG BDC6 | Tango-MSR 1-6×24, values at 6×. 1 MOA center dot in a 1 MOA thick horseshoe (10.83 MOA centerline diameter, open at the bottom); no crosshair. Broken vertical stadia with bars at 5.04 / 8.84 / 13.45 / 17.28 / 22.61 / 28.69 MOA (18 in wide at 300–800 yd) and wind dots either side of each; three inward-pointing triangles a side at 10 / 20 / 30 MOA. Source: TANGO-MSR owner's manual 7402825-01 R10 p.13 — a raster drawing that is to scale (rows and wind dots land on their printed values). The tapered edge posts (from 50 MOA sideways, 40 MOA below) lie outside the view. The manual's BDC8 and BDC10 pages reuse this drawing, so those two are not included |
| <img src="screenshots/reticles/63_SIG_Sauer_Ballistic_Circle_Dot_2_MOA_dot_65_MOA_circle.png" width="90"> SIG Sauer Ballistic Circle Dot (2 MOA dot / 65 MOA circle) | MOA | 1× (always accurate) | SIG Ballistic Circle Dot | ROMEO8 and ROMEO4T-PRO / ROMEO4XT-PRO. 2 MOA center dot, 65 MOA circle, 1 MOA holdover dots 5, 9 and 15 MOA below center — the sizes SIG's manuals state (their example: M855A1 from a 14.5 in barrel, 100 m zero → 350 / 500 / 675–700 m). The circle's four breaks and ticks follow the manual's picture, which is not to scale |
| <img src="screenshots/reticles/64_SIG_Sauer_ROMEO5_2_MOA_dot.png" width="90"> SIG Sauer ROMEO5 (2 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 2 MOA dot ("Dot Size 2 MOA", ROMEO5 manual) |
| <img src="screenshots/reticles/21_Trijicon_ACOG_TA31_Donut_MOA_4.png" width="90"> Trijicon ACOG TA31 Donut (MOA, 4×) | MOA | 4× fixed (always accurate) | ACOG Donut | ~2 MOA radius illuminated ring + center dot; top of ring = 100m POA; BDC stadia at 400/500/600/700/800m (widths ±2.08/1.66/1.39/1.19/1.04 MOA for 19" shoulder ranging). Holdover depths from M855 at 100m zero — verify against Trijicon subtension card. Source: ACOG Operator's Manual pp.26–28 |
| <img src="screenshots/reticles/102_Trijicon_ACOG_TA31F_223_Chevron_MOA_4.png" width="90"> Trijicon ACOG TA31F .223 Chevron (MOA, 4×) | MOA | 4× fixed (always accurate) | ACOG chevron | TA31F and the other 4×32 .223 chevron models on Trijicon's sheet. Chevron 5.5 MOA wide at its base and 4.1 MOA tall with 1.1 MOA legs — tip = 100 m zero, base = 19 in at 300 m; 0.4 MOA post from 4.4 MOA down; stadia 7.8 / 12.6 / 18.7 / 26.4 / 35.8 MOA below the tip (400–800 m), 4.2 / 3.3 / 2.8 / 2.4 / 2.1 MOA wide (19 in at each range); "4" and "6" beside the 400 and 600 m stadia. Every value from Trijicon's ".223 Chevron Reticle" dimension sheet |
| <img src="screenshots/reticles/103_Trijicon_RMR_1_MOA_dot.png" width="90"> Trijicon RMR (1 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 1 MOA dot. Size from Trijicon's Miniature Red Dot Reticle Comparison sheet (PML5014) |
| <img src="screenshots/reticles/104_Trijicon_RMR_3_25_MOA_dot.png" width="90"> Trijicon RMR (3.25 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 3.25 MOA dot. Size from Trijicon's Miniature Red Dot Reticle Comparison sheet (PML5014) |
| <img src="screenshots/reticles/105_Trijicon_RMR_6_5_MOA_dot.png" width="90"> Trijicon RMR (6.5 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 6.5 MOA dot. Size from Trijicon's Miniature Red Dot Reticle Comparison sheet (PML5014) |
| <img src="screenshots/reticles/106_Trijicon_SRO_2_5_MOA_dot.png" width="90"> Trijicon SRO (2.5 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 2.5 MOA dot. Size from Trijicon's Miniature Red Dot Reticle Comparison sheet (PML5014) |
| <img src="screenshots/reticles/107_Trijicon_SRO_5_MOA_dot.png" width="90"> Trijicon SRO (5 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 5 MOA dot. Size from Trijicon's Miniature Red Dot Reticle Comparison sheet (PML5014) |
| <img src="screenshots/reticles/108_Trijicon_MRO_2_MOA_dot.png" width="90"> Trijicon MRO (2 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 2 MOA dot (MRO spec sheet PML4066-1) |
| <img src="screenshots/reticles/127_Trijicon_ACOG_TA01NSN_223_Crosshair_MOA_4.png" width="90"> Trijicon ACOG TA01NSN .223 Crosshair (MOA, 4×) | MOA | 4× fixed (always accurate) | ACOG crosshair | TA01NSN and the TA31 / TA02 crosshair models on Trijicon's sheet. 0.4 MOA crosshair; 2.8 MOA heavy bars left and right, 37.9 MOA apart; stadia 1.7 / 4.6 / 8.3 / 13.0 MOA below center (200–500 m), 8.3 / 5.5 / 4.1 / 3.3 MOA wide (19 in at each range); top of the heavy bottom post at 18.9 MOA = 600 m. Every value from Trijicon's ".223 Crosshair Reticle" dimension sheet |
| <img src="screenshots/reticles/22_U_S_2_36_Bazooka_D7161556_MOA_1.png" width="90"> U.S. 2.36" Bazooka D7161556 (MOA, 1×) | MOA | 1× (always accurate) | Lead Rings | Thin crosshair + 4 concentric lead rings at ~190/380/570/760 MOA for 10/20/30/40 mph crossing targets. Ring radii derived from rocket muzzle velocity (265 ft/s): lead_mils = V_mph × 5.536 mils (range-independent). Exact subtensions from TB 9-294-9 not yet confirmed. Source: TM 9-294, SARCO product description |
| <img src="screenshots/reticles/23_UUQ_Ranger_ER_Arrow_BDC_MOA_3.png" width="90"> UUQ Ranger ER Arrow BDC (MOA, 3×) | MOA | 3× fixed (always accurate) | Chevron BDC | Upward fiber-optic chevron (∧) at center; separated H arm segments at ±5/7.5/10/13 MOA with I-beam ticks; V post below chevron only with 1 MOA minor ticks labeled at 4/6/8/10 MOA. Calibrated for .22LR/.223/.308 at 100 yd zero. Source: UUQ product page reticle diagram |
| <img src="screenshots/reticles/24_Viridian_MDS25_BRC_MOA_1.png" width="90"> Viridian MDS25 BRC (MOA, 1×) | MOA | 1× (always accurate) | BRC | 3 MOA center dot (50/200 yd); holdunder dots ≈7 MOA (15 yd) and ≈25 MOA (7 yd) below; inward chevrons for ranging. Dot positions estimated — exact MOA not published by Viridian |
| <img src="screenshots/reticles/36_Vortex_Dead_Hold_2A_BDC_MOA_SFP.png" width="90"> Vortex Dead-Hold 2A BDC (MOA, SFP) | MOA | SFP (4×) | Vortex Dead-Hold 2A | Crossfire HD 1-4×24 (Illuminated Dead-Hold 2A BDC). A different etching from the Dead-Hold BDC above: 2 MOA illuminated center dot, open center (thin arms start 2 MOA out; top of the bottom thin post is the first aiming point); BDC hashes at 4.6 / 7.9 MOA; bottom thick post from 11.4 MOA, left/right/top posts from 12 MOA; windage hashes at ±4 / ±8 MOA. Source: Vortex subtension sheet for the CFR-1401i and reticle manual M-00397 |
| <img src="screenshots/reticles/26_Vortex_EBR_7C_MOA_FFP.png" width="90"> Vortex EBR-7C (MOA, FFP) | MOA | FFP (all mags) | Vortex EBR-7C tree | Venom 5-25×56 and Strike Eagle 5-25×56. 0.14 MOA center dot in an open center (arms start 0.5 MOA out). Left/right arms: ticks above the line every 1 MOA to 12 MOA with heavy bars hanging below at every even MOA, then a fine 0.5 MOA scale; numbered every 4 MOA. Top arm ticked every 1 MOA to 12 and every 0.5 MOA to 32 MOA, then a plain thin line. Dot tree: rows every 4 MOA from 4 to 36 MOA, each a line of small wind dots 1 MOA apart with a larger dot every 4 MOA, widening in steps (±8 MOA at row 4, ±12 at 8–12, ±16 at 16–20, ±20 at 24–28, ±24 at 32–36), numbered at both ends; thick bottom post from 38 MOA. Horizontal stadia ends at 26 MOA; thick side posts from 30 MOA. Measured from the vector artwork in Vortex reticle manuals M-00287-0 (Venom) and M-00270-0 (Strike Eagle). Also the preset for the Razor HD Gen II, whose EBR-7C (manual M-00247-0) has the same center, vertical stadia and dot tree — every dot and tick checked against the artwork — and differs only at the outer ends of the horizontal crosshair (stadia to 32 MOA, side posts from 32.5 MOA), where no holdover lands |
| <img src="screenshots/reticles/27_Vortex_EBR_7C_MRAD_FFP.png" width="90"> Vortex EBR-7C (MRAD, FFP) | MIL | FFP (all mags) | Vortex EBR-7C tree | Venom 5-25×56 and Strike Eagle 5-25×56. 0.04 MRAD center dot in an open center (arms start 0.1 MRAD out). Left/right arms: ticks above the line every 0.2 MRAD to 4 MRAD with heavy bars hanging below at every half and whole MRAD, then a fine 0.1 MRAD scale; numbered 1–4, then every 2 MRAD. Top arm ticked every 0.5 MRAD to 4 and every 0.1 MRAD to 10 MRAD, then a plain thin line. Dot tree: rows every 1 MRAD from 1 to 10, each a line of small wind dots 0.2 MRAD apart with a larger dot every 1 MRAD, widening in steps (±2 MRAD at rows 1–2, ±3 at 3–4, ±4 at 5–6, ±5 at 7–8, ±6 at 9–10), numbered at both ends; thick bottom post from 11 MRAD. Horizontal stadia ends at 8 MRAD; thick side posts from 9 MRAD with a thin cross tick at 10. Measured from the vector artwork in Vortex reticle manuals M-00286-0 (Venom) and M-00271-0 (Strike Eagle). Also the preset for the Razor HD Gen II, whose EBR-7C (manual M-00248-0) has the same center, vertical stadia and dot tree — every dot and tick checked against the artwork — and differs only at the outer ends of the horizontal crosshair (stadia to 10 MRAD, side posts from 10.1 MRAD), where no holdover lands |
| <img src="screenshots/reticles/32_Vortex_EBR_2C_MOA_FFP.png" width="90"> Vortex EBR-2C (MOA, FFP) | MOA | FFP (all mags) | Vortex EBR-2C MOA tree | Genuinely different design from EBR-7C, not just a rescale: open center (.25 MOA gap), fine dot-grid tree (0.3 MOA dot pitch) rows every 4 MOA to 36 MOA, horizontal numbered ticks at 2x the vertical spacing (every 8 MOA vs every 4 MOA), thick posts on left/right/bottom only (no top post). Diamondback Tactical 4-16x44 FFP. Source: Vortex EBR-2C MOA reticle manual (M-00209-1) |
| <img src="screenshots/reticles/33_Vortex_EBR_2C_MRAD_FFP.png" width="90"> Vortex EBR-2C (MRAD, FFP) | MIL | FFP (all mags) | Vortex EBR-2C MRAD tree | Same family as the MOA version above with its own asymmetry: dot-tree rows every 1 mil (twice as dense as the numbered ticks, which are every 2 mil on both axes here — unlike the MOA version's 2x horizontal spacing). Open center .06 mil gap; dot pitch .075 mil; thick posts left/right/bottom only at 9.1 mil. Diamondback Tactical 4-16x44 FFP. Source: Vortex EBR-2C MRAD reticle manual (M-00210-0) |
| <img src="screenshots/reticles/28_Vortex_Spitfire_AR_DRT_MOA_1.png" width="90"> Vortex Spitfire AR DRT (MOA, 1×) | MOA | 1× (always accurate) | DRT | 3 MOA center dot; inner ring 44 MOA ID / 6 MOA thick; outer ring 140 MOA ID / 3 MOA thick |
| <img src="screenshots/reticles/29_Vortex_AR_BDC3_MOA_SFP.png" width="90"> Vortex AR-BDC3 (MOA, SFP) | MOA | SFP (8×) | AR-BDC3 | Strike Eagle 1-8×24. 3-piece horseshoe (7.8–9.0 MOA radius, open at bottom) + 1 MOA center dot; open center — the vertical stadia starts at the 300 yd hash; BDC hashes at 2.4/5.6/9.5/14.7 MOA (300–600 yd) with short ticks between; 5/10/15 mph wind dots per row (10/15 only at 300 yd), rows numbered 4/5/6, "10" mph labels; 3/4/5/6 ranging ladder (18" shoulders) 30–37 MOA up and tapered edge posts from 32.7 MOA (outside the default view). Measured from the vector artwork in Vortex reticle manual M-00281-0, scaled by its 5.56 drop table |
| <img src="screenshots/reticles/40_Vortex_VMR_3_MOA_SFP.png" width="90"> Vortex VMR-3 (MOA, SFP) | MOA | SFP (15×) | Vortex VMR-3 | Viper HD 3-15×44 (VPR-31502). Continuous thin crosshair (0.3 MOA) with a hash every 2 MOA on the left, right and bottom arms — 1.5 MOA long at every 4 MOA, 0.7 MOA long between — out to 16 MOA sideways and 28 MOA down; 1.7 MOA thick posts on the left and right from 18 MOA and at the bottom from 30 MOA; plain top line; 0.13 MOA illuminated center dot (too small to draw). Measured from the vector artwork of Vortex's subtension sheet for this scope (VTX_VPR-31502_VMR-3_MOA), valid at 15× per product manual M-00360 |
| <img src="screenshots/reticles/41_Vortex_VMR_3_MRAD_SFP.png" width="90"> Vortex VMR-3 (MRAD, SFP) | MIL | SFP (15×) | Vortex VMR-3 | Viper HD 3-15×44 (VPR-31503). Same layout as the MOA reticle above with its own round MRAD values (not a conversion): 0.09 MRAD crosshair with a hash every 0.5 MRAD on the left, right and bottom arms — 0.4 MRAD long at every whole MRAD, 0.2 MRAD long between — out to 4.5 MRAD sideways and 8.5 MRAD down; 0.5 MRAD thick posts on the left and right from 5 MRAD and at the bottom from 9 MRAD; plain top line; 0.04 MRAD illuminated center dot (too small to draw). Measured from the vector artwork of Vortex's subtension sheet for this scope (VTX_VPR-31503_VMR-3_MRAD), valid at 15× |
| <img src="screenshots/reticles/30_Vortex_VMR_4_MOA_FFP.png" width="90"> Vortex VMR-4 (MOA, FFP) | MOA | FFP (all mags) | Vortex VMR-4 ladder | CORRECTED (was previously a dot-grid tree, an incorrect assumption carried over from the EBR-7C preset). Real design: ladder crosshair numbered 4–24 MOA (thick posts at ±24) with dotted windage drop-lines hanging from each major tick, dots growing with distance. Top arm (8 MOA) is an estimate. Source: Vortex Reticle Manual M-00358-0, pp.2-3. Viper HD 5-25×50 FFP |
| <img src="screenshots/reticles/31_Vortex_VMR_4_MRAD_FFP.png" width="90"> Vortex VMR-4 (MRAD, FFP) | MIL | FFP (all mags) | Vortex VMR-4 ladder | Same corrected design as the MOA version: ladder crosshair numbered 1–6 MRAD (thick posts at ±6) with dotted windage drop-lines. Top arm (4 MRAD) is an estimate. Source: Vortex Reticle Manual M-00359-0, pp.2-3. Viper HD 5-25×50 FFP |
| <img src="screenshots/reticles/65_Vortex_JM_1_BDC_MOA_SFP.png" width="90"> Vortex JM-1 BDC (MOA, SFP) | MOA | SFP (6×) | Vortex JM-1 BDC | Razor HD Gen II / Gen II-E 1-6×24, valid at 6×. 0.5 MOA center dot and lines; BDC hashes 2.4 / 5.6 / 9.5 / 14.6 MOA below center, 2.865 / 2.15 / 1.7 / 1.435 MOA wide; 1.5 MOA thick posts from 15 MOA at the sides and 35 MOA at the bottom; plain top line. Every value is printed on Vortex's subtension sheet (VTX_RZR-16008) and its vector artwork agrees with each |
| <img src="screenshots/reticles/66_Vortex_VMR_1_MOA_SFP_Diamondback_Tactical_4_12x40.png" width="90"> Vortex VMR-1 (MOA, SFP — Diamondback Tactical 4-12x40) | MOA | SFP (12×) | Vortex VMR-1 | Diamondback Tactical 4-12x40, valid at 12×. Hash every 2 MOA on all four arms — 1.5 MOA long at every 4 MOA, 0.7 MOA between — out to 16 MOA sideways and up and 28 MOA down; 1.7 MOA thick posts from 18 MOA (left, right, top) and 30 MOA (bottom). The VMR-3's layout plus a graduated top arm and a top post. Measured from the vector artwork of Vortex's per-scope subtension sheets (Diamondback Tactical and Viper HS-T), which agree with one another |
| <img src="screenshots/reticles/67_Vortex_VMR_1_MOA_SFP_Viper_HS_T_4_16x44.png" width="90"> Vortex VMR-1 (MOA, SFP — Viper HS-T 4-16x44) | MOA | SFP (16×) | Vortex VMR-1 | Viper HS-T 4-16x44, valid at 16×. Hash every 2 MOA on all four arms — 1.5 MOA long at every 4 MOA, 0.7 MOA between — out to 16 MOA sideways and up and 28 MOA down; 1.7 MOA thick posts from 18 MOA (left, right, top) and 30 MOA (bottom). The VMR-3's layout plus a graduated top arm and a top post. Measured from the vector artwork of Vortex's per-scope subtension sheets (Diamondback Tactical and Viper HS-T), which agree with one another |
| <img src="screenshots/reticles/68_Vortex_VMR_1_MOA_SFP_Viper_HS_T_6_24x50.png" width="90"> Vortex VMR-1 (MOA, SFP — Viper HS-T 6-24x50) | MOA | SFP (18×) | Vortex VMR-1 | Viper HS-T 6-24x50, valid at 18×. Hash every 2 MOA on all four arms — 1.5 MOA long at every 4 MOA, 0.7 MOA between — out to 16 MOA sideways and up and 28 MOA down; 1.7 MOA thick posts from 18 MOA (left, right, top) and 30 MOA (bottom). The VMR-3's layout plus a graduated top arm and a top post. Measured from the vector artwork of Vortex's per-scope subtension sheets (Diamondback Tactical and Viper HS-T), which agree with one another |
| <img src="screenshots/reticles/69_Vortex_VMR_1_MRAD_SFP_Viper_HS_T_4_16x44.png" width="90"> Vortex VMR-1 (MRAD, SFP — Viper HS-T 4-16x44) | MIL | SFP (16×) | Vortex VMR-1 | Viper HS-T 4-16x44, valid at 16×. Hash every 0.5 MRAD on all four arms — 0.4 MRAD long at every whole MRAD, 0.2 MRAD between — out to 4.5 MRAD sideways and up and 8.5 MRAD down; 0.5 MRAD thick posts from 5 MRAD (left, right, top) and 9 MRAD (bottom). Its own round MRAD values, not a conversion of the MOA reticle. The VMR-3's layout plus a graduated top arm and a top post. Measured from the vector artwork of Vortex's per-scope subtension sheets (Diamondback Tactical and Viper HS-T), which agree with one another |
| <img src="screenshots/reticles/70_Vortex_VMR_1_MRAD_SFP_Viper_HS_T_6_24x50.png" width="90"> Vortex VMR-1 (MRAD, SFP — Viper HS-T 6-24x50) | MIL | SFP (18×) | Vortex VMR-1 | Viper HS-T 6-24x50, valid at 18×. Hash every 0.5 MRAD on all four arms — 0.4 MRAD long at every whole MRAD, 0.2 MRAD between — out to 4.5 MRAD sideways and up and 8.5 MRAD down; 0.5 MRAD thick posts from 5 MRAD (left, right, top) and 9 MRAD (bottom). Its own round MRAD values, not a conversion of the MOA reticle. The VMR-3's layout plus a graduated top arm and a top post. Measured from the vector artwork of Vortex's per-scope subtension sheets (Diamondback Tactical and Viper HS-T), which agree with one another |
| <img src="screenshots/reticles/71_Vortex_VMR_2_MOA_SFP.png" width="90"> Vortex VMR-2 (MOA, SFP) | MOA | SFP (6×) | Vortex VMR-2 | Viper PST Gen II 1-6×24 (the Razor HD Gen II-E 1-6×24 manuals show the same reticle), valid at 6×. 0.5 MOA center dot and lines; hashes every 4 MOA — 1.5 MOA long, 3 MOA long at every second one — four on each side arm (to 16 MOA) and six below (to 24 MOA); 1.75 MOA thick posts from 35 MOA at the sides and 45 MOA at the bottom; plain top line (VTX_PST-1605). Measured from the vector artwork of Vortex's subtension sheet |
| <img src="screenshots/reticles/72_Vortex_VMR_2_MRAD_SFP.png" width="90"> Vortex VMR-2 (MRAD, SFP) | MIL | SFP (6×) | Vortex VMR-2 | Viper PST Gen II 1-6×24 (the Razor HD Gen II-E 1-6×24 manuals show the same reticle), valid at 6×. 0.15 MRAD center dot and lines; hashes every 1 MRAD — 0.65 MRAD long, 1 MRAD long at every second one — four on each side arm and seven below; 0.5 MRAD thick posts from 11 MRAD at the sides and the bottom; plain top line. Its own round MRAD values (VTX_PST-1607). Measured from the vector artwork of Vortex's subtension sheet |
| <img src="screenshots/reticles/73_Vortex_Crossfire_Red_Dot_2_MOA_dot.png" width="90"> Vortex Crossfire Red Dot (2 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 2 MOA dot. Size from Vortex's subtension sheet (VTX_CF2-RD2) |
| <img src="screenshots/reticles/74_Vortex_SPARC_2_MOA_dot.png" width="90"> Vortex SPARC (2 MOA dot) | MOA | 1× (always accurate) | Red dot | SPARC AR — plain 2 MOA dot. Size from Vortex's subtension sheet (VTX_SPC-AR1) |
| <img src="screenshots/reticles/75_Vortex_StrikeFire_II_4_MOA_dot.png" width="90"> Vortex StrikeFire II (4 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 4 MOA dot. Size from Vortex's subtension sheet (VTX_SF-BR-504) |
| <img src="screenshots/reticles/76_Vortex_Venom_3_MOA_dot.png" width="90"> Vortex Venom (3 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 3 MOA dot. Size from Vortex's subtension sheet (VTX_VMD-3103) |
| <img src="screenshots/reticles/77_Vortex_Venom_6_MOA_dot.png" width="90"> Vortex Venom (6 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 6 MOA dot. Size from Vortex's subtension sheet (VTX_VMD-3106) |
| <img src="screenshots/reticles/78_Vortex_Viper_Red_Dot_6_MOA_dot.png" width="90"> Vortex Viper Red Dot (6 MOA dot) | MOA | 1× (always accurate) | Red dot | Plain 6 MOA dot. Size from Vortex's subtension sheet (VTX_VRD-6) |
| <img src="screenshots/reticles/79_Vortex_V_Plex_MOA_SFP_Crossfire_II_3_9x40.png" width="90"> Vortex V-Plex (MOA, SFP — Crossfire II 3-9x40) | MOA | SFP (9×) | Vortex V-Plex | Crossfire II 3-9x40 (CF2-31005), valid at 9×: fine line 0.3 MOA, posts 0.8 MOA, 2.85 MOA from the center to each post tip — the three values Vortex prints on this scope's subtension sheet. Four square posts with chamfered tips; the post tips are the only hold points. The illustration is a close-up of the center |
| <img src="screenshots/reticles/80_Vortex_V_Plex_MOA_SFP_Crossfire_II_4_12x44.png" width="90"> Vortex V-Plex (MOA, SFP — Crossfire II 4-12x44) | MOA | SFP (12×) | Vortex V-Plex | Crossfire II 4-12x44 (CF2-31013), valid at 12×: fine line 0.3 MOA, posts 0.8 MOA, 2.85 MOA from the center to each post tip — the three values Vortex prints on this scope's subtension sheet. Four square posts with chamfered tips; the post tips are the only hold points. The illustration is a close-up of the center |
| <img src="screenshots/reticles/81_Vortex_V_Plex_MOA_SFP_Crossfire_HD_3_9x40.png" width="90"> Vortex V-Plex (MOA, SFP — Crossfire HD 3-9x40) | MOA | SFP (9×) | Vortex V-Plex | Crossfire HD 3-9x40 (CFR-3902), valid at 9×: fine line 0.29 MOA, posts 0.87 MOA, 4.8 MOA from the center to each post tip — the three values Vortex prints on this scope's subtension sheet. Four square posts with chamfered tips; the post tips are the only hold points. The illustration is a close-up of the center |
| <img src="screenshots/reticles/82_Vortex_V_Plex_MOA_SFP_Diamondback_3_9x40.png" width="90"> Vortex V-Plex (MOA, SFP — Diamondback 3-9x40) | MOA | SFP (9×) | Vortex V-Plex | Diamondback 3-9x40 (DBK-M-01P), valid at 9×: fine line 0.2 MOA, posts 1 MOA, 4.8 MOA from the center to each post tip — the three values Vortex prints on this scope's subtension sheet. Four square posts with chamfered tips; the post tips are the only hold points. The illustration is a close-up of the center |
| <img src="screenshots/reticles/83_Vortex_V_Plex_MOA_SFP_Diamondback_4_12x40.png" width="90"> Vortex V-Plex (MOA, SFP — Diamondback 4-12x40) | MOA | SFP (12×) | Vortex V-Plex | Diamondback 4-12x40 (DBK-M-04P), valid at 12×: fine line 0.2 MOA, posts 0.7 MOA, 3.6 MOA from the center to each post tip — the three values Vortex prints on this scope's subtension sheet. Four square posts with chamfered tips; the post tips are the only hold points. The illustration is a close-up of the center |
| <img src="screenshots/reticles/109_Vortex_Dead_Hold_BDC_MOA_SFP_Crossfire_II_3_9x40.png" width="90"> Vortex Dead-Hold BDC (MOA, SFP — Crossfire II 3-9x40) | MOA | SFP (9×) | Vortex Dead-Hold BDC | Crossfire II 3-9x40 (CF2-31007), valid at 9×. BDC hashes 1.5 / 4.5 / 7.5 MOA below center and the tip of the bottom post at 11 MOA; windage hashes at ±2 / ±4 / ±6 MOA; side and top posts from 8 MOA. Line 0.3 MOA, posts 0.8 MOA, hashes 1.1 MOA long. Vortex's subtension sheets print the same positions for every Dead-Hold BDC scope — only the calibrated power and the line sizes differ (through v2.29 one preset covered them all at 12×) |
| <img src="screenshots/reticles/25_Vortex_Dead_Hold_BDC_MOA_SFP_Crossfire_II_4_12x44.png" width="90"> Vortex Dead-Hold BDC (MOA, SFP — Crossfire II 4-12x44) | MOA | SFP (12×) | Vortex Dead-Hold BDC | Crossfire II 4-12x44 (CF2-31015), valid at 12×. BDC hashes 1.5 / 4.5 / 7.5 MOA below center and the tip of the bottom post at 11 MOA; windage hashes at ±2 / ±4 / ±6 MOA; side and top posts from 8 MOA. Line 0.3 MOA, posts 0.8 MOA, hashes 1.1 MOA long. Vortex's subtension sheets print the same positions for every Dead-Hold BDC scope — only the calibrated power and the line sizes differ (through v2.29 one preset covered them all at 12×) |
| <img src="screenshots/reticles/110_Vortex_Dead_Hold_BDC_MOA_SFP_Crossfire_II_6_18x44.png" width="90"> Vortex Dead-Hold BDC (MOA, SFP — Crossfire II 6-18x44) | MOA | SFP (18×) | Vortex Dead-Hold BDC | Crossfire II 6-18x44 (CF2-31033), valid at 18×. BDC hashes 1.5 / 4.5 / 7.5 MOA below center and the tip of the bottom post at 11 MOA; windage hashes at ±2 / ±4 / ±6 MOA; side and top posts from 8 MOA. Line 0.1 MOA, posts 0.4 MOA, hashes 0.8 MOA long. Vortex's subtension sheets print the same positions for every Dead-Hold BDC scope — only the calibrated power and the line sizes differ (through v2.29 one preset covered them all at 12×) |
| <img src="screenshots/reticles/111_Vortex_Dead_Hold_BDC_MOA_SFP_Diamondback_3_9x40.png" width="90"> Vortex Dead-Hold BDC (MOA, SFP — Diamondback 3-9x40) | MOA | SFP (9×) | Vortex Dead-Hold BDC | Diamondback 3-9x40 (DBK-01-BDC), valid at 9×. BDC hashes 1.5 / 4.5 / 7.5 MOA below center and the tip of the bottom post at 11 MOA; windage hashes at ±2 / ±4 / ±6 MOA; side and top posts from 8 MOA. Line 0.2 MOA, posts 0.8 MOA, hashes 1.25 MOA long. Vortex's subtension sheets print the same positions for every Dead-Hold BDC scope — only the calibrated power and the line sizes differ (through v2.29 one preset covered them all at 12×) |
| <img src="screenshots/reticles/112_Vortex_Dead_Hold_BDC_MOA_SFP_Diamondback_4_12x40.png" width="90"> Vortex Dead-Hold BDC (MOA, SFP — Diamondback 4-12x40) | MOA | SFP (12×) | Vortex Dead-Hold BDC | Diamondback 4-12x40 (DBK-04-BDC), valid at 12×. BDC hashes 1.5 / 4.5 / 7.5 MOA below center and the tip of the bottom post at 11 MOA; windage hashes at ±2 / ±4 / ±6 MOA; side and top posts from 8 MOA. Line 0.15 MOA, posts 0.6 MOA, hashes 1 MOA long. Vortex's subtension sheets print the same positions for every Dead-Hold BDC scope — only the calibrated power and the line sizes differ (through v2.29 one preset covered them all at 12×) |
| <img src="screenshots/reticles/113_Vortex_Dead_Hold_BDC_MOA_SFP_Viper_HS_4_16x44.png" width="90"> Vortex Dead-Hold BDC (MOA, SFP — Viper HS 4-16x44) | MOA | SFP (16×) | Vortex Dead-Hold BDC | Viper HS 4-16x44 (VHS-4305), valid at 16×. BDC hashes 1.5 / 4.5 / 7.5 MOA below center and the tip of the bottom post at 11 MOA; windage hashes at ±2 / ±4 / ±6 MOA; side and top posts from 8 MOA. Line 0.156 MOA, posts 0.469 MOA, hashes 0.625 MOA long. Vortex's subtension sheets print the same positions for every Dead-Hold BDC scope — only the calibrated power and the line sizes differ (through v2.29 one preset covered them all at 12×) |
| <img src="screenshots/reticles/128_Vortex_AR_BDC4_MOA_prism_3_5.png" width="90"> Vortex AR-BDC4 (MOA, prism 3× / 5×) | MOA | fixed prism (always accurate) | Vortex AR-BDC4 | Spitfire HD Gen II 3× and 5× prism scopes (same values on both sheets). 1 MOA center dot in a three-piece horseshoe (18.85 MOA across, 1.5 MOA thick), no crosshair; BDC hashes 2 / 5.2 / 9.4 / 14.6 MOA below center, 2.8 / 2.1 / 1.7 / 1.4 MOA wide, on a 0.5 MOA stadia; 0.75 MOA wind dots on the lower three rows. Printed values from Vortex's subtension sheet; arc extents and wind-dot positions measured from its vector artwork — the render overlays the sheet |
| <img src="screenshots/reticles/129_Vortex_EBR_4_MOA_SFP_Viper_PST_Gen_II_3_15x44.png" width="90"> Vortex EBR-4 (MOA, SFP — Viper PST Gen II 3-15x44) | MOA | SFP (15×) | Vortex EBR-4 | Viper PST Gen II 3-15x44, valid at 15×. Fine crosshair; heavier (illuminated) stadia from 2 to 12 MOA on the left, right and top arms with a hash every 1 MOA (1.5 MOA at even, 0.75 at odd values), then a 0.5 MOA fine scale out to 32 MOA; 3 MOA posts left and right from 34 MOA. Lower arm: a wind rung at every MOA down to 32 — 8 MOA wide at every 4 MOA, 4 MOA wide at 6, 10, 14 …, 1 MOA wide between — bottom post from 36 MOA; numbered every 4 MOA. Measured from the vector artwork of Vortex's subtension sheet for this layout |
| <img src="screenshots/reticles/130_Vortex_EBR_4_MOA_SFP_Strike_Eagle_3_18x44.png" width="90"> Vortex EBR-4 (MOA, SFP — Strike Eagle 3-18x44) | MOA | SFP (18×) | Vortex EBR-4 | Strike Eagle 3-18x44, valid at 18×. Fine crosshair; heavier (illuminated) stadia from 2 to 12 MOA on the left, right and top arms with a hash every 1 MOA (1.5 MOA at even, 0.75 at odd values), then a 0.5 MOA fine scale out to 32 MOA; 3 MOA posts left and right from 34 MOA. Lower arm: a wind rung at every MOA down to 32 — 8 MOA wide at every 4 MOA, 4 MOA wide at 6, 10, 14 …, 1 MOA wide between — bottom post from 36 MOA; numbered every 4 MOA. Measured from the vector artwork of Vortex's subtension sheet for this layout (the Strike Eagle sheet prints the same numbers as the Viper PST's) |
| <img src="screenshots/reticles/131_Vortex_EBR_4_MOA_SFP_Viper_PST_Gen_II_5_25x50.png" width="90"> Vortex EBR-4 (MOA, SFP — Viper PST Gen II 5-25x50) | MOA | SFP (25×) | Vortex EBR-4 | Viper PST Gen II 5-25x50, valid at 25×. Fine crosshair; heavier (illuminated) stadia from 2 to 12 MOA on the left, right and top arms with a hash every 1 MOA (1.5 MOA at even, 0.75 at odd values), then a 0.5 MOA fine scale out to 20 MOA; 3 MOA posts left and right from 20.5 MOA. Lower arm: a wind rung at every MOA down to 20 — 8 MOA wide at every 4 MOA, 4 MOA wide at 6, 10, 14 …, 1 MOA wide between — bottom post from 22 MOA; numbered every 4 MOA. Measured from the vector artwork of Vortex's subtension sheet for this layout |
| <img src="screenshots/reticles/132_Vortex_EBR_4_MOA_SFP_Strike_Eagle_4_24x50.png" width="90"> Vortex EBR-4 (MOA, SFP — Strike Eagle 4-24x50) | MOA | SFP (24×) | Vortex EBR-4 | Strike Eagle 4-24x50, valid at 24×. Fine crosshair; heavier (illuminated) stadia from 2 to 12 MOA on the left, right and top arms with a hash every 1 MOA (1.5 MOA at even, 0.75 at odd values), then a 0.5 MOA fine scale out to 20 MOA; 3 MOA posts left and right from 20.5 MOA. Lower arm: a wind rung at every MOA down to 20 — 8 MOA wide at every 4 MOA, 4 MOA wide at 6, 10, 14 …, 1 MOA wide between — bottom post from 22 MOA; numbered every 4 MOA. Measured from the vector artwork of Vortex's subtension sheet for this layout (the Strike Eagle sheet prints the same numbers as the Viper PST's) |
| <img src="screenshots/reticles/133_Vortex_EBR_8_BDC_MOA_FFP.png" width="90"> Vortex EBR-8 BDC (MOA, FFP) | MOA | FFP (all mags) | Vortex EBR-8 | Strike Eagle 1-8×24 FFP and 1-10×24 FFP. 0.75 MOA center dot in a three-piece horseshoe (12 MOA across, 2 MOA thick), no crosshair; BDC hashes 2.4 / 5.6 / 9.5 / 14.6 MOA, 4 / 3 / 2.4 / 2 MOA wide, with 0.45 MOA wind dots and row numbers 4 / 5 / 6; tapered posts from 19 MOA. Printed values from Vortex's subtension sheet (VTX_SE-1801); arcs, wind dots and numbers measured from its vector artwork — the render overlays the sheet. The ranging ladder 26–33 MOA above center lies outside the view |
| <img src="screenshots/reticles/114_Zeiss_Z_Plex_20_MOA_SFP_Conquest_V4_3_12x.png" width="90"> Zeiss Z-Plex (#20) (MOA, SFP — Conquest V4 3-12x) | MOA | SFP (12×) | Zeiss Z-Plex | Conquest V4 3-12x (3-12×44 and 3-12×56), values at 12×. Four bars with arrow-shaped tips. Zeiss's datasheet for reticle #20 gives line 0.5 cm, bar 2.8 cm, bar opening 48 cm at 100 m at this power — 0.17 / 0.96 / 16.5 MOA. The bar tips are the only hold points; the illustration is a close-up |
| <img src="screenshots/reticles/115_Zeiss_Z_Plex_20_MOA_SFP_Conquest_V4_4_16x44.png" width="90"> Zeiss Z-Plex (#20) (MOA, SFP — Conquest V4 4-16x44) | MOA | SFP (16×) | Zeiss Z-Plex | Conquest V4 4-16x44, values at 16×. Four bars with arrow-shaped tips. Zeiss's datasheet for reticle #20 gives line 0.4 cm, bar 2.1 cm, bar opening 36 cm at 100 m at this power — 0.14 / 0.72 / 12.4 MOA. The bar tips are the only hold points; the illustration is a close-up |
| <img src="screenshots/reticles/116_Zeiss_Plex_with_Dot_60_MOA_SFP_Conquest_V4_1_4x24.png" width="90"> Zeiss Plex with Dot (#60) (MOA, SFP — Conquest V4 1-4x24) | MOA | SFP (4×) | Zeiss #60 | Conquest V4 1-4x24, values at 4×. Illuminated "Plex-Style with Dot": square bars on the left, right and bottom, a fine line to the top, illuminated dot. Zeiss's datasheet for reticle #60: line 2.5 cm, bar 12.5 cm, dot 1.8 cm, bar opening 350 cm at 100 m at this power — 0.86 / 4.3 / 0.62 / 120.3 MOA |
| <img src="screenshots/reticles/117_Zeiss_Plex_with_Dot_60_MOA_SFP_Conquest_V4_3_12x56.png" width="90"> Zeiss Plex with Dot (#60) (MOA, SFP — Conquest V4 3-12x56) | MOA | SFP (12×) | Zeiss #60 | Conquest V4 3-12x56, values at 12×. Illuminated "Plex-Style with Dot": square bars on the left, right and bottom, a fine line to the top, illuminated dot. Zeiss's datasheet for reticle #60: line 0.8 cm, bar 4.2 cm, dot 0.6 cm, bar opening 117 cm at 100 m at this power — 0.28 / 1.44 / 0.21 / 40.2 MOA |
| <img src="screenshots/reticles/118_Zeiss_Plex_with_Dot_60_MOA_SFP_Conquest_V4_4_16x44.png" width="90"> Zeiss Plex with Dot (#60) (MOA, SFP — Conquest V4 4-16x44) | MOA | SFP (16×) | Zeiss #60 | Conquest V4 4-16x44, values at 16×. Illuminated "Plex-Style with Dot": square bars on the left, right and bottom, a fine line to the top, illuminated dot. Zeiss's datasheet for reticle #60: line 0.6 cm, bar 3.1 cm, dot 0.4 cm, bar opening 88 cm at 100 m at this power — 0.21 / 1.07 / 0.14 / 30.3 MOA |
| <img src="screenshots/reticles/119_Zeiss_ZMOA_1_93_MOA_SFP_Conquest_V4_6_24x50.png" width="90"> Zeiss ZMOA-1 (#93) (MOA, SFP — Conquest V4 6-24x50) | MOA | SFP (24×) | Zeiss ZMOA-1 | Conquest V4 6-24x50, 1 MOA between ticks at the reference magnification of 24×. Ticks every 1 MOA with longer stop lines every 5, out to 19 MOA on the left, right and bottom, bars from 20 MOA; ticks to 10 MOA on the top arm. Line 0.1 MOA, bars 0.7 MOA (Zeiss datasheet for reticle #93); tick lengths and counts measured from the datasheet's picture. The ZMOA-1 table prints "Bar Opening 20", the picture and the illuminated ZMOAi-1 table have the bars 40 MOA apart — drawn as pictured |
| <img src="screenshots/reticles/120_Zeiss_ZMOA_1_93_MOA_SFP_Conquest_V6_5_30x50.png" width="90"> Zeiss ZMOA-1 (#93) (MOA, SFP — Conquest V6 5-30x50) | MOA | SFP (25×) | Zeiss ZMOA-1 | Conquest V6 5-30x50, 1 MOA between ticks at the reference magnification of 25× (the datasheet's table puts it there, not at 30×). Ticks every 1 MOA with longer stop lines every 5, out to 19 MOA on the left, right and bottom, bars from 20 MOA; ticks to 10 MOA on the top arm. Line 0.1 MOA, bars 0.7 MOA (Zeiss datasheet for reticle #93); tick lengths and counts measured from the datasheet's picture. The ZMOA-1 table prints "Bar Opening 20", the picture and the illuminated ZMOAi-1 table have the bars 40 MOA apart — drawn as pictured |

**Drag model** — G1 or G7. The BC value you enter must reference the model you
pick. Manufacturers usually publish G1; many also publish G7 for long
boat-tail bullets where G7 fits better. Don't convert between them with a
fixed multiplier; use the manufacturer's value.

**Bullet & sight** — muzzle velocity (fps), BC, sight height above bore (in),
vital zone diameter (in). Muzzle velocity must be at least 400 fps — below
that the point-blank-range model's flat-fire assumption breaks down (the
bullet decelerates below its own drag-limited terminal fall speed before it
gets anywhere, so "velocity" can start climbing back up with range instead
of decaying, and drop/holdover values blow up to thousands of MOA well
inside a normal table). Even the slowest cataloged subsonic loads run
700+ fps, so 400 fps rejects only physically unrealistic inputs.

**Atmosphere** — altitude (ft), temperature (°F), humidity (%), crosswind
(mph full-value, positive = left-to-right, negative = right-to-left), and
headwind (mph, positive = headwind, negative = tailwind). Defaults are Parma,
ID conditions (2231 ft, 70°F,
25% RH, 0 mph). Humidity is clamped to 0–100% at calculation time (physically
it can't exceed 100% relative humidity); the field itself doesn't block typing
a larger number, but the calculation and any exported/printed DOPE chart both
use the clamped value. Set wind to 0 to hide the drift columns in the
trajectory table.

**Trajectory Table** — configurable start, step, and end range (defaults
0 / 50 / 500 yd; start 0–2000, step 1–500, end 0–2000). Both on-screen
table and DOPE chart use these values. Start must be less than end. Start,
step, and end accept whole numbers only.

**Target Distance** — optional single-range lookup. Check the box and enter
a distance (any whole number, not limited to the table step interval) to see
drop, holdover MOA/MIL, velocity, and energy at that exact range in the
Results card (interpolated from the high-resolution trajectory). When a
reticle is selected and results are shown, a second checkbox appears —
**Show target distance only on reticle** — which hides all other range
callouts on the reticle illustration and displays only the target distance
dot. This is useful for previewing the exact hold point for a known distance
regardless of how coarse the table step is.

**Metric toggle** — the **Not Metric / Metric** chip on the right side of
the Drag Model row toggles SI units. When active the label reads "Metric";
when inactive it reads "Not Metric". Inputs show m/s, mm, cm, m, °C, km/h;
results and trajectory table show m, cm, m/s, J; DOPE chart exports in
metric too. Internal calculations always use imperial — sessions save and
load in imperial regardless of the toggle. Bullet weight stays in grains
(universal in the ammunition world). BC is dimensionless. Angular values
(MOA, MIL) are unit-system-independent and never change.

**DOPE Card Title** — editable heading printed at the top of the saved JPEG
(default "MPBR DOPE CARD"). Leave blank to keep the default.

**Notes / Turret Adjustments** — multiline free-text field below the title.
Appears as a "Notes:" section at the bottom of both the saved JPEG and the
printed DOPE chart, after the trajectory table. Use it for turret click
settings, zero-distance notes, or any range card annotation. Saved and
restored with sessions.

**Sessions** — tap the 💾 (Save) icon in the title bar to save the current
setup (all inputs: ammo, reticle, atmosphere, table range, DOPE title, notes) under
a name. The name pre-fills as `"<Preset> — MM/dd"` and can be edited. Saving
with an existing name overwrites it. Tap the 📂 (Load) icon to open the
sessions list — tap a name to restore all inputs and auto-calculate, tap ✕
to delete a session. Sessions persist across app restarts (stored in
SharedPreferences on Android, UserDefaults on iOS).

## Algorithm

1. Bisect bore angle until trajectory peak above LOS equals exactly
   `vital_zone / 2`.
2. Re-simulate at high resolution and read off:
   - **Near zero** — first LOS crossing (rising)
   - **Far zero** — second LOS crossing (falling); optimal sight-in distance
   - **Max ordinate** — peak height and its range
   - **MPBR** — range where bullet drops to `-vital_zone / 2`
   - **Bore angle** — informational, barrel angle above LOS

Drag uses the standard G1/G7 Cd vs Mach reference tables (79 and 84 points,
Mach 0–5) with linear interpolation; unit tests check the resulting
velocities against Hornady's published factory tables to within 10 fps. Air
density and speed of sound scale from ICAO sea-level standards using the
ICAO troposphere pressure model, temperature, and humidity (Magnus saturation
+ standard `1 − 0.378·Pᵥ/P` correction). Crosswind enters as a lateral
air-relative velocity component so it naturally affects drag magnitude and
produces lateral drift. Headwind/tailwind enters the same way along the line
of fire, so it changes drag (and therefore drop) without adding drift; it's
also included in the bore-angle search. Reported velocity and energy are
ground speed, not airspeed. No spin drift, no Coriolis.

## Results layout

After calculating, the results screen shows (in order):

1. Summary card — near/far zero, MPBR, max ordinate, bore angle, velocity/energy;
   if Target Distance is enabled, also shows drop, holdover, velocity, and energy
   at that exact range
2. **Reticle illustration** (if a reticle is selected) — live on-screen scope view
   with color-coded holdover callout dots and labels for each range in the table;
   when **Show target distance only on reticle** is checked, only the target
   distance callout is shown
3. Trajectory table — holdover/drift/velocity/energy for each range in the configured
   start-to-end window

## Saving a DOPE chart

After calculating, tap **Save DOPE Chart**, **Share DOPE Chart**, or
**Print DOPE Chart** (appear below the trajectory table). **Save** renders a
1200 px JPEG and saves it to your photos: on Android, **Pictures/MPBR DOPE
Charts/** in the gallery (Android 8 or earlier asks for storage permission
the first time); on iOS, the Photos library (iOS asks for permission to add
photos the first time). **Share** opens the system share sheet with the same
JPEG so you can text or email it directly, without saving it to your photos.
**Print** sends the chart to the system print dialog (AirPrint, Mopria, PDF,
etc.) as a document, so two-sided printing works for multi-page charts.
All three render:

- Load name, near/far zero, MPBR, max ordinate, bore angle
- Altitude, temperature, humidity, wind conditions
- **Reticle illustration** (if a reticle is selected) — a scope circle showing
  the reticle's crosshair and marks. Each trajectory range gets a unique color:
  a filled dot placed at the bullet's actual 2D position on the reticle
  (elevation + crosswind drift), a dashed leader line, and a bold
  "250 yd (2.3 MOA)" label. A range keeps the same color everywhere it
  appears (on-screen, on the DOPE card and on every panel of the SFP page),
  and ranges shown together always differ. Labels that would overlap are skipped; points
  outside the reticle's extent are omitted. FFP reticles work at any
  magnification; for SFP reticles the dots are placed for the Current
  Magnification you entered, and the title shows that magnification.
- Full trajectory table at the configured start/step/end (same columns
  as on-screen — drift columns appear only when wind ≠ 0, energy only when bullet
  weight is set; the redundant MOA or MIL column is dropped when a reticle is
  selected)
- **Notes section** (if the Notes field is non-empty) — rendered at the bottom
  after the trajectory table; each newline in the field becomes a separate line
- Date of generation

**SFP reticles get a second page**, *Holdovers by Magnification*: the reticle
with this load's holdover dots at each power from the scope's lowest to its
calibrated magnification — 0.5× steps when they fit, otherwise the smallest
wider step, up to 10 panels (a letter page). Save writes it as a second JPEG
(`…_p2.jpg`), Share sends both images, and Print prints two pages.

## Easter eggs

Tap the **Ammunition** section label five times quickly to play a synthesized gunshot sound.

## Things to add next

- Frickin Laser Beams.

## Code quality

Zero Android Studio warnings (since v1.75):
- Shared code is pure Kotlin: no `java.*`, `android.*`, `String.format` or
  `Locale`; numbers are formatted with the locale-independent `fmt()`
- Kotlin stdlib used for math (`roundToInt`, `abs`, `floor`)
- No unused parameters, no shadowed lambdas, all locals lowercase
- `MPBR`, `reticle`, `holdunder`, `Traj`, and date-format tokens added to
  the project spellcheck dictionary (`.idea/dictionaries/project.xml`)
