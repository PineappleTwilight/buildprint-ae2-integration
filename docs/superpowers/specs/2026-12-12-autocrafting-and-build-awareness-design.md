# Build-Aware Restocking and AE2 Autocrafting

**Status:** Approved
**Date:** 2026-12-12
**Target:** Minecraft 1.21.1, NeoForge 21.1, BuildPrint 0.2.x, AE2 19.2.x

## Problem

The current integration restocks BuildPrint materials from ME storage but does not understand where the player is building, whether a block can currently be placed, or how to replenish items that are not in stock.

The programmer approved the following additions:

- Automatic restocking only while inside a schematic's build area.
- Support-aware eligibility so dependent blocks are not supplied before their prerequisites exist.
- Priority by lower layer and then distance.
- Optional AE2 autocrafting for exact deficits, disabled by default.
- A BuildPrint Editor button that queues all currently eligible missing block items for a selected schematic.

A separate crash investigation established that Effortless Building 4.2 issue #36, not this integration, causes its AE2 availability integer overflow. That investigation does not change this design.

## Goals

1. Preserve existing powered wireless extraction and idempotent inventory restocking.
2. Stop automatic requests outside every visible schematic's inclusive bounds.
3. Request a dependent material only when at least one remaining position can currently support it.
4. Prioritize lower Y positions first, then positions nearest the player.
5. Let the server optionally craft exact missing amounts of block items through AE2's normal planning and CPU services.
6. Let a player explicitly queue eligible missing block items for a selected schematic through BuildPrint's public Editor API.
7. Prevent duplicate jobs and make cancellation and failure behavior explicit.

## Non-goals

- No button that queues every craftable item in the ME system regardless of schematic needs.
- No direct placement from ME storage; BuildPrint still consumes ordinary player inventory.
- No non-block-item autocrafting.
- No item type becomes eligible solely for positions with no currently support-ready location.
- No BuildPrint internal mixins.
- No persistent resume of orphaned jobs after a server crash. Graceful shutdown cancels managed jobs.
- No changes to the approved client/server interval settings beyond retaining them.

## Approaches considered

1. **Shared BuildPrint scanner and per-player AE2 job manager (selected).** Stable public APIs support every requirement and keep extraction, planning, execution, and delivery separate.
2. **Drive AE2 crafting menus.** This would reuse menu code but is awkward to automate, does not solve automatic restocking, and complicates cancellation.
3. **Mixin into BuildPrint internals.** Direct access to internal position collections could reduce scanning but would be fragile and bypass the stable public API.

## Configuration

Add one value to the existing server `ModConfigSpec`:

```toml
autocraftMissingBlocks = false
```

- Type: boolean
- Default: `false`
- Scope: server configuration for each world
- Controls both automatic deficit crafting and manual Editor queue requests
- Disabling it while work is active cancels that work

The existing client polling interval and server minimum request interval remain unchanged.

## BuildPrint client architecture

### Build-area gate

`BuildprintPlacements.bounds(id)` returns `{minX, minY, minZ, maxX, maxY, maxZ}` in world coordinates, inclusive.

Automatic restocking proceeds only when:

- BuildPrint easy place or the printer is active, as before.
- At least one visible placement is in the player's current dimension.
- The player's integer block position lies inside that placement's inclusive bounds.

This gate is independent of the six-block material scan radius. It does not use a configurable margin.

The manual Editor action is an explicit player request and is not distance-gated. Its output remains in ME storage until the ordinary automatic-restocker gate allows delivery.

### Eligible-position scanner

Create a shared client scanner that converts BuildPrint position data into eligible material demands.

For each candidate position:

1. Require a remaining status of `MISSING`, `WRONG_BLOCK`, or `WRONG_STATE`.
2. Read the complete expected block-state string.
3. Parse it into the actual Minecraft `BlockState`, including properties such as lantern `hanging`.
4. Evaluate `BlockState.canSurvive` against the real client world at that position.
5. Include the corresponding item only when it is a `BlockItem` and at least one remaining position passes the support check.

Using `canSurvive` rather than a hard-coded downward check handles standing and hanging lanterns, wall torches, plants, doors, and mod-specific support rules. Positions in unloaded chunks are not currently eligible. A malformed or unknown expected state is ineligible and produces only a rate-limited warning, never a client crash.

The scanner returns, for each item, its best position and a rank of:

1. Lower Y first.
2. Smaller squared distance to the player second.
3. BuildPrint material order as the final deterministic tie-breaker.

The automatic path scans only the existing six-block radius around the player to bound work every polling interval. An item appearing at several positions uses its best eligible position. Existing 16-entry request limits remain unchanged.

The manual path scans the selected schematic incrementally over client ticks instead of freezing the client on a large build. It includes every currently loaded, support-ready position and computes exact remaining material totals.

### BuildPrint Editor action

Register a `BuildprintEditorPlugin` using BuildPrint's public `@BuildprintPlugin` mechanism. Add a **Craft missing blocks** `BuildprintAction` to the Place group.

The action:

- Uses `EditorState.targetBlueprint()` to select the schematic.
- Is unusable when there is no target or no eligible work.
- Scans the selected build as described above.
- Sends one bounded manual queue request.
- Reports queued, already-available, uncraftable, unsupported, and overflow counts without implying that unavailable items were queued.

No BuildPrint internals are accessed.

## Network contracts

### Automatic restock

The existing `buildprint_ae2:restock` payload remains unchanged:

- 1 to 16 unique item IDs.
- Each desired inventory total remains bounded by that item's normal maximum stack size.
- The server remains authoritative for registry validation, extraction, pending output, and craft eligibility.

### Manual schematic queue

