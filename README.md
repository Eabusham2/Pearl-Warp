<img src="src/main/resources/assets/pearlwarp/icon.png" alt="Pearl Warp icon" width="128" align="right">

# Pearl Warp

A client-side Fabric mod for **Minecraft Java Edition 1.21.11**. Watch your ender pearl land: your field of view widens just before contact, then the camera glides to the landing point in **110 ms**. The rest of the flight looks normal.

![A thrown ender pearl a tick before it lands, with the view already widening](docs/images/pearl-about-to-land.png)

| Normal view, then the lens widening just before contact | Throw and glide, 4× slower |
|---|---|
| ![Normal view, then the lens widening just before contact](docs/images/normal-view-vs-lens-widening.png) | ![A pearl throw and the camera glide, slowed down 4 times](docs/images/throw-and-glide-slow-motion.gif) |

<sub>Real in-game frames from Minecraft 1.21.11 with Pearl Warp, captured by the [Screenshots workflow](.github/workflows/screenshots.yml).</sub>

## Install

1. Select or install [Fabric Loader](https://fabricmc.net/use/installer/) **0.18.4 or newer** for **1.21.11**.
2. Download the mod JAR from the [latest release](https://github.com/Eabusham2/Pearl-Warp/releases/latest). Put it and [Fabric API for 1.21.11](https://modrinth.com/mod/fabric-api/versions?g=1.21.11) in that profile's `mods` folder.
3. Launch the Fabric profile. No keybind, shader pack, server install, or Flashback installation is needed.

## How it works

**When does it play?** Your **Render Distance** slider sets the range: 8 chunks is 128 blocks, 24 chunks is 384 blocks. Changing it in Video Settings takes effect in-game. The destination must be within that straight-line 3D distance of both the throw and the player at landing. The mod looks ahead just **two game ticks** (up to 0.1 s at normal speed). The lead-in requires both the pearl and its expected contact point to be on screen, with a clear line of sight. Look away or throw over a wall that hides the landing, and the normal teleport happens without the warp.

For the **full warp**, Minecraft must have drawn your airborne pearl in a recent unobstructed world frame before impact. Visibility is checked from the **departure side**, even if packets arrive in a different order. Your own pearl stays drawable out to the configured range while the server tracks it; the glide still waits for the confirmed teleport.

**Point-blank throws** have their own landing cue. If the pearl is about to hit within 2.5 blocks of release and you're looking at the unobstructed contact, even a flight too short to draw gets a small pulse *after* the confirmed teleport. Its peak is **⅛** of the normal FOV boost (2° by default), with at most **0.15 blocks** of camera travel for up to **80 ms**. Both effects respect your existing strength settings. A long throw that returns to your feet doesn't count as point-blank.

If you lose sight **during** a glide, travel stops. The last visible world frame blends into the live landing view over 80 ms, so the camera never needs to fly through new cover. The HUD and your controls stay live. A landing hidden from the outset has no transition.

## Tune the effect

After the first launch, edit `config/pearlwarp.properties` in the same profile and restart Minecraft for these optional settings.

| Setting | Default | What it changes |
| --- | ---: | --- |
| `enabled` | `true` | Set to `false` to disable Pearl Warp. |
| `durationMs` | `110` | Length of the glide after impact (50–600 ms). Does not extend the pre-impact window. |
| `fovBoostDegrees` | `16` | Peak extra world FOV (0–35°). Set to `0` for camera travel only. |
| `cameraTravel` | `1.0` | Fraction of the jump to glide across (0–1). Set to `0` for FOV only. |

Minecraft's **FOV Effects** slider scales the lens pulse; **Distortion Effects** scales the glide. Your saved FOV, hand projection, aim, and gameplay position are unchanged.

At a pearl landing, Minecraft's dark “inside a block” overlay uses the camera center, including after the glide ends or when the landing was hidden. Brushing a wall with the corner of your head doesn't black out the view. A camera actually inside opaque stone still gets the overlay.

## Compatibility

Pearl Warp uses vanilla client events and needs no server mod. If a server hides the pearl or replaces its teleport, the camera glide needs the matching vanilla confirmation to play. Muting the game is fine. This is a Flashback-style effect for **live gameplay**, not a replay editor or a writer of Flashback keyframes.

The installable JAR was tested on 1.21.11 with Fabric API 0.141.3, both on its own and alongside **Flashback 0.39.10**.

## Build and release

With JDK 21: `./gradlew build` (Windows: `gradlew.bat build`). The installable, remapped JAR is in `build/libs/`.

To publish the next release, bump `mod_version` in `gradle.properties` (for example, from `1.0.0` to `1.0.1`) and push the change to `main`. [GitHub Actions](.github/workflows/release.yml) builds the Fabric 1.21.11 JAR, tags the commit `v<mod_version>`, and publishes the JAR as the latest GitHub Release. Other pushes do not publish a new version. You can rerun the workflow manually on `main` to retry a release.

## Search keywords (ignore)

`pearl-warp`, `minecraft`, `minecraft-java`, `minecraft-1-21-11`, `fabric`, `fabric-mod`,
`fabric-api`, `client-side`, `ender-pearl`, `teleport-effects`, `camera-animation`, `camera-glide`,
`field-of-view`, `fov-effects`, `visual-effects`, `line-of-sight`, `render-distance`, `configurable-effects`,
`properties-config`, `java`, `java-21`, `gradle`, `live-gameplay`, `point-blank`
