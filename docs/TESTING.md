# Testing notes

## Commands

```bash
./gradlew test
./gradlew clean build runGametest
```

The GameTest run enables AE2's test plots with `appeng.tests=true`. It runs the AE2 suite plus this mod's wireless extraction and autocrafting plots.

## Project-specific gotchas

- The bare NeoForge JUnit environment does not populate every block tag. For example, `DEAD_BUSH_MAY_PLACE_ON` was empty in a unit test even though it works in a real world. Use direct-block fixtures for unit tests and verify tag-dependent behavior in a real GameTest instead of treating an empty test tag as a production failure. For tool tests, set `DataComponents.TOOL` with `Tool.Rule.minesAndDrops(List.of(block), speed)` or `overrideSpeed(...)` rather than relying on vanilla mining tags.
- BuildPrint is on `testRuntimeOnly` so `BuildPrintPlacementReaderTest` can execute the pinned `CellItems` compatibility mappings. Ordinary blocks can have a null decomposition when BuildPrint's runtime `BlockFacts` is unavailable; test the direct-item fallback separately from static special mappings.
- NeoForge rejects `ConfigValue.get()` before a config is loaded. Test defaults through the public `CLIENT_SPEC.getValues()` entry and `ConfigValue.getDefault()`, or explicitly load a config; do not weaken production config getters for tests.
- BuildPrint belongs on the dedicated `client` source-set runtime in ModDevGradle 2.0.74. Putting its jar in `clientAdditionalRuntimeClasspath` made it visible as a library but did not discover it as a mod. The main/server runtime must not include BuildPrint.
- A real client startup should log `BuildPrint editor: buildprint_ae2:craft_missing added to place`. This verifies plugin discovery without relying only on compilation.
- AE2's `GameTestHelper.makeMockPlayer` returns a plain `Player`, not a `ServerPlayer`. Keep AE2 service boundaries player-based where possible; use `FakePlayer` with survival mode when a real `ServerPlayer` is required.
