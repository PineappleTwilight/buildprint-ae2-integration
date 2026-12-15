# BuildPrint AE2 Integration

A Minecraft 1.21.1 NeoForge compatibility mod that keeps BuildPrint's easy-place and printer materials stocked from Applied Energistics 2 ME storage through a functioning wireless terminal. It can also optionally mine printer mismatches with ordinary survival mechanics.

## Requirements

| Component | Version | Where required |
| --- | --- | --- |
| Minecraft | 1.21.1 | Client and server |
| NeoForge | 21.1.169 or newer | Client and server |
| Applied Energistics 2 | 19.2.x | Client and server |
| GuideME | 21.1.1 or newer | Client and server, as required by AE2 |
| BuildPrint | 0.2.0 or newer | Client only |
| BuildPrint AE2 Integration | 0.1.0 | Client and server |

AE2 does not provide an official legacy-Forge 1.21.1 release. This project targets **NeoForge**, not legacy Minecraft Forge and not Fabric.

## Installation

1. Install NeoForge 21.1 for Minecraft 1.21.1.
2. Put AE2, GuideME, and this mod in the `mods` folder on both the client and server.
3. Put BuildPrint in the client's `mods` folder. BuildPrint remains client-only.
4. Link and charge an AE2 wireless terminal, and keep it anywhere AE2's inventory search can find it: the ordinary 36 inventory slots or a compatible equipment slot such as Curios.
5. Stand within range of the linked ME Wireless Access Point, inside a visible schematic's bounds, and turn on BuildPrint easy place or its printer.

## How it works

On the configured client interval while easy place or the printer is active, the mod reads BuildPrint's stable public placement API. Automatic requests run only while the player's block position is inside a visible schematic's inclusive bounds in the current dimension.

The mod evaluates the complete expected block state with Minecraft's support rules. A material is requested only when at least one remaining nearby position can currently support it. This prevents lanterns, wall blocks, plants, and other dependent blocks from being supplied before their prerequisites exist. Eligible positions are prioritized by lower Y layer first and then distance to the player; the held item breaks equal-rank ties.

BuildPrint's decomposed material identities are preserved during these scans, including redstone, seeds, fluid buckets, wall variants, and multi-material cells such as potted plants. Manual autocrafting retains its separate block-item-only restriction.

The server uses AE2's own `WirelessTerminalMenuHost` and powered extraction path. It verifies terminal link status, access-point range, terminal battery, and network availability. Items move from existing ME stock into the player's ordinary inventory, and BuildPrint consumes them normally.

Requests describe desired totals rather than amounts to add. The server recalculates the real deficit for every request, so a duplicated request cannot duplicate items. Requests are limited to 16 item types, validated against the item registry, and rate-limited per player.

## Configuration

Both intervals use game ticks; 20 ticks are one second at the normal tick rate.

| Setting | Default | Range | Location and purpose |
| --- | --- | --- | --- |
| `restockIntervalTicks` | `10` | `1–200` | `config/buildprint_ae2-client.toml` on each client. Controls how often that player scans BuildPrint materials and requests restocking. |
| `printerAutoBreak` | `false` | `true` or `false` | `config/buildprint_ae2-client.toml` on each client. Opts in to normal-survival mining of printer mismatches with the best suitable hotbar tool. |
| `minimumRequestIntervalTicks` | `5` | `1–200` | `serverconfig/buildprint_ae2-server.toml` inside each world. Controls how often the server accepts a request from one player. |

For a dedicated server, the world configuration is normally `world/serverconfig/buildprint_ae2-server.toml`. For single-player, it is `saves/<world>/serverconfig/buildprint_ae2-server.toml` inside the game directory.

Changes apply to subsequent ticks and requests after NeoForge reloads the file; no restart is required. If the client interval is shorter than the server minimum, the server ignores requests that arrive too early. Use a client interval greater than or equal to the server minimum to avoid unnecessary packets.

## Printer auto-break

Auto-break is **disabled by default**. Enable it explicitly on each client:

```toml
printerAutoBreak = true
```

While BuildPrint's printer is active in survival mode, auto-break targets `WRONG_BLOCK` and `WRONG_STATE` positions. It does not clear `EXTRA` blocks, mine in adventure/creative/spectator mode, or run over an open screen or manual attack input.

The controller considers all nine hotbar slots, including Efficiency and other main-hand mining-efficiency modifiers, and prefers the current slot on speed ties. BuildPrint-protected slots are respected. It never rearranges inventory or uses off-hotbar tools. A block that requires a correct harvesting tool is skipped when no suitable hotbar stack is available.

