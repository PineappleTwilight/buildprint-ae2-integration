package dev.buildprintae2;

import static org.assertj.core.api.Assertions.assertThat;

import net.neoforged.neoforge.common.ModConfigSpec;

import org.junit.jupiter.api.Test;

class BuildPrintAe2ConfigTest {
    @Test
    void printerAutoBreakIsOptIn() {
        ModConfigSpec.ConfigValue<?> setting = (ModConfigSpec.ConfigValue<?>)
                BuildPrintAe2Config.CLIENT_SPEC.getValues().get("printerAutoBreak");

        assertThat(setting).isNotNull();
        assertThat(setting.getDefault()).isEqualTo(false);
    }
}
