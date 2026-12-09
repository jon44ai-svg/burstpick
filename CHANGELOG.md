# Changelog

All notable changes to BurstPick. Format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

Versions are derived from git, not edited by hand: `versionCode` comes from the
commit count and `versionName` from a `v*` tag, or `0.1.0-dev.<count>` when
untagged. See `docs/INSTALLING.md` for which build to install.

## [Unreleased]

### Fixed

- **The app can now be updated in place.** `versionCode` was hard-coded to `1`,
  so Android treated every new build as a downgrade and refused to install it
  over the previous one (`INSTALL_FAILED_VERSION_DOWNGRADE`). It is now derived
  from the git commit count, so it rises with every commit.
- CI checked out a shallow clone, which would have made the derived version
  code `1` on every build. Both workflows now fetch full history and tags.

### Added

- `docs/INSTALLING.md` explaining the debug/release install channels and why
  switching between them requires an uninstall.
