package site.mrmacaw.toxiss.regen.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import site.mrmacaw.toxiss.core.api.permission.Permissions;
import site.mrmacaw.toxiss.regen.ToxissRegenPlugin;
import site.mrmacaw.toxiss.regen.region.Region;

/** {@code /regen} (was {@code /blossom}): create, resave, manage, regenerate, interval and reload. */
public final class RegenCommand {

    private static final String PREFIX = ToxissRegenPlugin.PREFIX;

    private final ToxissRegenPlugin plugin;

    public RegenCommand(ToxissRegenPlugin plugin) {
        this.plugin = plugin;
    }

    public LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("regen")
                .requires(source -> Permissions.has(source.getSender(), ToxissRegenPlugin.ADMIN))
                .executes(ctx -> help(sender(ctx)))
                .then(Commands.literal("create")
                        .executes(ctx -> reply(sender(ctx), PREFIX + " <gray>→ Select the arena with //wand, then use /regen create <name></gray>"))
                        .then(Commands.argument("name", StringArgumentType.word())
                                .executes(ctx -> create(sender(ctx), StringArgumentType.getString(ctx, "name")))))
                .then(Commands.literal("resave").then(region().executes(ctx -> resave(sender(ctx), region(ctx)))))
                .then(Commands.literal("manage").then(region().executes(ctx -> manage(sender(ctx), region(ctx)))))
                .then(Commands.literal("regenerate").then(region().executes(ctx -> regenerate(sender(ctx), region(ctx)))))
                .then(Commands.literal("interval")
                        .executes(ctx -> reply(sender(ctx), PREFIX + " <gray>→ Missing arguments. Please use /regen interval <region> <interval> <unit></gray>"))
                        .then(region()
                                .executes(ctx -> reply(sender(ctx), PREFIX + " <gray>→ Missing arguments. Please use /regen interval <region> <interval> <unit></gray>"))
                                .then(Commands.argument("interval", IntegerArgumentType.integer(1))
                                        .then(Commands.argument("unit", StringArgumentType.word())
                                                .suggests((ctx, builder) -> {
                                                    List.of("ms", "s", "m", "h").forEach(builder::suggest);
                                                    return builder.buildFuture();
                                                })
                                                .executes(ctx -> interval(sender(ctx), region(ctx), IntegerArgumentType.getInteger(ctx, "interval"),
                                                        StringArgumentType.getString(ctx, "unit")))))))
                .then(Commands.literal("reload").executes(ctx -> reload(sender(ctx))))
                .build();
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> region() {
        return Commands.argument("region", StringArgumentType.word()).suggests((ctx, builder) -> {
            plugin.regions().regions().forEach(region -> builder.suggest(region.name()));
            return builder.buildFuture();
        });
    }

    private Region region(CommandContext<CommandSourceStack> ctx) {
        return plugin.regions().region(StringArgumentType.getString(ctx, "region"));
    }

    private static CommandSender sender(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getSender();
    }

    private int help(CommandSender sender) {
        sender.sendRichMessage(" ");
        header(sender);
        sender.sendRichMessage(" ");
        sender.sendRichMessage("<gradient:#8c75a5:#f46c90>/regen create <name></gradient> <gray>→ Create a region from your WorldEdit selection.</gray>");
        sender.sendRichMessage("<gradient:#8c75a5:#f46c90>/regen resave <region></gradient> <gray>→ Save the region's blocks as they are now.</gray>");
        sender.sendRichMessage("<gradient:#8c75a5:#f46c90>/regen manage <region></gradient> <gray>→ View/edit a region.</gray>");
        sender.sendRichMessage("<gradient:#8c75a5:#f46c90>/regen regenerate <region></gradient> <gray>→ Regenerate a specific region.</gray>");
        sender.sendRichMessage("<gradient:#8c75a5:#f46c90>/regen interval <region> <time> <unit></gradient> <gray>→ Set regeneration interval for a region.</gray>");
        sender.sendRichMessage("<gradient:#8c75a5:#f46c90>/regen reload</gradient> <gray>→ Reload the plugin's configurations.</gray>");
        sender.sendRichMessage(" ");
        return Command.SINGLE_SUCCESS;
    }

