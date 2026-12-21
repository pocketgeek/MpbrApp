# MPBR Calculator

An Android and iOS app that computes Maximum Point Blank Range (MPBR), modeled after
shooterscalculator.com's MPBR tool. Uses a point-mass exterior ballistics
simulator with G1 or G7 drag, and supports altitude / temperature / humidity
atmospheric corrections, full-value crosswind drift, and headwind/tailwind drag effects.

Includes 363 factory ammo presets organized into color-coded categories
(rifle, rimfire, pistol, shotgun) and 41 scope reticles, with a configurable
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
<td align="center"><img src="screenshots/Screenshot_20260829-102400.MPBR%20Calculator.png" width="190"><br><em>Reticle preset dropdown by manufacturer</em></td>
</tr>
<tr>
<td align="center"><img src="screenshots/Screenshot_20260829-102401.MPBR%20Calculator.png" width="190"><br><em>SFP reticle selected with Current Magnification field (set to 6× on a 12×-calibrated scope)</em></td>
<td align="center"><img src="screenshots/Screenshot_20260829-102402.MPBR%20Calculator.png" width="190"><br><em>Atmosphere and trajectory table settings</em></td>
<td align="center"><img src="screenshots/Screenshot_20260829-102500.MPBR%20Calculator.png" width="190"><br><em>Results: holdover dots rescaled for 6× (half the reticle's 12× calibration), labeled "@ 6×" above the scope circle</em></td>
</tr>
<tr>
<td align="center"><img src="screenshots/Screenshot_20260829-102600.MPBR%20Calculator.png" width="190"><br><em>Trajectory table and Save DOPE Chart</em></td>
<td align="center"><img src="screenshots/DOPE_M80__7_62_51_NATO__20261206_195937.jpg" width="190"><br><em>Exported DOPE chart JPEG</em></td>
<td align="center"><img src="screenshots/DOPE_M80__7_62_51_NATO__20261206_195937_p2.jpg" width="190"><br><em>Page 2 for SFP reticles: holdovers at each magnification</em></td>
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
the atmosphere model, unit conversions, input validation, session JSON, and
that every ammo preset produces a valid result.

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
to "None". Selecting a reticle also removes the redundant MOA or MIL column
from the trajectory table (whichever unit the reticle doesn't use). Available
presets are all real manufacturer scopes:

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
Dead-Hold BDC (MOA, SFP) @ 6×"), on-screen and in the exported/printed
DOPE chart, so it's never ambiguous which power a saved chart reflects.
SFP reticles also add a second **Holdovers by Magnification** page to the DOPE
chart (see below).

Presets are sorted by manufacturer:

| Preset | Unit | Focal plane | Style | Details |
|---|---|---|---|---|
| <img src="screenshots/reticles/02_Burris_Fullfield_Ballistic_E3_MOA_SFP.png" width="90"> Burris Fullfield Ballistic E3 (MOA, SFP) | MOA | SFP (12×) | Ballistic E3 | Thin vertical (scope top → D=1 MOA stub above center) → thick horizontal bars (±4 MOA gap, ticks at 1/2/3/4 MOA) → BDC marks at 1.49/4.31/7.18 MOA (line widths ±1.5/2.5/3.5 MOA, windage dots ±1.54/2.42/3.38 MOA) → thick bottom post |
| <img src="screenshots/reticles/01_Burris_Fullfield_Plex_MOA_SFP.png" width="90"> Burris Fullfield Plex (MOA, SFP) | MOA | SFP (8×) | Duplex | Classic duplex: thick tapered posts tapering to short thin center crosshair; gap 0.35 MOA, post half-height 0.93 MOA, extends to ±10.6 MOA. Source: Burris subtension diagram |
| <img src="screenshots/reticles/03_Burris_RT_3_Ballistic_3X_MOA_3x.png" width="90"> Burris RT-3 Ballistic 3X (MOA, 3x) | MOA | 3× fixed (always accurate) | Ballistic 3X | Broken circle (300° arc, 60° gap at bottom) + center dot; thin BDC post with crossbar ticks at 6.1/9.5 MOA (400/500 yd, both 1.25 MOA half-width); graduated windage arms out to ±5 MOA, ticked every 1 MOA. Circle/dot size measured proportionally from the diagram (not dimensioned in Burris's own table); crossbar depths, half-widths, and post width read directly off the table. Source: burrisoptics.com/reticles/ballistic-3x (model AR-332) |
| <img src="screenshots/reticles/04_Burris_RT_6_Ballistic_AR_MIL_SFP.png" width="90"> Burris RT-6 Ballistic AR (MIL, SFP) | MIL | SFP (6×) | Ballistic 3X | Same broken-circle + BDC-post + windage-arm family as the RT-3 above, in mils. Circle: 1.125 mil radius, 0.125 mil center dot (both explicitly dimensioned, unlike RT-3's). BDC crossbars at 0.96/1.77/2.76 mil (300/400/500 yd) with per-row half-widths 0.75/1.25/1.0 mil — unlike RT-3 these are *not* uniform. Windage arms out to ±5 mil, ticked every 1 mil. Reticle renamed "Ballistic 5X" on Burris's current site but same design (confirmed via the diagram's own filename, `ballistic-ar-subtensions.png`). Source: burrisoptics.com/reticles/ballistic-5x |
| <img src="screenshots/reticles/05_EOTech_VUDU_HC1_MOA_SFP.png" width="90"> EOTech VUDU HC1 (MOA, SFP) | MOA | SFP (9×) | EOTech HC1 | Vudu 3-9×32. 1.2 MOA center dot, open center (arms start 2 MOA out); short hashes every 2 MOA at 4–10 MOA left/right/up and 4–20 MOA down; arms end in long bars at 12 MOA (left/right/top) and 22 MOA (bottom), plus a long bar at 12 MOA below. Source: EOTech sell sheet EOTKC02 (9× subtension table + artwork) and the HC1 reticle manual |
| <img src="screenshots/reticles/34_EOTech_VUDU_MD6_MOA_SFP.png" width="90"> EOTech VUDU MD6 (MOA, SFP) | MOA | SFP (9×) | EOTech MD6 | Vudu 3-9×32. Thin full crosshair, no center dot; short hashes at 2.5/7.5 MOA, long at every 5 MOA, 1 MOA fine marks over the last 4 MOA before tapered thick posts at 15 MOA (sides) and 30 MOA (bottom); plain top line. Source: EOTech sell sheet EOTKC02 |
| <img src="screenshots/reticles/06_EOTech_VUDU_MR5_MRAD_FFP.png" width="90"> EOTech VUDU MR5 (MRAD, FFP) | MIL | FFP (all mags) | EOTech MR5 tree | Vudu 4-12×36 FFP. 0.2 MRAD dot, open center, 4-segment speed ring (r 1.9 MRAD); numbered stadia 2–8 MRAD with half-MRAD ticks, tapered thick posts from ±8; capped top stub 1–3 MRAD; below center T-cap at 1, crosses at 2–7, cap at 8, half-MRAD dots between; dot tree to row 8, widest at ±4 MRAD. Measured from EOTech's own vector artwork (eotechinc.com product SVG) |
| <img src="screenshots/reticles/35_EOTech_VUDU_3_9x32_MR5_MRAD_SFP.png" width="90"> EOTech VUDU 3-9×32 MR5 (MRAD, SFP) | MIL | SFP (9×) | EOTech MR5 tree | Same etched MR5 reticle on the Vudu 3-9×32 SFP, accurate at 9×. Source: EOTech sell sheet EOTKC02 |
| <img src="screenshots/reticles/09_German_ZB26_ZB30_AA_Spider_Sight_MOA_1.png" width="90"> German ZB26/ZB30 AA Spider Sight (MOA, 1×) | MOA | 1× (always accurate) | Spider Sight | Outer ring + 4 crosshair spokes + small center ring + beads on all 4 spokes at ~45% radius + 4 diagonal tick marks at 45° on outer ring. Outer ring ≈ 370 MOA (7.92mm at 775 m/s, 300 km/h aircraft). Values estimated from physics and product photos — source document not located. Source: IMA/Aubrey product photos |
| <img src="screenshots/reticles/07_Firefield_RapidStrike_Circle_Dot_MOA_SFP.png" width="90"> Firefield RapidStrike Circle Dot (MOA, SFP) | MOA | SFP (6×) | Firefield Circle Dot | Ring open at the bottom (8.75 MOA across its centerline, 5.73 MOA opening = 18" IPSC target at 300 yd) + 1.34 MOA center dot (0–200 yd); thin post whose tip in the opening is the 300-yd hold; three hashes at 6.6/10.1/14.7 MOA for 400/500/600 yd, each one IPSC shoulder width wide at its range; thick bottom post. Measured from the vector diagram in the FF13070K user manual pp.11–12 |
| <img src="screenshots/reticles/08_Firefield_RapidStrike_CR1_1_10x24_MOA_SFP.png" width="90"> Firefield RapidStrike CR1 1-10x24 (MOA, SFP) | MOA | SFP (10×) | Firefield Circle Dot | Same etched design as the 1-6×24 Circle Dot, with the same MOA values at 10×: ring open at the bottom (5.73 MOA opening = 18" IPSC target at 300 yd) + 1.34 MOA center dot (0–200 yd); post tip in the opening is the 300-yd hold; hashes at 6.6/10.1/14.7 MOA for 400/500/600 yd; thick bottom post. Measured from the vector diagram in the FF13075 user manual p.14 |
| <img src="screenshots/reticles/12_Holosun_507_COMP_2_MOA_8_20_32_MOA_CRS.png" width="90"> Holosun 507 COMP (2 MOA / 8-20-32 MOA CRS) | MOA | 1× (always accurate) | Circle-dot | Three concentric rings at 8/20/32 MOA + 2 MOA center dot; cardinal tick marks on outermost ring. CRS lets shooter select any single ring or combine all three |
| <img src="screenshots/reticles/13_Holosun_507_COMP_32_MOA_ring_only.png" width="90"> Holosun 507 COMP (32 MOA ring only) | MOA | 1× (always accurate) | Circle-dot | 32 MOA ring only, no center dot; cardinal tick marks at 12/3/6/9 o'clock |
| <img src="screenshots/reticles/14_Holosun_507K_2_MOA_32_MOA.png" width="90"> Holosun 507K (2 MOA / 32 MOA) | MOA | 1× (always accurate) | Circle-dot | 32 MOA ring + 2 MOA center dot; cardinal tick marks at 12/3/6/9 o'clock |
| <img src="screenshots/reticles/15_Holosun_507K_32_MOA_ring_only.png" width="90"> Holosun 507K (32 MOA ring only) | MOA | 1× (always accurate) | Circle-dot | 32 MOA ring only, no center dot; cardinal tick marks at 12/3/6/9 o'clock |
| <img src="screenshots/reticles/10_Holosun_510C_2_MOA_65_MOA.png" width="90"> Holosun 510C (2 MOA / 65 MOA) | MOA | 1× (always accurate) | Circle-dot | 65 MOA ring + 2 MOA center dot + cardinal tick marks at 12/3/6/9 o'clock |
| <img src="screenshots/reticles/11_Holosun_510C_65_MOA_ring_only.png" width="90"> Holosun 510C (65 MOA ring only) | MOA | 1× (always accurate) | Circle-dot | 65 MOA ring only, no center dot; cardinal tick marks at 12/3/6/9 o'clock |
| <img src="screenshots/reticles/16_Leupold_VX_Freedom_MOA_Ring_1_5_4x20_MOA_SFP.png" width="90"> Leupold VX-Freedom MOA-Ring 1.5-4x20 (MOA, SFP) | MOA | SFP (4×) | Ring BDC | 40 MOA ring + 3.4 MOA center circle + full crosshair; lead/windage tick marks at ±6.5 and ±13.0 MOA on H arm; fine BDC ticks at 5 MOA spacing (5–35 MOA); tapered thick post from 40 MOA (4.5 MOA wide) to scope edge (8.9 MOA wide). Source: Leupold MOA-Ring reticle diagram (2021) |
| <img src="screenshots/reticles/37_Primary_Arms_GLx_2X_ACSS_CQB_M5_5_56_MOA_2.png" width="90"> Primary Arms GLx 2X ACSS CQB-M5 5.56 (MOA, 2×) | MOA | 2× fixed (always accurate) | ACSS CQB-M5 | Thick horseshoe (12.1–16.6 MOA radius, open at bottom; outer edge = 8.6 mph lead) around a 2.9 MOA wide chevron (tip = 50/200 yd zero, leg bottoms = 300 yd); BDC dots at 5.0/8.6 MOA (400/500 yd); ranging bars at 20.0/25.6/28.9 MOA (base bar at 42.3 MOA, off-view). Measured from the GLx 2X reticle manual artwork, scaled by the 18" ranging bars |
| <img src="screenshots/reticles/17_SIG_Sauer_Tango_SPR_BDC1_MOA_SFP.png" width="90"> SIG Sauer Tango SPR BDC1 (MOA, SFP) | MOA | SFP (4×) | BDC | Thick H posts at ±10 MOA; holdover marks at 3.75/6.50/9.50/14.50 MOA; thin crosshair with 0.25 MOA ticks. Source: Tango SPR manual p.16 |
| <img src="screenshots/reticles/18_SIG_Sauer_Tango_SPR_FL_4_MOA_SFP.png" width="90"> SIG Sauer Tango SPR FL-4 (MOA, SFP) | MOA | SFP (4×) | FL-4 | Thin crosshair with two filled horizontal reference triangles per side at ±3.13/±5.95 MOA, plus plain hashes at ±9.37/±13.48 MOA (9.37 was missing until a 400 DPI re-check of the manual); lower BDC stadia at 2.86/3.44/4.30/5.73 MOA with 0.75 MOA half-widths; lower post to 20.22 MOA with 15° included tip angle. Open outlines in the source diagram are dimensional callouts, not reticle artwork. Source: Tango-SPR manual (25SIG3843_TANGO-SPR_Manual_7405579-01_R11.pdf) p.17 |
| <img src="screenshots/reticles/19_SIG_Sauer_Tango_MSR_MRAD_Milling_2_0_MRAD_FFP.png" width="90"> SIG Sauer Tango-MSR MRAD Milling 2.0 (MRAD, FFP) | MIL | FFP (all mags) | SIG MRAD Milling | Fine ladder crosshair: 0.2 MIL minor ticks, numbered every 2 MIL out to ±14; short 4 MIL top post; thin vertical drop-lines hanging from each major windage tick straight down to 14 MIL (no horizontal rungs — not a mesh); thick outer posts beyond ±14 MIL. Dedicated drawing style, verified pixel-by-pixel against the manual diagram. Source: TANGO-MSR Operator's Manual p.28 |
| <img src="screenshots/reticles/20_SIG_Sauer_Tango_MSR_MOA_Milling_2_0_MOA_FFP.png" width="90"> SIG Sauer Tango-MSR MOA Milling 2.0 (MOA, FFP) | MOA | FFP (all mags) | SIG MOA Milling | Plain 4-way ladder/comb crosshair — no drop-lines, distinct design from the MRAD version: 0.5 MOA minor ticks, numbered every 2 MOA out to ±30; short 10 MOA top post, long 32 MOA bottom post (hardcoded from the diagram); thick outer posts beyond ±30 MOA / 32 MOA below center. Source: TANGO-MSR Operator's Manual p.30 |
| <img src="screenshots/reticles/21_Trijicon_ACOG_TA31_Donut_MOA_4.png" width="90"> Trijicon ACOG TA31 Donut (MOA, 4×) | MOA | 4× fixed (always accurate) | ACOG Donut | ~2 MOA radius illuminated ring + center dot; top of ring = 100m POA; BDC stadia at 400/500/600/700/800m (widths ±2.08/1.66/1.39/1.19/1.04 MOA for 19" shoulder ranging). Holdover depths from M855 at 100m zero — verify against Trijicon subtension card. Source: ACOG Operator's Manual pp.26–28 |
| <img src="screenshots/reticles/22_U_S_2_36_Bazooka_D7161556_MOA_1.png" width="90"> U.S. 2.36" Bazooka D7161556 (MOA, 1×) | MOA | 1× (always accurate) | Lead Rings | Thin crosshair + 4 concentric lead rings at ~190/380/570/760 MOA for 10/20/30/40 mph crossing targets. Ring radii derived from rocket muzzle velocity (265 ft/s): lead_mils = V_mph × 5.536 mils (range-independent). Exact subtensions from TB 9-294-9 not yet confirmed. Source: TM 9-294, SARCO product description |
| <img src="screenshots/reticles/23_UUQ_Ranger_ER_Arrow_BDC_MOA_3.png" width="90"> UUQ Ranger ER Arrow BDC (MOA, 3×) | MOA | 3× fixed (always accurate) | Chevron BDC | Upward fiber-optic chevron (∧) at center; separated H arm segments at ±5/7.5/10/13 MOA with I-beam ticks; V post below chevron only with 1 MOA minor ticks labeled at 4/6/8/10 MOA. Calibrated for .22LR/.223/.308 at 100 yd zero. Source: UUQ product page reticle diagram |
| <img src="screenshots/reticles/24_Viridian_MDS25_BRC_MOA_1.png" width="90"> Viridian MDS25 BRC (MOA, 1×) | MOA | 1× (always accurate) | BRC | 3 MOA center dot (50/200 yd); holdunder dots ≈7 MOA (15 yd) and ≈25 MOA (7 yd) below; inward chevrons for ranging. Dot positions estimated — exact MOA not published by Viridian |
| <img src="screenshots/reticles/25_Vortex_Dead_Hold_BDC_MOA_SFP.png" width="90"> Vortex Dead-Hold BDC (MOA, SFP) | MOA | SFP (max mag) | BDC | Shared across Vortex SFP scopes using this reticle (Viper, 3.5-10×50, Crossfire II 4-12x44, etc. — same physical reticle per Vortex's own scope-model-agnostic manual). Holdover hashmarks: 1.5 / 4.5 / 7.5 MOA; windage ±2 / ±4 / ±6 / ±8 MOA (4th mark added after re-checking the manual's windage diagram); thick outer posts begin at 11 MOA (the post's top edge, not a 4th hashmark). Source: Vortex Dead-Hold BDC MOA reticle manual (M-00240-1) |
| <img src="screenshots/reticles/36_Vortex_Dead_Hold_2A_BDC_1_4x24_MOA_SFP.png" width="90"> Vortex Dead-Hold 2A BDC 1-4x24 (MOA, SFP) | MOA | SFP (4×) | Vortex Dead-Hold 2A | Crossfire HD 1-4×24 (Illuminated Dead-Hold 2A BDC). A different etching from the Dead-Hold BDC above: 2 MOA illuminated center dot, open center (thin arms start 2 MOA out; top of the bottom thin post is the first aiming point); BDC hashes at 4.6 / 7.9 MOA; bottom thick post from 11.4 MOA, left/right/top posts from 12 MOA; windage hashes at ±4 / ±8 MOA. Source: Vortex subtension sheet for the CFR-1401i and reticle manual M-00397 |
| <img src="screenshots/reticles/26_Vortex_EBR_7C_MOA_FFP.png" width="90"> Vortex EBR-7C (MOA, FFP) | MOA | FFP (all mags) | Vortex EBR-7C tree | Venom 5-25×56 and Strike Eagle 5-25×56. 0.14 MOA center dot in an open center (arms start 0.5 MOA out). Left/right arms: ticks above the line every 1 MOA to 12 MOA with heavy bars hanging below at every even MOA, then a fine 0.5 MOA scale; numbered every 4 MOA. Top arm ticked every 1 MOA to 12 and every 0.5 MOA to 32 MOA, then a plain thin line. Dot tree: rows every 4 MOA from 4 to 36 MOA, each a line of small wind dots 1 MOA apart with a larger dot every 4 MOA, widening in steps (±8 MOA at row 4, ±12 at 8–12, ±16 at 16–20, ±20 at 24–28, ±24 at 32–36), numbered at both ends; thick bottom post from 38 MOA. Horizontal stadia ends at 26 MOA; thick side posts from 30 MOA. Measured from the vector artwork in Vortex reticle manuals M-00287-0 (Venom) and M-00270-0 (Strike Eagle) |
| <img src="screenshots/reticles/27_Vortex_EBR_7C_MRAD_FFP.png" width="90"> Vortex EBR-7C (MRAD, FFP) | MIL | FFP (all mags) | Vortex EBR-7C tree | Venom 5-25×56 and Strike Eagle 5-25×56. 0.04 MRAD center dot in an open center (arms start 0.1 MRAD out). Left/right arms: ticks above the line every 0.2 MRAD to 4 MRAD with heavy bars hanging below at every half and whole MRAD, then a fine 0.1 MRAD scale; numbered 1–4, then every 2 MRAD. Top arm ticked every 0.5 MRAD to 4 and every 0.1 MRAD to 10 MRAD, then a plain thin line. Dot tree: rows every 1 MRAD from 1 to 10, each a line of small wind dots 0.2 MRAD apart with a larger dot every 1 MRAD, widening in steps (±2 MRAD at rows 1–2, ±3 at 3–4, ±4 at 5–6, ±5 at 7–8, ±6 at 9–10), numbered at both ends; thick bottom post from 11 MRAD. Horizontal stadia ends at 8 MRAD; thick side posts from 9 MRAD with a thin cross tick at 10. Measured from the vector artwork in Vortex reticle manuals M-00286-0 (Venom) and M-00271-0 (Strike Eagle) |
| <img src="screenshots/reticles/38_Vortex_EBR_7C_Razor_HD_Gen_II_MOA_FFP.png" width="90"> Vortex EBR-7C Razor HD Gen II (MOA, FFP) | MOA | FFP (all mags) | Vortex EBR-7C tree | Same center, vertical stadia and dot tree as the EBR-7C (MOA) above; on the Razor HD Gen II the horizontal stadia runs to 32 MOA and the thick side posts start at 32.5 MOA. Measured from the vector artwork in Vortex reticle manual M-00247-0 |
| <img src="screenshots/reticles/39_Vortex_EBR_7C_Razor_HD_Gen_II_MRAD_FFP.png" width="90"> Vortex EBR-7C Razor HD Gen II (MRAD, FFP) | MIL | FFP (all mags) | Vortex EBR-7C tree | Same center, vertical stadia and dot tree as the EBR-7C (MRAD) above; on the Razor HD Gen II the horizontal stadia runs to 10 MRAD and the thick side posts start at 10.1 MRAD. Measured from the vector artwork in Vortex reticle manual M-00248-0 |
| <img src="screenshots/reticles/32_Vortex_EBR_2C_MOA_FFP.png" width="90"> Vortex EBR-2C (MOA, FFP) | MOA | FFP (all mags) | Vortex EBR-2C MOA tree | Genuinely different design from EBR-7C, not just a rescale: open center (.25 MOA gap), fine dot-grid tree (0.3 MOA dot pitch) rows every 4 MOA to 36 MOA, horizontal numbered ticks at 2x the vertical spacing (every 8 MOA vs every 4 MOA), thick posts on left/right/bottom only (no top post). Diamondback Tactical 4-16x44 FFP. Source: Vortex EBR-2C MOA reticle manual (M-00209-1) |
| <img src="screenshots/reticles/33_Vortex_EBR_2C_MRAD_FFP.png" width="90"> Vortex EBR-2C (MRAD, FFP) | MIL | FFP (all mags) | Vortex EBR-2C MRAD tree | Same family as the MOA version above with its own asymmetry: dot-tree rows every 1 mil (twice as dense as the numbered ticks, which are every 2 mil on both axes here — unlike the MOA version's 2x horizontal spacing). Open center .06 mil gap; dot pitch .075 mil; thick posts left/right/bottom only at 9.1 mil. Diamondback Tactical 4-16x44 FFP. Source: Vortex EBR-2C MRAD reticle manual (M-00210-0) |
| <img src="screenshots/reticles/28_Vortex_Spitfire_AR_DRT_MOA_1.png" width="90"> Vortex Spitfire AR DRT (MOA, 1×) | MOA | 1× (always accurate) | DRT | 3 MOA center dot; inner ring 44 MOA ID / 6 MOA thick; outer ring 140 MOA ID / 3 MOA thick |
| <img src="screenshots/reticles/29_Vortex_Strike_Eagle_AR_BDC3_MOA_SFP.png" width="90"> Vortex Strike Eagle AR-BDC3 (MOA, SFP) | MOA | SFP (8×) | AR-BDC3 | 3-piece horseshoe (7.8–9.0 MOA radius, open at bottom) + 1 MOA center dot; open center — the vertical stadia starts at the 300 yd hash; BDC hashes at 2.4/5.6/9.5/14.7 MOA (300–600 yd) with short ticks between; 5/10/15 mph wind dots per row (10/15 only at 300 yd), rows numbered 4/5/6, "10" mph labels; 3/4/5/6 ranging ladder (18" shoulders) 30–37 MOA up and tapered edge posts from 32.7 MOA (outside the default view). Measured from the vector artwork in Vortex reticle manual M-00281-0, scaled by its 5.56 drop table |
| <img src="screenshots/reticles/40_Vortex_VMR_3_Viper_HD_3_15x44_MOA_SFP.png" width="90"> Vortex VMR-3 Viper HD 3-15x44 (MOA, SFP) | MOA | SFP (15×) | Vortex VMR-3 | Viper HD 3-15×44 (VPR-31502). Continuous thin crosshair (0.3 MOA) with a hash every 2 MOA on the left, right and bottom arms — 1.5 MOA long at every 4 MOA, 0.7 MOA long between — out to 16 MOA sideways and 28 MOA down; 1.7 MOA thick posts on the left and right from 18 MOA and at the bottom from 30 MOA; plain top line; 0.13 MOA illuminated center dot (too small to draw). Measured from the vector artwork of Vortex's subtension sheet for this scope (VTX_VPR-31502_VMR-3_MOA), valid at 15× per product manual M-00360 |
| <img src="screenshots/reticles/41_Vortex_VMR_3_Viper_HD_3_15x44_MRAD_SFP.png" width="90"> Vortex VMR-3 Viper HD 3-15x44 (MRAD, SFP) | MIL | SFP (15×) | Vortex VMR-3 | Viper HD 3-15×44 (VPR-31503). Same layout as the MOA reticle above with its own round MRAD values (not a conversion): 0.09 MRAD crosshair with a hash every 0.5 MRAD on the left, right and bottom arms — 0.4 MRAD long at every whole MRAD, 0.2 MRAD long between — out to 4.5 MRAD sideways and 8.5 MRAD down; 0.5 MRAD thick posts on the left and right from 5 MRAD and at the bottom from 9 MRAD; plain top line; 0.04 MRAD illuminated center dot (too small to draw). Measured from the vector artwork of Vortex's subtension sheet for this scope (VTX_VPR-31503_VMR-3_MRAD), valid at 15× |
| <img src="screenshots/reticles/30_Vortex_VMR_4_MOA_FFP.png" width="90"> Vortex VMR-4 (MOA, FFP) | MOA | FFP (all mags) | Vortex VMR-4 ladder | CORRECTED (was previously a dot-grid tree, an incorrect assumption carried over from the EBR-7C preset). Real design: ladder crosshair numbered 4–24 MOA (thick posts at ±24) with dotted windage drop-lines hanging from each major tick, dots growing with distance. Top arm (8 MOA) is an estimate. Source: Vortex Reticle Manual M-00358-0, pp.2-3. Viper HD 5-25×50 FFP |
| <img src="screenshots/reticles/31_Vortex_VMR_4_MRAD_FFP.png" width="90"> Vortex VMR-4 (MRAD, FFP) | MIL | FFP (all mags) | Vortex VMR-4 ladder | Same corrected design as the MOA version: ladder crosshair numbered 1–6 MRAD (thick posts at ±6) with dotted windage drop-lines. Top arm (4 MRAD) is an estimate. Source: Vortex Reticle Manual M-00359-0, pp.2-3. Viper HD 5-25×50 FFP |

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
