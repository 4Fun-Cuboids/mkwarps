# MkWarps

> **Vibe warning:** This plugin was vibe-coded. I have not reviewed the code and take no responsibility for any bugs, data loss, or issues caused by running it. Use at your own risk.

PaperMC 26.3 plugin for player warps (`/pwarp`, `/wtp`).

## Commands & Permissions

- `/pwarp` — open player warps GUI (create a warp for 2 Emerald Blocks, edit/delete your own).
- `/wtp <nazwa>` (`/przenies`, `/ptp`, `/tl`) — teleport to a warp after waiting 5 seconds without moving.
- `/mkwarps` (`/pwarphelp`, `/pwarp help`) — show interactive plugin help (`mkwarps.help`, `true`).
- `mkwarps.admin` (`op`) — edit or delete any player's warp.

## Build & Dev Server

Requires Java 25.

```bash
make build   # builds build/libs/MkWarps-1.0.0.jar
make server  # sets up and starts a local Paper 26.3 dev server
```

## License

[Apache 2.0](LICENSE)
