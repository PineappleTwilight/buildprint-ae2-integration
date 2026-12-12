# Configurable Restocking Intervals

**Status:** Approved
**Date:** 2026-12-12
**Target:** Minecraft 1.21.1, NeoForge 21.1

## Problem

BuildPrint AE2 Integration currently hard-codes two independent timing values:

- The client sends restock requests every 10 ticks.
- The server accepts at most one request per player every 5 ticks.

The programmer wants both limits configurable without coupling one player's polling preference to another player's or to the server administrator's safety limit.

## Approaches considered

1. **Separate client and server configurations (selected).** Each physical side owns only the setting it uses. No synchronization or additional payload is required.
2. **One common configuration.** This would reduce file count but expose a meaningless client polling value on dedicated servers and make side-specific ownership unclear.
3. **Server-synchronized settings.** This would add networking and reload complexity and could override the programmer-approved independent client preference.

## Configuration

Register two NeoForge `ModConfigSpec` instances from the common mod constructor using `ModContainer.registerConfig`.

### Client

- Key: `restockIntervalTicks`
- Type: integer
- Default: `10`
- Allowed range: `1` through `200`, inclusive
- Scope: physical client only; not synchronized
- Purpose: number of client ticks between BuildPrint material scans and restock requests

### Server

- Key: `minimumRequestIntervalTicks`
- Type: integer
- Default: `5`
- Allowed range: `1` through `200`, inclusive
- Scope: server configuration for each world
- Purpose: minimum game ticks between accepted restock requests from one player

The minimum remains 1 tick so rate limiting cannot be disabled accidentally. The existing 16-entry request bound, request validation, AE2 checks, and duplicate-request protection remain unchanged.

## Components and data flow

### Configuration holder

Add one common `BuildPrintAe2Config` class that owns the client and server `ModConfigSpec` instances and exposes typed accessors for the two values. The common mod entry point registers both specifications. No BuildPrint or Minecraft client class is referenced by the common configuration holder, preserving dedicated-server classloading.

### Client timer

Extract the client tick counter into a small `RestockTimer` class. Its `shouldRun(intervalTicks)` method advances the counter and returns true when the configured number of ticks has elapsed, then resets the counter.

`BuildPrintRestockController` reads `restockIntervalTicks` on each client tick and delegates the timing decision to `RestockTimer`. The BuildPrint activity checks, material scan, planner, and payload stay unchanged and run only when the timer fires.

Changing the interval takes effect without restart:

- Lowering it below the already-elapsed tick count allows the next tick to run.
- Raising it delays the next run until the new threshold is reached.
- A fired timer starts again from zero.

### Server rate limiter

Change `RequestRateLimiter` to accept an integer-interval supplier. It reads the current interval when a request arrives instead of capturing the value during mod construction. This avoids reading an unloaded configuration during registration and permits live configuration reloads.

`RestockRequestHandler` supplies the server configuration accessor for restock requests. The independent 200-tick error-log limiter retains its fixed interval through the same supplier-based mechanism. Per-player timestamp cleanup on logout remains unchanged.

## Validation and error handling

NeoForge's bounded integer values enforce the documented ranges when loading configuration files. `RestockTimer` also rejects intervals below 1 defensively. The server continues dropping requests that arrive before the current minimum interval. Configuration changes affect subsequent ticks or requests only; they do not alter accepted requests retroactively.

## Testing

Add or update unit tests for:

- Default 10-tick client timing.
- A 1-tick interval running every tick.
- Lowering and raising the client interval between ticks.
- Rejection of a non-positive timer interval.
- Existing server acceptance and throttling behavior through the supplier.
- Server interval changes between requests.
- Independent per-player server timestamps.
- Error-log limiter behavior after the constructor changes.

Verify both configuration types register and load in real NeoForge runs. Inspect the generated client and server TOML files for the documented keys and defaults.

Run the complete unit suite, clean production build, all NeoForge GameTests, client startup with BuildPrint, and server runtime without BuildPrint. Inspect the final JAR to ensure no external mod classes are bundled.

## Documentation

Update `README.md` with both settings, their defaults, ranges, side ownership, units, and live-reload behavior. Document the client config location and the per-world server config location.

## Non-goals

- No new GUI, command, keybind, or synchronization payload.
- No configurable nearby-scan radius, request size, or error-log interval.
- No option to disable server-side rate limiting.
- No changes to AE2 extraction, inventory placement, or BuildPrint material planning.
