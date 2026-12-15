package dev.buildprintae2;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Side-specific timing configuration for BuildPrint restocking. */
public final class BuildPrintAe2Config {
    private static final int DEFAULT_CLIENT_INTERVAL_TICKS = 10;
    private static final int DEFAULT_SERVER_INTERVAL_TICKS = 5;
    private static final int MIN_INTERVAL_TICKS = 1;
    private static final int MAX_INTERVAL_TICKS = 200;
    private static final boolean DEFAULT_AUTOCRAFT_MISSING_BLOCKS = false;

    private static final ModConfigSpec.IntValue CLIENT_RESTOCK_INTERVAL;
    private static final ModConfigSpec.BooleanValue CLIENT_PRINTER_AUTO_BREAK;
    private static final ModConfigSpec.IntValue SERVER_MINIMUM_REQUEST_INTERVAL;
    private static final ModConfigSpec.BooleanValue AUTOCRAFT_MISSING_BLOCKS;

    public static final ModConfigSpec CLIENT_SPEC;
    public static final ModConfigSpec SERVER_SPEC;

    static {
        ModConfigSpec.Builder client = new ModConfigSpec.Builder();
        CLIENT_RESTOCK_INTERVAL = client
                .comment("Ticks between BuildPrint material scans and restock requests.",
                        "20 ticks are one second at the normal client tick rate.")
                .defineInRange("restockIntervalTicks", DEFAULT_CLIENT_INTERVAL_TICKS,
                        MIN_INTERVAL_TICKS, MAX_INTERVAL_TICKS);
        CLIENT_PRINTER_AUTO_BREAK = client
                .comment("Allow printer mode to mine WRONG_BLOCK and WRONG_STATE positions",
                        "with the fastest suitable hotbar tool using normal survival mechanics.",
                        "Disabled by default because this replaces existing blocks.")
                .define("printerAutoBreak", false);
        CLIENT_SPEC = client.build();

        ModConfigSpec.Builder server = new ModConfigSpec.Builder();
        SERVER_MINIMUM_REQUEST_INTERVAL = server
                .comment("Minimum game ticks between accepted restock requests from one player.",
                        "Requests arriving sooner are ignored.")
                .defineInRange("minimumRequestIntervalTicks", DEFAULT_SERVER_INTERVAL_TICKS,
                        MIN_INTERVAL_TICKS, MAX_INTERVAL_TICKS);
        AUTOCRAFT_MISSING_BLOCKS = server
                .comment("Allow AE2 to craft the exact missing amount of block items during restock",
                        "when no usable patternless stock exists. Crafted items are inserted into ME storage;",
                        "they reach the player only through the normal powered wireless extraction path.",
                        "Also enables the BuildPrint editor's manual queue of missing blocks.",
                        "Disabling cancels all pending crafting work managed by this mod.")
                .define("autocraftMissingBlocks", DEFAULT_AUTOCRAFT_MISSING_BLOCKS);
        SERVER_SPEC = server.build();
    }

    private BuildPrintAe2Config() {
    }

    public static int clientRestockIntervalTicks() {
        return CLIENT_RESTOCK_INTERVAL.getAsInt();
    }

    public static boolean clientPrinterAutoBreak() {
        return CLIENT_PRINTER_AUTO_BREAK.getAsBoolean();
    }

    public static int serverMinimumRequestIntervalTicks() {
        return SERVER_MINIMUM_REQUEST_INTERVAL.getAsInt();
    }

    public static boolean serverAutocraftMissingBlocks() {
        return AUTOCRAFT_MISSING_BLOCKS.getAsBoolean();
    }

    /**
     * Changes the server setting at runtime. Intended for tests and for deployments that flip the
     * toggle without a config reload; production code should prefer editing the config file.
     */
    public static void setServerAutocraftMissingBlocks(boolean value) {
        AUTOCRAFT_MISSING_BLOCKS.set(value);
    }
}
