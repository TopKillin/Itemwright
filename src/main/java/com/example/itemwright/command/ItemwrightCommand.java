package com.example.itemwright.command;

import com.example.itemwright.config.Suggest;
import com.example.itemwright.forge.Forges;
import com.example.itemwright.item.ItemDefinition;
import com.example.itemwright.item.Items;
import com.example.itemwright.config.Problems;
import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.slots.Slotting;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.Collection;
import java.util.List;
import java.util.TreeMap;

/** /itemwright give, list, slots and reload. */
@EventBusSubscriber(modid = ItemwrightMod.MODID)
public final class ItemwrightCommand {
    private static final int MAX_PROBLEMS_SHOWN = 10;

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) { event.getDispatcher().register(build()); }

    static LiteralArgumentBuilder<CommandSourceStack> build() {
        return Commands.literal("itemwright").requires(source -> source.hasPermission(2))
                .then(Commands.literal("give")
                        .then(Commands.argument("players", EntityArgument.players())
                                .then(Commands.argument("item", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(Items.all().keySet(), builder))
                                        .executes(context -> give(context, 1))
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 640))
                                                .executes(context -> give(context, IntegerArgumentType.getInteger(context, "amount")))))))
                .then(Commands.literal("list").executes(ItemwrightCommand::list))
                .then(Commands.literal("slots")
                        .then(Commands.argument("kind", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(Slotting.kinds().keySet(), builder))
                                .then(Commands.argument("amount", IntegerArgumentType.integer(0, 12)).executes(ItemwrightCommand::slots))))
                .then(Commands.literal("reload").executes(ItemwrightCommand::reload));
    }

    private static int give(CommandContext<CommandSourceStack> context, int amount) throws CommandSyntaxException {
        Collection<ServerPlayer> players = EntityArgument.getPlayers(context, "players");
        String id = StringArgumentType.getString(context, "item");
        ItemDefinition item = Items.all().get(id);
        if (item == null) {
            context.getSource().sendFailure(Component.literal("There is no item called '" + id + "'."
                    + Suggest.closest(id, Items.all().keySet()) + " They are in config/itemwright/items"));
            return 0;
        }
        for (ServerPlayer player : players) {
            for (int left = amount; left > 0; ) {
                ItemStack stack = item.stack().copyWithCount(Math.min(left, item.stack().getMaxStackSize()));
                left -= stack.getCount();
                ItemHandlerHelper.giveItemToPlayer(player, stack);
            }
        }
        context.getSource().sendSuccess(() -> Component.literal("Gave " + (amount == 1 ? "" : amount + " ")).append(item.stack().getDisplayName())
                .append(" to ").append(players.size() == 1 ? players.iterator().next().getDisplayName() : Component.literal(players.size() + " players")), true);
        return players.size();
    }

    private static int list(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        if (Items.all().isEmpty()) {
            source.sendSuccess(() -> Component.literal("No items loaded. Add some in config/itemwright/items"), false);
            return 0;
        }
        MutableComponent message = Component.literal("Items (click to get one):").withStyle(ChatFormatting.GRAY);
        new TreeMap<>(Items.all()).forEach((id, item) -> {
            String command = "/itemwright give @s " + id;
            message.append(Component.literal("\n " + id).withStyle(style -> style.withColor(ChatFormatting.WHITE)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ITEM, new HoverEvent.ItemStackInfo(item.stack())))))
                    .append(Component.literal("  " + item.file()).withStyle(ChatFormatting.DARK_GRAY));
        });
        source.sendSuccess(() -> message, false);
        return Items.all().size();
    }

    /** Changes the item in your hand. */
    private static int slots(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ItemStack stack = context.getSource().getPlayerOrException().getMainHandItem();
        String kind = StringArgumentType.getString(context, "kind");
        if (!Slotting.kinds().containsKey(kind)) {
            context.getSource().sendFailure(Component.literal("There is no kind of slot called '" + kind + "'."
                    + Suggest.closest(kind, Slotting.kinds().keySet()) + " They are in config/itemwright/slots"));
            return 0;
        }
        if (!Slotting.setSlots(stack, kind, IntegerArgumentType.getInteger(context, "amount"))) {
            context.getSource().sendFailure(Component.literal(stack.isEmpty() ? "Hold the item that should get slots"
                    : stack.getMaxStackSize() > 1 ? "Items that can be stacked can't have slots" : "An item can have at most 12 slots"));
            return 0;
        }
        int now = Slotting.slotsOf(stack).getOrDefault(kind, 0);
        context.getSource().sendSuccess(() -> stack.getDisplayName().copy().append(" has " + now + " " + kind + (now == 1 ? " slot" : " slots") + " now"), true);
        return now;
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        CommandSourceStack source = context.getSource();
        Items.reload(source.getServer());
        int count = Items.all().size();
        source.sendSuccess(() -> Component.literal("Loaded " + count + (count == 1 ? " item" : " items")
                + ", " + Slotting.kinds().size() + (Slotting.kinds().size() == 1 ? " kind of slot" : " kinds of slots")
                + ", " + Forges.kinds().size() + (Forges.kinds().size() == 1 ? " forge" : " forges")
                + " and " + Slotting.attunements().size() + (Slotting.attunements().size() == 1 ? " attunement." : " attunements.")).withStyle(ChatFormatting.GREEN), true);
        List<Problems.Problem> problems = Items.problems();
        for (Problems.Problem problem : problems.subList(0, Math.min(MAX_PROBLEMS_SHOWN, problems.size()))) {
            source.sendSystemMessage(Component.literal(problem.toString()).withStyle(problem.blocking() ? ChatFormatting.RED : ChatFormatting.YELLOW));
        }
        if (problems.size() > MAX_PROBLEMS_SHOWN) {
            source.sendSystemMessage(Component.literal("...and " + (problems.size() - MAX_PROBLEMS_SHOWN)
                    + " more. They are all in logs/latest.log").withStyle(ChatFormatting.RED));
        }
        if (!Items.keptOld().isEmpty()) {
            source.sendSystemMessage(Component.literal("Still using the old version of: " + String.join(", ", Items.keptOld())).withStyle(ChatFormatting.YELLOW));
        }
        return count;
    }

    private ItemwrightCommand() {}
}
