# BuildPrint–AE2 Integration Design

Date: 2026-12-11
Status: Approved by the programmer

## Purpose

Build a Minecraft 1.21.1 NeoForge mod that lets BuildPrint's easy-place and printer features consume materials obtained from Applied Energistics 2 ME storage through a functioning wireless terminal.

BuildPrint continues to place items from the ordinary player inventory. The integration automatically replenishes that inventory from ME storage. This avoids modifying BuildPrint's closed, unstable internals while preserving its placement behavior.

## Targets

- Minecraft 1.21.1
- NeoForge 21.1.x
- BuildPrint 0.2.0+1.21.1, using its stable `com.buildprint.api` package
- Applied Energistics 2 19.2.x, compiled and tested against 19.2.20
- Java 21

AE2 does not publish an official legacy-Forge 1.21.1 build. The programmer explicitly selected NeoForge 21.1 instead.

## Goals

- Restock automatically only while BuildPrint easy place or its printer is active.
- Support AE2 wireless terminals and subclasses such as the wireless crafting terminal.
- Find terminals through AE2's inventory search, including ordinary inventory slots and compatible equipment inventories such as Curios.
- Enforce the terminal's existing link, wireless range, power, grid availability, and player-sourced extraction behavior.
- Withdraw only items already present in ME storage; never start autocrafting.
- Keep withdrawal batches bounded and prevent duplicate packets from duplicating items.
- Avoid dropping items, overwriting occupied slots, or withdrawing when the inventory has no room.
- Use BuildPrint's public API without mixins into BuildPrint implementation classes.

## Non-goals

- Legacy Minecraft Forge support.
- Fabric support or other Minecraft versions.
- Direct virtual-inventory injection into BuildPrint.
- Autocrafting missing materials.
- A custom GUI, keybind, or general-purpose wireless-inventory replacement.
- Component-specific schematic rows whose identity cannot be represented by BuildPrint's item-ID-only material API. Such items remain usable through the player's normal inventory.

## Approach Considered and Rejected

### BuildPrint implementation mixin

A mixin into BuildPrint's item lookup and consumption code could make ME storage appear to be a direct item source. BuildPrint's developer documentation explicitly states that only `com.buildprint.api` is stable and implementation mixins can break on any release. This approach would also require reproducing client/server inventory synchronization inside BuildPrint's placement paths. It is rejected.

### Manual withdrawal action

A command or keybind that withdraws one requested stack would be simpler, but would not provide seamless printer operation. It is rejected.

## Architecture

The mod has a common entry point and separate client and server responsibilities.

### Client: BuildPrint adapter and restock controller

A client-only controller reads BuildPrint through these stable APIs:

- `BuildprintActions.isOn("buildprint:assist")` and `isOn("buildprint:printer")` determine whether restocking is active.
- `BuildprintPlacements.ids()`, `dimension(id)`, `visible(id)`, and `materials(id)` determine the item IDs and `stillNeeded` counts for visible builds in the current dimension.
- `BuildprintPlacements.expectedAt(...)` and `statusAt(...)` prioritize block items needed at nearby missing or incorrect positions, so the printer's immediate work is not starved by unrelated materials later in the list.

Every ten client ticks, the controller builds a bounded top-up request. It does nothing in creative mode, without a player, or when neither BuildPrint feature is active.

For each material, the desired total in the player inventory is:

`min(the item's maximum stack size, the amount still needed)`

The controller excludes materials already at their target. It prioritizes nearby required block items, then the currently held required item, then BuildPrint's material order. Duplicate item IDs across builds are merged using the highest target. A request contains at most 16 item entries.

The request identifies items by registry ID and target count, not by a request-to-add count. This makes retries idempotent.

### Network

A NeoForge custom payload carries the bounded item-ID/target-count entries from client to server.

The server rejects malformed item IDs, unknown items, duplicate entries, excessive entry counts, and targets outside `1..maxStackSize`. It enforces a minimum interval between accepted requests from each player. No client-supplied ME inventory count, terminal slot, or grid identity is trusted.

The ordinary Minecraft inventory synchronization updates the client after withdrawal. No response payload is required for item transfers.

### Server: wireless withdrawal service

For each accepted request, the server:

1. Searches with `SearchInventoryEvent.getItems(player)` for a nonempty stack whose item is a `WirelessTerminalItem`.
2. Creates AE2's `WirelessTerminalMenuHost` with `MenuLocators.forStack(stack)`.
3. Requires `host.getLinkStatus().connected()`. This reuses AE2's checks for link resolution, access-point range, and terminal power.
4. Uses `new PlayerSource(player, host)` so extraction has the same player and action-host context as AE2's terminal menu.
5. Creates an `AEItemKey` for the requested item's default-component stack.
6. Computes the actual deficit by counting matching stacks already in the player's 36 ordinary inventory slots.
7. Computes exact destination capacity and a slot-assignment plan using existing matching, non-full stacks and empty ordinary inventory slots. Armor and offhand slots are not destinations.
8. Withdraws no more than the requested deficit, available destination capacity, available ME stock, and terminal power permit through `StorageHelper.poweredExtraction(host, host.getInventory(), key, amount, source)`.
9. Places exactly the number of extracted items into the precomputed destination slots. Because capacity is reserved before extraction and processing occurs on the server thread, no extracted item is left over or dropped.

One connected terminal may service all entries in a request. Extraction stops when its available power or stock is exhausted. Failure to find a connected terminal or requested stock produces no inventory changes.

Item matching uses registry ID and default data components. Existing player stacks must match the extracted `ItemStack` through `ItemStack.isSameItemSameComponents` before sharing a destination stack.

## Error Handling and Abuse Resistance

- Invalid or oversized network requests are ignored without changing inventory.
- Requests are rate-limited per player and capped at 16 item types.
- A duplicate request recalculates the real server-side inventory deficit and normally withdraws zero.
- A full inventory causes zero extraction.
- Missing stock, an unlinked terminal, a dead battery, an offline grid, or being out of range causes zero extraction.
- No items are created in creative mode, and no autocrafting jobs are submitted.
- Errors are logged with rate limiting where useful; normal unavailable states do not spam chat or logs.
- BuildPrint classes are loaded only from client integration code, allowing the common/server mod to run without BuildPrint installed on a dedicated server.

## Testing

### Unit tests

Tests will cover:

- Target calculation and the one-stack bound.
- Merging materials across builds.
- Nearby, held-item, and material-order prioritization.
- Request size limits and invalid target rejection.
- Idempotent top-up calculations when the same request is handled twice.
- Inventory deficit and exact capacity calculations for partial, empty, full, and component-mismatched stacks.
- Destination plans that never exceed slot or stack limits.
- No extraction with no room, no stock, or no connected terminal.
- No autocrafting invocation and no destination outside the ordinary 36-slot inventory.

The planning logic will be isolated from Minecraft and AE2 behind small interfaces so these tests fail before the implementation and run without launching a client.

### Integration verification

- Compile against the real BuildPrint 0.2.0 and AE2 19.2.20 artifacts.
- Add NeoForge game-test coverage that discovers an inventory-held wireless terminal and performs connected, powered wireless extraction through the real AE2 service path.
- Run the complete Gradle test suite and `build` task.
- Inspect the built JAR for metadata, payloads, client/server classes, and accidental inclusion of BuildPrint or AE2 classes.

## Installation

The integration JAR and AE2 must be installed on both client and server. BuildPrint is required on the client and remains client-only. A multiplayer server without this integration will not honor restock requests.
