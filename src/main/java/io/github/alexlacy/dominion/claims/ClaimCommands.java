package io.github.alexlacy.dominion.claims;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimMap;
import io.github.alexlacy.dominion.core.TributePicker;
import io.github.alexlacy.dominion.planner.ClaimQuote;
import io.github.alexlacy.dominion.planner.ClaimSurvey;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * /claim: the cell you stand in: owner, or price and why. /claim pay: pay and take it. /claim info: your territory.
 * /claim map: the claim table's map around you. Open to every player. The claim table block shows the same map and
 * lets you pay for any open cell on it while you stand at the table.
 */
public final class ClaimCommands {
    private ClaimCommands() {}

    public static void register(RegisterCommandsEvent event) {
        build(event.getDispatcher());
    }

    public static void build(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("claim")
                .executes(ClaimCommands::show)
                .then(Commands.literal("pay").executes(ClaimCommands::pay))
                .then(Commands.literal("info").executes(ClaimCommands::info))
                .then(Commands.literal("map").executes(ClaimCommands::map))
                .then(Commands.literal("outline").executes(ClaimCommands::outline))
                .then(Commands.literal("score").executes(ClaimCommands::score))
                .then(Commands.literal("deed").executes(ClaimCommands::deed))
                .then(Commands.literal("colour")
                        .executes(ClaimCommands::colour)
                        .then(Commands.argument("name", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((ctx, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                        java.util.stream.IntStream.range(0, io.github.alexlacy.dominion.core.PlayerColours.count())
                                                .mapToObj(io.github.alexlacy.dominion.core.PlayerColours::name), b))
                                .executes(ClaimCommands::setColour))));
    }

    private static boolean ready(CommandSourceStack s) {
        if (Claims.session() == null) {
            s.sendFailure(Component.literal("Claims only work in a Dominion world."));
            return false;
        }
        return true;
    }

    private static int show(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack s = c.getSource();
        if (!ready(s)) return 0;
        ServerPlayer p = s.getPlayerOrException();
        String here = io.github.alexlacy.dominion.scarcity.GrowthRules.describePlace(p.level(), p.getX(), p.getZ());
        if (here != null) s.sendSuccess(() -> Component.literal("§7Here: §f" + here), false);
        CellPos cell = Claims.cellAt(p.blockPosition());
        UUID owner = Claims.owner(cell);
        ClaimSurvey.CellInfo info = Claims.session().survey().cell(cell);
        String where = "§6Cell " + cell.x() + ", " + cell.z() + " §7(" + Claims.shortName(info.mainBiome()) + (info.coastal() ? ", coast" : "") + ")";
        if (owner != null) {
            String who = owner.equals(p.getUUID()) ? "§ayours" : "§cowned by " + Claims.nameOf(owner);
            s.sendSuccess(() -> Component.literal(where + "§7 is " + who + "§7."), false);
            return 1;
        }
        ClaimQuote.Quote q = Claims.quote(p, cell);
        if (!q.ok()) {
            s.sendSuccess(() -> Component.literal(where + "§7: " + Claims.why(q.check())), false);
            return 0;
        }
        List<String> missing = Claims.missing(p.getInventory(), q);
        String items = items(q);
        s.sendSuccess(() -> Component.literal(where + "§7: your claim #" + q.claimNumber() + (q.infill() ? " (infill discount)" : "")
                + "\n§7Price: §6" + items
                + (missing.isEmpty() ? "\n§aYou have everything: /claim pay to take it." : "\n§cStill needed: §f" + String.join(", ", missing) + ".")), false);
        return 1;
    }

    public static String items(ClaimQuote.Quote q) {
        StringBuilder sb = new StringBuilder();
        for (TributePicker.Slot slot : q.slots()) {
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(slot.qty()).append(' ').append(Claims.shortName(slot.item()));
            if (slot.foreign()) sb.append(" (from ").append(Claims.shortName(slot.biome())).append(')');
        }
        return sb.toString();
    }

    private static int pay(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack s = c.getSource();
        if (!ready(s)) return 0;
        ServerPlayer p = s.getPlayerOrException();
        CellPos cell = Claims.cellAt(p.blockPosition());
        String problem = Claims.pay(p, cell);
        if (problem != null) {
            s.sendFailure(Component.literal(problem));
            return 0;
        }
        int owned = Claims.session().state().map().cellsOf(p.getUUID()).size();
        s.sendSuccess(() -> Component.literal("Claimed cell " + cell.x() + ", " + cell.z() + ". You own " + owned + " cells.").withStyle(net.minecraft.ChatFormatting.GREEN), false);
        return 1;
    }

