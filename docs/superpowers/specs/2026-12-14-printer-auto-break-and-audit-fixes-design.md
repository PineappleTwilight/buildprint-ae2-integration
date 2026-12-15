# Printer Auto-Break and Confirmed Audit Fixes

**Status:** Approved
**Date:** 2026-12-14
**Target:** Minecraft 1.21.1, NeoForge 21.1.169, BuildPrint 0.2.x, AE2 19.2.x

## Problem

BuildPrint's printer does not generally remove solid mismatched blocks, so replacement can stall until the player mines them manually. The integration should optionally mine those blocks with the best suitable hotbar tool while preserving normal survival mechanics.

A separate deep scan of the integration found several reproducible correctness bugs in material identity, manual craft-scan consistency, crafting queue progression, carried-item accounting, lifecycle guards, and request limiting. The programmer approved fixing those bugs alongside auto-break and documenting broader or speculative improvements without bundling them into this change.

## Approved decisions

- Auto-break targets both `WRONG_BLOCK` and `WRONG_STATE`.
- `EXTRA`, `UNKNOWN`, unloaded, missing, and correct positions are not auto-break targets.
- Auto-break is opt-in through a client setting that defaults to `false`.
- A block that requires a correct harvesting tool is skipped when no suitable hotbar tool is available.
- Auto-break uses Minecraft's ordinary client survival-mining controller, not instant server-side breaking or camera/mouse simulation.
- Confirmed, reproducible correctness bugs receive regression tests and fixes. Broader refactors, performance work, hardening, and unproven hypotheses are reported separately.

## Goals

1. Let the printer make progress through solid mismatches without bypassing server authority.
2. Select the fastest suitable tool from hotbar slots 0-8 without inventory rearrangement.
3. Make destructive automation explicitly opt-in and conservative around valuable or ambiguous blocks.
4. Avoid hotbar, target, and retry loops between the integration, BuildPrint, and the player.
5. Correct the confirmed bugs listed in this specification without changing unrelated approved behavior.
6. Leave a complete audit report with fixed, deferred, rejected, and unverified findings clearly distinguished.

## Non-goals

- No custom server packet that removes blocks.
- No client-side world removal or direct server world mutation from the client controller.
- No automatic breaking of `EXTRA` blocks where a schematic expects air.
- No automatic breaking in easy-place/assist mode, adventure mode, creative mode, or spectator mode.
- No off-hotbar tool swaps or inventory-click automation.
- No bypass of mining time, tool durability, protection, reach, line of sight, or harvest rules.
- No mixins into BuildPrint.
- No scan progress UI, editor caching redesign, GameTest packaging migration, terminal cache, restock-response protocol, or broad AE2 refactoring in this iteration.
- No fixes based solely on unverified AE2 interruption or callback-thread hypotheses.

## Approaches considered

1. **Normal client mining driver (selected).** Use `MultiPlayerGameMode.startDestroyBlock`, `continueDestroyBlock`, and `stopDestroyBlock`. This preserves vanilla prediction, packets, progress, events, durability, and server validation.
2. **Custom server break operation (rejected).** A privileged packet could break immediately, but would duplicate security and gameplay validation and could undermine normal survival mechanics.
3. **Camera and attack-input simulation (rejected).** This would reuse vanilla input but move the player's view and conflict with ordinary control.

## Configuration

Add to the existing client `ModConfigSpec`:

```toml
printerAutoBreak = false
```

- Type: boolean
- Default: `false`
- Scope: each client
- Takes effect on subsequent client ticks after config reload
- Disabling it while a target is being mined cancels only automation-owned mining and releases the selected slot according to the restoration rules below

The existing restock and server autocrafting settings remain unchanged.

## Printer auto-break architecture

### Components

- **`PrinterAutoBreakController`:** independently registered client-tick controller owning gates, target state, retry state, and mining calls.
- **BuildPrint placement adapter extensions:** expose bounded nearby `WRONG_BLOCK` and `WRONG_STATE` candidates through BuildPrint's placement API.
- **Target safety evaluator:** checks live state, overlap consistency, reach, visibility, and destructive-action exclusions.
- **Hotbar tool selector:** ranks slots without rearranging inventory and returns a deterministic best slot or no suitable slot.