Add a separate payload for explicit manual queues:

- 1 to 64 unique item IDs per click.
- Each entry contains an item ID and a positive remaining schematic amount as a `long`.
- Item IDs retain the existing 256-character bound.
- Amounts range from 1 through 1,000,000 per item type.
- A per-player session retains at most 64 distinct queued item types; overflow is reported and not silently discarded.

Client position and schematic checks are advisory input, not trusted proof. The server still enforces configuration, registry identity, `BlockItem`, AE2 pattern availability, amount bounds, per-player limits, and normal player action-source rules. A player who can use ordinary AE2 autocrafting does not gain a new permission class.

## Server architecture

### Exact automatic deficit

For each valid automatic target:

1. Create the ordinary bounded inventory top-up plan.
2. Withdraw existing ME stock through the current powered wireless path.
3. Recalculate the remaining inventory deficit after extraction.
4. Subtract final output already pending in the player's managed jobs.
5. If `autocraftMissingBlocks` is enabled, the item is a `BlockItem`, and AE2 reports a pattern, request only the exact remaining amount.

No craft is started when destination inventory space or the remaining deficit is zero. Existing extraction behavior is unchanged when the setting is disabled.

### Exact manual deficit

For each manual entry, the server computes:

```text
max(0, schematic remaining amount
       - matching items currently carried
       - matching items available in ME storage
       - matching output already pending in managed jobs)
```

Manual jobs do not require free player-inventory space because their output goes to ME storage. Amounts and pending work are rechecked before planning so repeated clicks do not duplicate jobs.

### Per-player crafting sessions

A session contains:

- At most 16 active calculations or submitted jobs.
- At most 64 distinct queued item types, including active work.
- Per-item pending output amounts.
- A FIFO for work waiting for an active slot.
- Per-item failure cooldown timestamps.

Every five server ticks, the manager:

1. Revalidates the terminal and current server setting.
2. Polls completed calculation futures without blocking the server thread.
3. Rejects simulations and plans with missing ingredients.
4. Submits valid plans using `CalculationStrategy.REPORT_MISSING_ITEMS`, a normal player action source, and AE2 CPU selection.
5. Tracks returned crafting links and advances queued work.

Pending output counts toward supply until AE2 reports completion or cancellation, preventing duplicate automatic and manual requests.

### Player crafting requester

Each session uses an `ICraftingRequester` backed by the current wireless terminal connection:

- `getActionableNode` delegates to the terminal's actionable node so AE2 can associate the request with the correct grid.
- `getRequestedJobs` exposes active links while the session is alive.
- `insertCraftedItems` inserts final output into grid storage using the player action source, not into player inventory.
- `jobStateChange` removes the completed or cancelled link and its pending amount, then advances the queue.

Normal wireless extraction remains the only delivery mechanism to the player.

### Cancellation and retry behavior

Cancel pending calculations and submitted links when:

- The player logs out.
- The server stops gracefully.
- `autocraftMissingBlocks` becomes disabled.
- The terminal disconnects or the requester loses its grid.

Failed calculations and submissions clear their pending entry and start a 200-tick retry cooldown. This prevents impossible jobs from being recalculated every polling interval. Logs and player messages about failures are rate-limited.

Graceful shutdown cancels managed jobs. Crash recovery and resuming orphaned jobs are outside this iteration. AE2's normal partial-job, cancellation, and failed-insertion semantics apply.

## Implementation phases

### Phase 1: Build-aware automatic restocking and autocrafting

- Add build-area and support-ready scanning.
- Add lower-layer-then-distance planning.
- Add the server setting and per-player autocraft manager.
- Preserve current behavior with the setting disabled.
- Add unit and real AE2 runtime coverage.

### Phase 2: Manual Editor queue

- Register the Editor plugin and action.
- Add incremental schematic scanning.
- Add the bounded manual payload and session queue.
- Report queue results and verify the client action in a real client run.

Both phases use the same eligibility and crafting infrastructure.

## Testing

### Unit tests

Cover:

- Inclusive bounds, dimensions, visibility, and rejection outside every build.
- Standing and hanging lanterns plus representative side-support and soil-support rules.
- Lower-Y-then-nearest ordering and best-position selection for repeated materials.
- Default-disabled crafting and exclusion of non-block items.
- Exact automatic and manual deficits with carried items, stock, and pending output.
- Calculation completion, simulation rejection, missing ingredients, and submission failures.
- Duplicate prevention, active/queued limits, cooldowns, and FIFO advancement.
- Logout, graceful-stop, config-disable, and terminal-disconnect cancellation.
- Manual payload bounds, duplicate IDs, invalid amounts, and queue overflow.

### Real AE2 GameTests

Use powered grids, a linked/charged wireless terminal, crafting patterns, and a crafting CPU to prove:

- Default-disabled mode never starts crafting.
- Enabled mode crafts the exact deficit.
- Repeated requests do not create duplicate jobs.
- Completed output reaches ME storage and then the player through powered wireless extraction.
- Missing ingredients do not create a job.
- Logout and graceful-stop paths cancel tracked work.

### Client and regression verification

- Verify BuildPrint Editor plugin registration and the action's target selection in a real client.
- Run all existing unit tests and GameTests.
- Run a clean production build.
- Verify dedicated-server runtime without BuildPrint.
- Inspect the final JAR for unintended bundled dependencies.

## Documentation

Update `README.md` with:

- The new server setting and its disabled default.
- Strict build-area behavior.
- Support-ready and lower-layer-then-distance rules.
- Automatic versus manual crafting quantities.
- The Editor button and its limits.
- Cancellation, failure cooldown, and delivery behavior.
