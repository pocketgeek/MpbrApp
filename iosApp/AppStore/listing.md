# App Store listing — MPBR Calculator (iOS)

Copy for App Store Connect → your app → the version page / App Information.
Character limits are Apple's. Screenshots are in `screenshots/` next to this file.

## App Information

- **Subtitle** (max 30): `Point blank range & DOPE cards`
- **Primary category:** Sports — **Secondary:** Utilities
- **Privacy Policy URL:** https://github.com/pocketgeek/MpbrApp/blob/main/PRIVACY.md
- **Support URL:** https://github.com/pocketgeek/MpbrApp/issues
- **Copyright:** `2026 <your name>`

## Promotional Text (max 170, can be changed any time without review)

Find your maximum point blank range in seconds and print a DOPE card with your scope's reticle and color-coded holdovers. 363 factory loads, G1/G7 drag, wind.

## Description (max 4000)

MPBR Calculator finds the maximum point blank range for your rifle, pistol or shotgun load: the zero that keeps every shot inside your vital zone from the muzzle out to the farthest possible distance, so you can hold dead-on without thinking about range.

PICK A LOAD
• 363 factory ammunition presets across rifle, rimfire, pistol and shotgun, chosen by type, caliber and load
• Or enter your own muzzle velocity, ballistic coefficient, bullet weight and sight height
• G1 or G7 drag model

ACCOUNT FOR CONDITIONS
• Altitude, temperature and humidity corrections to air density
• Full-value crosswind drift and headwind/tailwind effects
• Imperial or metric units

SEE THE RESULTS
• Near zero, far zero, maximum ordinate and maximum point blank range
• Velocity and energy at each zero and at MPBR, plus bore angle
• Trajectory table with drop, holdover and wind drift in MOA and MIL, over the range and step you choose (out to 2,000 yards)
• Optional target distance with drop, holdover, velocity and energy at that exact range

DOPE CARDS WITH YOUR RETICLE
• 188 scope and red-dot reticles, drawn from the manufacturers' subtension diagrams
• Color-coded holdover dots placed where the bullet actually lands on the reticle, including wind drift
• Second-focal-plane reticles rescaled to the magnification you're actually using
• Save the DOPE card to Photos, share it, or print it, with your own title and notes

SESSIONS
• Save complete setups and load them again later

Private by design: no account, no ads, no tracking, and no internet connection — everything stays on your device.

MPBR Calculator is a planning aid. Always confirm your zero and holdovers on the range with your own rifle and ammunition, and follow all firearm safety rules and local laws.

## Keywords (max 100, comma-separated, no spaces after commas)

`ballistics,MPBR,point blank,trajectory,DOPE,holdover,zero,rifle,hunting,reticle,MOA,MIL,drop,wind`

(No manufacturer or competitor names: Apple rejects trademarked terms in keywords.)

## What's New

First version (2.18): `First iOS release.`

2.31 (the previous iOS release was 2.24, so this covers everything since):

```
- New reticle picker: choose by Vendor, Reticle and Version, and the card prints exactly what you picked
- 188 reticles (was 37): Vortex, Leupold, Burris, SIG, Nightforce, Athlon, Trijicon, Primary Arms, Nikon, Zeiss, Bushnell, Kahles, Schmidt & Bender, Steiner, Aimpoint and more, each drawn from its maker's own sheet or manual
- Second-focal-plane scopes get a second DOPE page showing your holdovers at each magnification
- "Default" buttons restore a load's factory velocity, BC, weight, sight height and vital zone after you edit them
- Vortex EBR-7C, AR-BDC3 and Dead-Hold BDC redrawn from Vortex's own sheets; Dead-Hold BDC is now per scope, so holdovers are right on every model
- Fixed holdover labels that printed on top of each other
```

## App Privacy (App Store Connect → App Privacy)

- "Do you or your third-party partners collect data from this app?" → **No, we do not collect data from this app.** → label shows **Data Not Collected**.
- Matches `iosApp/iosApp/PrivacyInfo.xcprivacy` (no tracking, no collected data types).