The controller does not depend on the restock polling timer. Restocking continues on its existing schedule.

### Activation gates

All applicable gates must pass before scanning or continuing automation-owned mining:

- BuildPrint's public action API is available and `buildprint:printer` is on.
- `printerAutoBreak` is enabled.
- The player and level exist, the player is alive, and the current game mode is exactly `GameType.SURVIVAL` (adventure is excluded).
- No screen is open.
- The player is not manually holding the attack control.
- The client connection and multiplayer game-mode controller exist.

Easy place alone never activates auto-break. World changes, player disconnects, printer shutdown, config disable, and manual attack stop the active automation state. The controller calls `stopDestroyBlock` only when it owns the current mining action; it must not cancel player-owned mining.

### Candidate discovery

When idle, scan a bounded nearby cube at a fixed five-client-tick interval rather than rebuilding candidates every tick. Continue to revalidate an active target every tick.

A candidate must:

- Belong to a visible placement in the current dimension that passes the existing build-area gate.
- Have BuildPrint status `WRONG_BLOCK` or `WRONG_STATE`.
- Have a parseable complete expected `BlockState`.
- Be in a loaded chunk.
- Have a live, non-air current state that does not already equal the expected state.

Rank candidates by lower Y, squared distance to the player, BuildPrint material order, and finally world position for a deterministic tie-break. Mine only one target at a time. Target changes use the normal abort/start sequence, so server and client mining progress can reset safely.

### Overlapping placements

Before starting a target, inspect every visible placement covering that world cell through `BuildprintPlacements.placementsAt(...)` and the corresponding expected-state API.

Skip the cell when any covering placement:

- Requires the current block state.
- Expects air or a different replacement from the selected target.
- Has an unknown, malformed, or otherwise unverifiable expectation.

Multiple placements may share the same expected replacement. Invisible placements do not constrain the cell. This prevents oscillation between contradictory visible schematics.

### Destructive-action exclusions

Skip a target when any of the following holds:

- The current block has a block entity.
- The block is TNT.
- The current state contains a fluid, including a waterlogged state.
- The block is unbreakable or has negative destroy speed.
- The position is outside the player's actual block interaction range or outside the world border.
- A collision ray from the player's eye position does not reach that block, meaning the target is occluded.
- The current state no longer mismatches the expected state.
- Another visible placement makes the desired replacement ambiguous.

These exclusions are evaluated against the live state immediately before starting and while continuing mining. If a live target becomes invalid, stop automation-owned mining and rescan later.

### Tool selection

Consider every hotbar slot `0 <= slot < 9`, including empty slots and ordinary non-tool items. Never move stacks between slots.

A candidate slot is ineligible when:

- `BuildprintProtection.keeps(slot)` marks it protected.
- Its stack cannot satisfy the block's correct-tool-for-drops requirement when that requirement applies.
- Its stack is no longer present when selection is applied.

For states requiring a correct tool, all ranked candidates must pass the stack harvest check, and the selected slot must also pass the player's position-sensitive NeoForge harvest check before mining starts. If no candidate passes, skip this block and continue evaluating other targets.

Rank eligible slots by:

1. Effective destroy speed for the current block, including stack destroy speed and main-hand mining-efficiency attribute modifiers such as Efficiency enchantments.
2. The currently selected slot, to avoid unnecessary progress-resetting swaps on ties.
3. Lowest slot index, for deterministic behavior.

Use the stack's `forEachModifier(...)` data when accounting for enchantment and item modifiers; do not assume unenchanted tool speed represents an enchanted stack. Common player effects still apply through the real mining controller. Once mining begins, keep the chosen tool unless it disappears, becomes invalid, or the target changes; do not restart progress merely because another marginal candidate appears.

### Mining and selected-slot ownership

Starting a target records the previously selected slot and the slot chosen by automation. Update `Inventory.selected` and use the normal carried-item synchronization path before the destroy action. `continueDestroyBlock` runs once per eligible client tick for the active target.

Do not rotate the camera. Derive the attack face from the validated block hit/raycast.

On completion, cancellation, or disable:

- Stop only automation-owned destruction.
- Restore the previous selected slot only if the current selection is still the last slot automation selected.
- Never override a slot change made by the player or BuildPrint after automation relinquished ownership.
- Clear target-specific tool and hit state.

### Failure and rollback handling

Maintain bounded per-target retry state keyed by placement, position, expected state, and original actual state. Clear it when any of those identities changes or when the placement disappears.

- An immediate rejected start receives a 20-client-tick retry cooldown.
- After a locally predicted break, allow up to 20 client ticks for the world/status to confirm the change before treating the same restored block as a rollback.
- A detected rollback increases a consecutive failure count and applies a linear 20-tick-per-failure cooldown capped at 200 ticks.
- Do not send start/continue packets during cooldown or while awaiting confirmation.
- Clear retry state on confirmed success, a changed world state, a changed expected state, a changed placement version, or a world/dimension transition.

This prevents denied actions and server rollbacks from producing a packet every tick without permanently suppressing a target after its context changes.

### Exception handling

Known null transitions are guarded explicitly. Unexpected `RuntimeException`s from BuildPrint adaptation or the automation tick are contained and logged with a 200-tick per-controller rate limit. A failure resets automation-owned mining state and does not prevent later client ticks or the other controller from running.

## Confirmed audit fixes

### Decomposed material identity

BuildPrint's aggregate `materials(id)` keys can represent decomposed materials rather than `expected.getBlock().asItem()`. Examples include redstone wire/redstone, water/water bucket, wall torch/torch, crops/seeds, and potted plants/flower pot plus plant.

Use BuildPrint's public `CellItems.of(expectedStateString)` mapper at the placement-reader boundary so positions and aggregate needs use identical item IDs. One expected position may therefore produce multiple material-specific `SchematicPosition` records sharing the same expected state and world position. An empty decomposition makes that position ineligible and produces a rate-limited contextual warning rather than an exception. A null decomposition falls back to the expected block's direct item, which also covers ordinary blocks when BuildPrint's runtime `BlockFacts` is unavailable.

Add the canonical material item ID to `SchematicPosition`; `EligibleMaterialScanner` uses that ID instead of deriving and rejecting IDs through `BlockItem`. Support survival eligibility still comes from the complete expected block state. The server continues to enforce its existing block-item-only autocrafting rule; this change does not loosen that rule.

`CellItems` is public but outside BuildPrint's `com.buildprint.api` package. Isolate it in one client adapter, do not replicate its decomposition table across controllers, and add compatibility tests against the pinned BuildPrint artifact.

### Stale manual craft scans

At scan start retain the placement version, bounds, material needs, and `BuildprintPlacements.snapshot(id)` result. Existing per-tick dimension/version checks remain.

Before sending, re-read all retained fields:

- Cancel if the placement disappeared, version or bounds changed, snapshot is null or unequal, or material needs changed.
- Send only the original, verified needs and accumulated eligibility when every snapshot agrees.
- Report cancellation to the player and do not send a partial request.

The serialized snapshot is captured only at scan start and completion, not every tick. Scan volume/time caps and progress UI remain documented follow-up work rather than hidden behavior changes in this fix.

### Restock and editor lifecycle guards

- Check the Minecraft connection before sending restock or manual queue payloads.
- Handle nullable BuildPrint material/snapshot responses without dereferencing them.
- Require both player and level in editor target/task construction.
- Wrap restock ticking in the same rate-limited exception-isolation policy as auto-break.
- Mirror BuildPrint's null-dimension-as-current-dimension matching in automatic and manual placement gates.
- Assign material-order indices to every material entry before filtering owed rows, eliminating default-zero collisions.
- Evaluate player, level, game mode, and building gates before consuming a restock timer slot.

### Spectator request rejection

Reject spectator players in the client restock/auto-break gates and at the start of both server payload handlers. Server rejection occurs before rate-limit or AE2 work, so spectator packets do not consume a player's request window.

### Crafting queue cooldown progression

Refactor `startQueued` so a cooled-down entry is deferred without blocking unrelated entries:

- Inspect each queued entry at most once per invocation.
- Requeue deferred entries without repeatedly rotating the same entry.
- Continue starting later eligible entries while active capacity remains.
- Preserve FIFO order among entries that are eligible to start.
- Keep existing failure cooldown, active-job cap, and supply-recalculation behavior.

