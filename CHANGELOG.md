# Changelog

All notable changes to BurstPick. Format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

Versions are derived from git, not edited by hand: `versionCode` comes from the
commit count and `versionName` from a `v*` tag, or `0.1.0-dev.<count>` when
untagged. See `docs/INSTALLING.md` for which build to install.

## [Unreleased]

### Added

- **Pinch-to-zoom.** The camera had no gesture at all; zoom could only jump
  between chips.
- **Zoom now changes lens, not just crop.** Crossing a ladder stop (0.5× / 1× /
  2× / 5×) rebinds to the matching physical sensor via
  `CameraSelector.setLensCategory`, so long zoom is optical instead of a
  magnified wide shot. Devices with one sensor keep digital zoom.
- **Continuous zoom slider** alongside the lens chips.
- `docs/INSTALLING.md` explaining the debug/release install channels and why
  switching between them requires an uninstall.

### Fixed

- **The app can now be updated in place.** `versionCode` was hard-coded to `1`,
  so Android treated every new build as a downgrade and refused to install it
  over the previous one (`INSTALL_FAILED_VERSION_DOWNGRADE`). It is now derived
  from the git commit count, so it rises with every commit.
- **Sliders no longer fight the finger.** Their `SliderState` was rebuilt on
  every value change, so the drag was reset each frame. Applies to the batch
  delay, metric weights and thresholds.
- CI checked out a shallow clone, which would have made the derived version
  code `1` on every build. Both workflows now fetch full history and tags.

### Removed

- `CameraControls.kt`, an orphaned file holding a zoom slider and HDR toggle
  that no screen referenced. Its presence made "there is a slider somewhere"
  show up in code searches while the live UI had only chips.