## Age Rating

Answer the questionnaire truthfully. The app has no violence, mature content, user-generated content, web access, chat, gambling or in-app purchases; it is a ballistics calculator, so answer any question about weapons according to Apple's current wording.

## App Review Information

- **Sign-in required:** No.
- **Notes:** "No account or network access. To try it: keep the default M80 load, optionally pick a reticle (Vendor EOTech, Reticle MR5, Version "MRAD, FFP"), tap Calculate, then scroll to the results, reticle card and trajectory table. Save DOPE Chart asks for add-only Photos access."
- **Contact:** your name, phone and email (shown only to Apple).

### Review notes (as sent with 2.31; first written for the 2.1 "Information Needed" reply to the 2.18 review, 2026-11-22)

Apple asked for a screen recording on a physical device plus items 2–6 below in the
Notes field. The recording goes in App Review Information → Attachment.

```
1. SCREEN RECORDING: attached. It was recorded for our first submission, on a physical Apple Silicon Mac (MacBook, macOS 27.2.1) running version 2.18 (build 118) from TestFlight in its iPad-app mode; we don't own an iPhone or iPad. The flow is unchanged in this version, except that the reticle is now chosen in three steps (Vendor, Reticle, Version) instead of from one list. It starts by launching the app from TestFlight and shows the whole flow: choosing a load and a reticle, entering wind, Calculate, the results, the reticle card and the trajectory table, then Save DOPE Chart (add-only Photos permission), Share, Print, and saving and loading a session. The app has no accounts, user-generated content or paid content.

2. PURPOSE AND AUDIENCE: MPBR Calculator is an offline ballistics calculator for hunters and target shooters. The user picks a rifle, pistol or shotgun load, either one of 363 factory presets or their own velocity, ballistic coefficient and sight height, and enters local conditions. The app then computes the maximum point blank range: the zero that keeps the bullet inside the target's vital zone from the muzzle out to the longest possible distance. It also gives a trajectory table with drop, holdover and wind drift, and a printable range card ("DOPE card") that marks the holdovers on a drawing of the user's scope reticle. This replaces working out holdovers by hand or from printed tables. It helps shooters plan accurate, ethical shots and confirm them on the range.

3. SETUP AND MAIN FEATURES: No login, account, purchase or sample files are needed. Launch the app; the M80 (7.62x51) load is preselected.
 a) Optional: change the load with the Type, Caliber and Load pickers, or pick a reticle with the Vendor, Reticle and Version pickers (for example EOTech, then MR5, then "MRAD, FFP").
 b) Optional: enter a crosswind (for example 10 mph).
 c) Tap Calculate, then scroll down to the results, the reticle card and the trajectory table.
 d) Save DOPE Chart saves the card to Photos (add-only access). Share and Print export it.
 e) The disk and folder icons at the top save and load sessions.

4. EXTERNAL SERVICES: None. The app makes no network connections and contains no third-party SDKs, analytics, advertising, authentication, payment or AI services. All calculations run on the device.

5. REGIONAL DIFFERENCES: None. The app works the same in every region. Imperial or metric units are a setting inside the app.

6. REGULATED INDUSTRY / THIRD-PARTY MATERIAL: The app does not sell, advertise or link to firearms, ammunition or accessories, and it has no store, links or purchases. Ammunition presets contain published factory specifications (velocity, ballistic coefficient, bullet weight). Manufacturer, cartridge and reticle names appear only to identify the product those numbers describe. Every reticle illustration is an original drawing made by the developer from published subtension measurements; the app contains no manufacturer artwork, logos or photos. The app is not affiliated with or endorsed by any manufacturer.
```

## Pricing and Availability

- Price: your choice (Free needs only the standard agreement; paid needs the Paid Apps agreement plus tax and banking).
- "iPhone and iPad Apps on Apple Silicon Macs": keep enabled (tested on a MacBook through TestFlight).
