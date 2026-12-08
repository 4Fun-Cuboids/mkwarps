# MkWarps

> **Vibe warning:** This plugin was vibe-coded. I have not reviewed the code and take no responsibility for any bugs, data loss, or issues caused by running it. Use at your own risk.

PaperMC 26.3 plugin for player warps (`/pwarp`, `/wtp`) created by crafting and placing **Zakrzywiacz czasoprzestrzeni**.

## Commands & Permissions

- `/pwarp` — open player warps GUI and view the crafting recipe.
- `/wtp <nazwa>` (`/przenies`, `/ptp`, `/tl`) — teleport to a warp after waiting 5 seconds without moving.
- `/mkwarps` (`/pwarphelp`, `/pwarp help`) — show interactive plugin help (`mkwarps.help`, `true`).
- `/mkwarps give [gracz] [ilość]` — give **Zakrzywiacz czasoprzestrzeni** warp blocks (`mkwarps.admin`, `op`).
- `mkwarps.admin` (`op`) — edit or delete any player's warp and give warp blocks.

## Creating & Editing Warps

Craft **Zakrzywiacz czasoprzestrzeni** in a Crafting Table from `2× Emerald Block`, `3× Ender Pearl`, and `4× Blaze Powder` (vertical or rotated 90°):

```text
B P B      B E B
E P E  or  P P P
B P B      B E B
```

Place the block to register your warp, then right-click the block (or right-click it in `/pwarp`) to edit its name or description, place an item into the empty symbol slot to set its icon (removable anytime and dropped if the block is broken), or delete it. Crouch (Shift) while standing on any warp block to open the `/pwarp` menu.

## Configuration

- `plugins/MkWarps/config.yml` — warp storage and settings (`name-length.min` / `name-length.max`, default `3..32`).
- `plugins/MkWarps/messages.yml` — MiniMessage translations (Polish by default).

## Build & Dev Server

Requires Java 25.

```bash
make build   # builds build/libs/MkWarps-1.0.0.jar
make server  # sets up and starts a local Paper 26.3 dev server
```

## License

[GNU GPL v3.0](LICENSE)