Mining uses Minecraft's normal start/continue/stop interaction path: ordinary mining time, tool durability, reach, line of sight, harvest checks, server protection, and server-authoritative drops still apply. No custom break packet or direct client-side world removal is used.

For safety, auto-break skips:

- Block entities, TNT, fluids and waterlogged blocks, and unbreakable blocks.
- Unloaded, unreachable, or occluded positions.
- Cells where overlapping visible placements expect the current block, air, different replacements, or an unverifiable state.
- Targets whose live block or expected schematic state changed since selection.

Only one target is mined at a time. Immediate denials and detected server rollbacks use a 20-tick-per-failure retry cooldown capped at 200 ticks. The previous selected slot is restored only while automation still owns the selection; an external slot change is not overridden.

## Autocrafting

Autocrafting is controlled by the server and is **disabled by default**:

```toml
autocraftMissingBlocks = false
```

Set it to `true` in `serverconfig/buildprint_ae2-server.toml` inside the world to allow two kinds of crafting:

- **Automatic deficits:** After withdrawing available stock, the server calculates the exact remaining inventory deficit and requests it from AE2 when a pattern exists. Only block items are eligible.
- **Manual schematic queue:** In BuildPrint's Place editor, click **Craft missing blocks**. The mod incrementally scans the selected schematic and queues exact remaining amounts for block items with at least one loaded, support-ready position. This explicit action works outside the build area; completed items remain in ME storage until ordinary automatic restocking can deliver them.

Each player can have at most 16 active calculations/jobs and 64 distinct queued item types. A manual click is limited to 64 item types and 1,000,000 items per type. Skipped and overflowing entries are reported instead of being silently dropped.

Pending output counts toward supply to prevent duplicate jobs. Failed plans use a 200-tick retry cooldown. Work is cancelled on logout, graceful server stop, terminal disconnection, or when autocrafting is disabled. Crash recovery and resuming orphaned jobs are not supported.

## Limits

- Automatic restocking never runs outside a visible schematic's bounds or for materials with no currently support-ready nearby position.
- Restocking stops when the terminal is missing, unlinked, uncharged, offline, or out of range; when ME stock runs out and autocrafting is disabled or unavailable; or when the inventory is full.
- Only block items are autocrafted. Missing-ingredient simulations and other failed plans are not submitted.
- The ordinary 36 player inventory slots are the only destinations. Armor and offhand slots are not filled.
- Component-specific schematic rows that BuildPrint exposes only as an item ID are not specially matched. Default-component item stacks are supported; other component variants remain usable through normal inventory handling.
- The Editor button is the only added UI. There is no new keybind or mixin into BuildPrint internals.
- A server without this mod cannot service restock or autocrafting requests.

## Building

Use Java 21:

```bash
./gradlew build
```

The mod JAR is produced at `build/libs/buildprint-ae2-integration-0.1.0.jar`.

Run unit tests separately:

```bash
./gradlew test
```

Run NeoForge game tests:

```bash
./gradlew runGametest
```

See [`docs/TESTING.md`](docs/TESTING.md) for project-specific test fixtures and gotchas.

The development build pins the exact NeoForge BuildPrint artifact by its Modrinth version ID because BuildPrint publishes different loader files under the same human-readable version number.

## Design

The approved architecture and constraints are documented in:

- [`docs/superpowers/specs/2026-12-11-buildprint-ae2-integration-design.md`](docs/superpowers/specs/2026-12-11-buildprint-ae2-integration-design.md)
- [`docs/superpowers/specs/2026-12-12-configurable-restocking-interval-design.md`](docs/superpowers/specs/2026-12-12-configurable-restocking-interval-design.md)
- [`docs/superpowers/specs/2026-12-12-autocrafting-and-build-awareness-design.md`](docs/superpowers/specs/2026-12-12-autocrafting-and-build-awareness-design.md)
- [`docs/superpowers/specs/2026-12-14-printer-auto-break-and-audit-fixes-design.md`](docs/superpowers/specs/2026-12-14-printer-auto-break-and-audit-fixes-design.md)
- [`docs/audits/2026-12-14-mod-audit.md`](docs/audits/2026-12-14-mod-audit.md)

## License

MIT. BuildPrint and Applied Energistics 2 remain under their respective licenses and are not bundled in the built JAR.