    /** Makes the region from the player's WorldEdit selection, saves its schematic and starts its timer. */
    private int create(CommandSender sender, String name) {
        if (!(sender instanceof Player player)) {
            return reply(sender, "<red>Players are only allowed to use this command!");
        }
        Location[] box = plugin.worldEdit().selection(player);
        if (box == null) {
            return reply(player, PREFIX + " <gray>→ Select the arena with //wand first (left and right click two corners).</gray>");
        }
        Region region;
        try {
            region = plugin.regions().create(name, name, box[0], box[1]);
        } catch (IllegalArgumentException refused) {
            return reply(player, PREFIX + " <gray>→ " + refused.getMessage() + "</gray>");
        }
        player.sendRichMessage(" ");
        header(player);
        player.sendRichMessage(" ");
        player.sendRichMessage("<gray>→ Region <gradient:#8c75a5:#f46c90>" + region.name() + "</gradient> has been created. Saving its schematic...</gray>");
        player.sendRichMessage(" ");
        plugin.tasks().capture(region, player);
        return Command.SINGLE_SUCCESS;
    }

    private int resave(CommandSender sender, Region region) {
        if (region == null || !region.valid()) {
            return reply(sender, PREFIX + " <gray>→ Region does not exist. Please provide a valid region.</gray>");
        }
        sender.sendRichMessage(PREFIX + " <gray>→ Saving <gradient:#8c75a5:#f46c90>" + region.name() + "</gradient>...</gray>");
        plugin.tasks().capture(region, sender);
        return Command.SINGLE_SUCCESS;
    }

    private int manage(CommandSender sender, Region region) {
        if (!(sender instanceof Player player)) {
            return reply(sender, "<red>Players are only allowed to use this command!");
        }
        if (region == null) {
            return reply(player, PREFIX + " <gray>→ Region does not exist. Please provide a valid region.</gray>");
        }
        plugin.menus().manage(player, region);
        return Command.SINGLE_SUCCESS;
    }

    private int regenerate(CommandSender sender, Region region) {
        if (region == null || !region.valid() || !plugin.worldEdit().hasSchematic(region.name())) {
            return reply(sender, PREFIX + " <gray>→ Region does not exist. Please provide a valid region.</gray>");
        }
        plugin.tasks().regenerate(region);
        sender.sendRichMessage(" ");
        header(sender);
        sender.sendRichMessage(" ");
        sender.sendRichMessage("<gray>→ The region has been regenerated.</gray>");
        sender.sendRichMessage(" ");
        return Command.SINGLE_SUCCESS;
    }

    private int interval(CommandSender sender, Region region, int value, String unit) {
        if (region == null) {
            return reply(sender, PREFIX + " <gray>→ Invalid arguments. Please use /regen interval <region> <interval> <unit></gray>");
        }
        long ms = switch (unit) {
            case "ms" -> value;
            case "s" -> value * 1_000L;
            case "m" -> value * 60_000L;
            case "h" -> value * 3_600_000L;
            default -> -1L;
        };
        if (ms < 0) {
            return reply(sender, PREFIX + " <gray>→ Invalid time unit. Example usage: /regen interval <region> 1 m</gray>");
        }
        // Less than a tick cannot be scheduled and would only hammer the server.
        if (ms < 50) {
            return reply(sender, PREFIX + " <gray>→ Invalid arguments. Please use /regen interval <region> <interval> <unit></gray>");
        }
        plugin.regions().interval(region.name(), ms);
        sender.sendRichMessage(" ");
        header(sender);
        sender.sendRichMessage(" ");
        sender.sendRichMessage("<gray>→ Region <color:#f29db4>" + region.name() + "</color></gray> <gray>interval set to <color:#f29db4>" + value + unit + ".</color></gray>");
        sender.sendRichMessage(" ");
        return Command.SINGLE_SUCCESS;
    }

    private int reload(CommandSender sender) {
        plugin.reload();
        sender.sendRichMessage(" ");
        header(sender);
        sender.sendRichMessage(" ");
        sender.sendRichMessage("<gray>→ The plugin's configuration has been reloaded.</gray>");
        sender.sendRichMessage(" ");
        return Command.SINGLE_SUCCESS;
    }

    private void header(CommandSender sender) {
        sender.sendRichMessage(PREFIX + " <gray>(v" + plugin.getPluginMeta().getVersion() + ")</gray>");
    }

    private static int reply(CommandSender sender, String message) {
        sender.sendRichMessage(message);
        return Command.SINGLE_SUCCESS;
    }
}
