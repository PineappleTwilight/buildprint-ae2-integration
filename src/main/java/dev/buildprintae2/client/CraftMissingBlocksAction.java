package dev.buildprintae2.client;

import com.buildprint.api.editor.BuildprintAction;
import com.buildprint.api.editor.EditorState;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** One-shot BuildPrint Editor action for eligible schematic crafting. */
final class CraftMissingBlocksAction implements BuildprintAction {
    @Override
    public String id() {
        return "buildprint_ae2:craft_missing";
    }

    @Override
    public Component name() {
        return Component.literal("Craft missing blocks");
    }

    @Override
    public ItemStack icon() {
        return new ItemStack(Items.CRAFTING_TABLE);
    }

    @Override
    public boolean usable(EditorState state) {
        return SchematicCraftQueueController.canQueue(state);
    }

    @Override
    public void run(EditorState state) {
        SchematicCraftQueueController.queue(state);
    }
}