### Ordinary-inventory carried counts

Introduce one ordinary-slot item-count helper and use it for manual/automatic crafting supply decisions. Count slots 0-35 only, with the same item/component matching semantics as inventory top-up planning. Armor and offhand stacks no longer suppress manual crafting or alter automatic deficits.

### Backward clocks and limiter lifecycle

When a player's new game-time value is earlier than the previous accepted value, reject that request and re-baseline the limiter at the rejected timestamp. Subsequent requests follow the normal interval from that new timestamp.

Add an explicit `clear()` operation to `RequestRateLimiter`. Clear restock, error-log, and manual-crafting limiter maps on server stop in addition to the existing per-player logout removal. Register the lifecycle listeners in the common mod entry point.

## Audit report disposition

Create `docs/audits/2026-12-14-mod-audit.md` containing:

- Scope, revision, files/API artifacts inspected, and verification method.
- Each confirmed finding with severity, source references, scenario, fix, and regression test.
- Deferred improvement vectors, including scan volume/time budgets and progress, editor-frame caching, GameTest packaging, terminal caching, request backoff/status feedback, dependency compatibility bounds, queue-depth caps, and observability improvements.
- Unverified hypotheses explicitly labeled as such.
- Rejected findings, including the claim that one eligible position should not justify the full owed amount: the approved design intentionally queues the full owed amount for any material with at least one eligible position.
- Verified non-issues so they are not re-reported as bugs.

No finding is marked fixed until its code and regression tests are present and the required suite has run successfully.

## Testing

### Auto-break unit and adapter tests

Use real Minecraft item/block classes where practical and a small fake interaction boundary for controller tests. Cover:

- Config default and activation gates.
- `WRONG_BLOCK` and `WRONG_STATE` inclusion; all other status exclusions.
- Live-state and loaded-chunk revalidation.
- Block-entity, TNT, fluid, unbreakable, reach, occlusion, and overlap exclusions.
- Fastest suitable tool, Efficiency-aware ranking, current-slot and slot-index ties, protected slots, empty-hand behavior, and missing-harvest-tool skipping.
- One active target, normal start/continue/stop ordering, carried-slot synchronization, and safe slot restoration.
- Immediate denial, rollback detection, capped cooldown, success reset, and world-change cleanup.
- Manual attack, screen, config, and printer shutdown while mining.

### Audit regression tests

Add focused tests for:

- Redstone, fluids, crops, wall variants, potted plants, and ordinary block material identity, including multi-component cells.
- Stale placement version, bounds, needs, and serialized snapshot cancellation.
- Null player/connection/material handling and null-dimension matching.
- Non-colliding material order and restock timer gate ordering.
- Client and server spectator rejection.
- A cooled-down queue head not starving an unrelated eligible item, FIFO among eligible entries, and the active cap.
- Armor/offhand exclusion from carried supply with component-aware matching.
- Backward-clock rejection/re-baseline, logout removal, and server-stop clearing.

### Full verification

Run with Java 21 and the machine's heavy-task gate:

```bash
./gradlew clean test
./gradlew clean build
./gradlew runGametest
```

The GameTest server also exercises the dedicated-server runtime without BuildPrint. Inspect the final JAR for unintended dependencies and record any pre-existing or newly discovered failures separately.

Perform a real-client smoke test when an interactive session is available: opt-in behavior, a stone mismatch with multiple tools, an Efficiency tool comparison, a wrong-state replacement, and block-entity/TNT/fluid/overlap exclusions. If interactive client verification cannot be driven in the environment, report it as unrun rather than claiming it passed.

## Documentation

Update `README.md` with:

- The opt-in `printerAutoBreak = false` setting.
- Supported mismatch statuses and survival-only operation.
- Tool selection and missing-harvest-tool behavior.
- Safety exclusions and overlapping-placement handling.
- Normal mining speed, durability, server authority, retry behavior, and slot restoration.
- A link to the audit report and this design.

Update `docs/TESTING.md` with any reusable BuildPrint client-test fixtures or limitations discovered during implementation.
