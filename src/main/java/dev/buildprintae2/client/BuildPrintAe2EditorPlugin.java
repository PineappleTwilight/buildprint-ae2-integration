package dev.buildprintae2.client;

import com.buildprint.api.editor.BuildprintEditor;
import com.buildprint.api.editor.BuildprintEditorPlugin;
import com.buildprint.api.editor.BuildprintPlugin;

/** Registers BuildPrint Editor integration only when BuildPrint loads this plugin. */
@BuildprintPlugin
public final class BuildPrintAe2EditorPlugin implements BuildprintEditorPlugin {
    @Override
    public void registerEditor() {
        BuildprintEditor.registerAction(BuildprintEditor.PLACE, new CraftMissingBlocksAction());
    }
}
