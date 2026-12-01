# AudioFX

## LightningOS: Material 3 Expressive

<p align="center"><img src="screenshots/audiofx_demo.gif" width="260"></p>

![AudioFX screenshots](screenshots/audiofx_screenshots.png)


This fork of LineageOS AudioFX has a Material 3 Expressive redesign and extra sound features.

**Look**
- Dark Material You surfaces that follow your wallpaper colours (Android 12+; preset colours are harmonised with them)
- Presets sit on a rounded card tinted with each preset's colour
- Wide, pill-shaped EQ bars spread across the card
- Reverb, Bass and Virtualiser get their own tiles and cards

**Presets**
- A chip row under the card jumps straight to any preset
- It follows your swipes and includes custom presets
- A smooth curve links the bar tops, and an Undo pops up after dragging bars or switching presets
- Hold the compare tile to hear the sound without effects

**Sound** (tap the Sound tile)
- Profiles: Music, Movie, Game and Voice. Each sets bass, virtualiser, loudness, leveller and dialogue together
- Personal sound: a hearing test (pulsed tones at 250 Hz to 8 kHz) compared with the ISO 226 threshold of hearing, turned into a "Personal sound" EQ preset with the half-gain rule
- Headphone correction: pick your model from over 6,000 AutoEq results (10-band, best measurement source per model), with a strength slider; saved per output
- Loudness boost (Android's LoudnessEnhancer)
- Audio engine card: lists each effect's implementations on the device (vendor/DSP or Android software)
- Volume leveller and dialogue enhancer (Android's DynamicsProcessing)
- Spatial audio toggle on devices that support it
- Left/right balance and night mode (manual, or automatic from 10 pm to 7 am)
- Mono audio (system setting)
- Precision bass: a low shelf (or low cut) with an exact cutoff from 20 to 300 Hz, built on a 2-band crossover
- Soft-knee limiting (0 to 12 dB knee, hard limiter as a backstop) and bit-perfect passthrough: neutral effects switch off completely instead of running at unity gain
- Mastering: auto headroom (pre-attenuation by the peak boost), a −1 dBFS safety limiter, output gain, and ISO 226:2003 loudness compensation that follows the media volume
- Optional 10-band equaliser (31 Hz to 16 kHz) on DynamicsProcessing; presets convert both ways
- Per-app profiles, plus automatic Movie and Game profiles for video and game audio
- Each output (speaker, wired, every Bluetooth headset) remembers its own settings

**Extras**
- Live spectrum behind the EQ bars (Sound sheet → Live spectrum)
- Export and import custom presets as a JSON file (top-bar menu)
- Back up and restore every AudioFX setting (all outputs, presets, profiles) as one file
- Home screen widget with an on/off pill and the four profiles
- Equaliser widget: tap the bars to open a floating equaliser over the home screen with draggable bars and preset chips

**Quick Settings**
- AudioFX tile: turn effects on or off for the current output
- Sound profile tile: cycle Music, Movie, Game and Voice
- Long-press either tile to open AudioFX

**Output**
- The top bar shows the current output (Speaker, Headphones, Bluetooth) as a pill
- Tap the pill to switch outputs

**Building**
- In the ROM tree: `m AudioFX` (platform-signed, as before)
- For quick UI testing: `./gradlew :app:assembleDebug`. This builds a separate `org.lineageos.audiofx.dev` app. Audio effects may not apply in that build, because it isn't a system app.

A "What's new" screen lists the changes. Open it from the menu in the top bar.

## Credits

Headphone correction data comes from [AutoEq](https://github.com/jaakkopasanen/AutoEq) by Jaakko Pasanen, MIT licence (bundled as `res/raw/autoeq.tsv`; the licence text ships as `res/raw/autoeq_license.txt`). Measurements are by oratory1990, crinacle, Rtings, Innerfidelity and the other sources credited in AutoEq.

**Frosted glass** (⋮ → Frosted glass)
- A blurred, slowly drifting backdrop in your wallpaper colours glows through translucent frosted cards and controls. Remembered