    private static int map(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack s = c.getSource();
        if (!ready(s)) return 0;
        ClaimTable.openHere(s.getPlayerOrException());
        return 1;
    }

    private static int outline(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack s = c.getSource();
        if (!ready(s)) return 0;
        ServerPlayer p = s.getPlayerOrException();
        boolean shown = Claims.session().state().toggleOutline(p.getUUID());
        TerritorySync.onLogin(p);
        s.sendSuccess(() -> Component.literal(shown ? "Territory outlines shown." : "Territory outlines hidden. /claim outline shows them again."), false);
        return 1;
    }

    private static int deed(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack s = c.getSource();
        if (!ready(s)) return 0;
        ServerPlayer p = s.getPlayerOrException();
        String msg = writeDeed(p);
        if (msg.startsWith("Deed written")) s.sendSuccess(() -> Component.literal(msg).withStyle(net.minecraft.ChatFormatting.GREEN), false);
        else s.sendFailure(Component.literal(msg));
        return msg.startsWith("Deed written") ? 1 : 0;
    }

    /** /claim deed: a Land Deed for the cell you stand in, for a sheet of paper. Public for the smoke test. */
    public static String writeDeed(ServerPlayer p) {
        var cell = Claims.cellAt(p.blockPosition());
        var map = Claims.session().state().map();
        if (!p.getUUID().equals(map.owner(cell).orElse(null))) return "Stand in a cell of your own land to write a deed for it.";
        if (map.cellsOf(p.getUUID()).size() <= 1) return "That's your last cell; it can't be signed away.";
        var paper = net.minecraft.world.item.Items.PAPER;
        if (!p.isCreative() && Claims.count(p.getInventory(), paper) < 1) return "Writing a deed takes a sheet of paper.";
        if (!p.isCreative()) Claims.take(p.getInventory(), paper, 1);
        var stack = DeedItem.create(p, cell);
        if (!p.getInventory().add(stack)) p.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), stack));
        return "Deed written for the " + DeedItem.describe(cell) + ". The cell stays yours until someone else uses the deed. Keep it safe: a carried deed drops when you die.";
    }

    private static int score(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack s = c.getSource();
        if (!ready(s)) return 0;
        String text = io.github.alexlacy.dominion.score.VictoryPoints.describe(s.getPlayerOrException());
        s.sendSuccess(() -> Component.literal(io.github.alexlacy.dominion.core.Pretty.report(text)), false);
        return 1;
    }

    private static int colour(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack s = c.getSource();
        if (!ready(s)) return 0;
        ServerPlayer p = s.getPlayerOrException();
        String mine = io.github.alexlacy.dominion.core.PlayerColours.name(Claims.session().state().colour(p.getUUID()));
        s.sendSuccess(() -> Component.literal("Your territory colour is " + mine + ". Change it with /claim colour <name>: "
                + io.github.alexlacy.dominion.core.PlayerColours.names() + "."), false);
        return 1;
    }

    private static int setColour(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack s = c.getSource();
        if (!ready(s)) return 0;
        ServerPlayer p = s.getPlayerOrException();
        String want = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "name");
        int idx = io.github.alexlacy.dominion.core.PlayerColours.byName(want);
        var state = Claims.session().state();
        if (idx < 0) {
            s.sendFailure(Component.literal("No colour called " + want + ". Pick one of: " + io.github.alexlacy.dominion.core.PlayerColours.names() + "."));
            return 0;
        }
        if (state.colourTaken(idx, p.getUUID())) {
            s.sendFailure(Component.literal(io.github.alexlacy.dominion.core.PlayerColours.name(idx) + " is someone else's colour."));
            return 0;
        }
        state.setColour(p.getUUID(), idx);
        s.sendSuccess(() -> Component.literal("Your territory colour is now " + io.github.alexlacy.dominion.core.PlayerColours.name(idx) + "."), false);
        return 1;
    }

    private static int info(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        CommandSourceStack s = c.getSource();
        if (!ready(s)) return 0;
        ServerPlayer p = s.getPlayerOrException();
        var session = Claims.session();
        ClaimMap map = session.state().map();
        int owned = map.cellsOf(p.getUUID()).size();
        var l = session.layout();
        s.sendSuccess(() -> Component.literal("§6You own " + owned + " cells §7(" + Math.max(0, owned - 9) + " bought).\n§7Fair share: §fabout "
                + Math.round(l.fairShare()) + " cells of " + l.cellBlocks() + " x " + l.cellBlocks() + " blocks.\n"
                + "§7Biomes: §f" + session.quotes().ownedMix(map, p.getUUID())), false);
        return 1;
    }

}
