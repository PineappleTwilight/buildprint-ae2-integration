# BuildPrint AE2 Integration

A Minecraft 1.21.1 NeoForge compatibility mod that keeps BuildPrint's easy-place and printer materials stocked from Applied Energistics 2 ME storage through a functioning wireless terminal.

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
5. Stand within range of the linked ME Wireless Access Point and turn on BuildPrint easy place or its printer.

## How it works

Every ten client ticks while easy place or the printer is active, the mod reads BuildPrint's stable public material API. It sends a bounded list of desired inventory totals to the server. Nearby required blocks are prioritized, followed by the currently held material and BuildPrint's material order.

The server uses AE2's own `WirelessTerminalMenuHost` and powered extraction path. It verifies terminal link status, access-point range, terminal battery, and network availability. Items move from existing ME stock into the player's ordinary inventory, and BuildPrint consumes them normally.

Requests describe desired totals rather than amounts to add. The server recalculates the real deficit for every request, so a duplicated request cannot duplicate items. Requests are limited to 16 item types, validated against the item registry, and rate-limited per player.

## Limits

- Only stock already in the ME system is withdrawn. The mod does not start autocrafting.
- Restocking stops when the terminal is missing, unlinked, uncharged, offline, or out of range; when ME stock runs out; or when the inventory is full.
- The ordinary 36 player inventory slots are the only destinations. Armor and offhand slots are not filled.
- Component-specific schematic rows that BuildPrint exposes only as an item ID are not specially matched. Default-component item stacks are supported; other component variants remain usable through normal inventory handling.
- No GUI, keybind, or mixin into BuildPrint internals is added.
- A server without this mod cannot service restock requests.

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

The development build pins the exact NeoForge BuildPrint artifact by its Modrinth version ID because BuildPrint publishes different loader files under the same human-readable version number.

## Design

The approved architecture and constraints are documented in [`docs/superpowers/specs/2026-12-11-buildprint-ae2-integration-design.md`](docs/superpowers/specs/2026-12-11-buildprint-ae2-integration-design.md).

## License

MIT. BuildPrint and Applied Energistics 2 remain under their respective licenses and are not bundled in the built JAR.
