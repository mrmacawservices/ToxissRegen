package site.mrmacaw.toxiss.regen.menu;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.entity.Player;
import site.mrmacaw.toxiss.regen.ToxissRegenPlugin;

/** Asks a player for one line of text with Paper's dialog screen (replaces Blossom's AnvilGUI). */
final class TextPrompt {

    private TextPrompt() {
    }

    /** Shows the prompt; onSubmit runs on the player's thread with the trimmed text, never blank. */
    static void ask(ToxissRegenPlugin plugin, Player player, String title, String label, Consumer<String> onSubmit) {
        ActionButton done = ActionButton.builder(Component.text("Done"))
                .action(DialogAction.customClick((view, audience) -> {
                    String text = view.getText("value");
                    if (text != null && !text.isBlank()) {
                        plugin.schedulers().runEntity(player, () -> onSubmit.accept(text.strip()), () -> { });
                    }
                }, ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(5)).build()))
                .build();
        Dialog dialog = Dialog.create(factory -> factory.empty()
                .base(DialogBase.builder(Component.text(title))
                        .inputs(List.of(DialogInput.text("value", Component.text(label)).maxLength(64).build()))
                        .build())
                .type(DialogType.confirmation(done, ActionButton.builder(Component.text("Cancel")).build())));
        player.closeInventory();
        player.showDialog(dialog);
    }
}
