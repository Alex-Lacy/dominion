package io.github.alexlacy.dominion.claims;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.core.Treaty;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jspecify.annotations.Nullable;

/**
 * Treaties as documents. /treaty write <player> <tier> (a sheet of paper) makes a Treaty signed by you and
 * offered to that player; when they use it, they sign too and it takes effect for both. Either side can tear
 * it up with /treaty end <player>. Saved with the world (data/dominion_treaties.dat).
 */
public final class Treaties {
    private Treaties() {}

    /** The saved table of treaties. */
    public static final class Data extends SavedData {
        public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("treaties").forGetter(d -> d.table.format())
        ).apply(i, s -> new Data(Treaty.Table.parse(s))));
        public static final SavedDataType<Data> TYPE = new SavedDataType<>(Identifier.parse("dominion:treaties"), Data::new, CODEC);

        final Treaty.Table table;

        public Data() {
            this(new Treaty.Table());
        }

        Data(Treaty.Table table) {
            this.table = table;
        }
    }

    private static @Nullable Data data;

    public static void start(MinecraftServer server) {
        data = server.overworld().getDataStorage().computeIfAbsent(Data.TYPE);
    }

    public static void stop() {
        data = null;
    }

    /** The treaty between a land's owner and someone in it (ALLIANCE for the owner themself). */
    public static Treaty.Tier tier(UUID owner, @Nullable UUID visitor) {
        if (visitor == null) return Treaty.Tier.NONE;
        if (owner.equals(visitor)) return Treaty.Tier.ALLIANCE;
        Data d = data;
        return d == null ? Treaty.Tier.NONE : d.table.get(owner, visitor);
    }

    public static void set(UUID a, UUID b, Treaty.Tier t) {
        Data d = data;
        if (d == null) return;
        d.table.set(a, b, t);
        d.setDirty();
    }

    // ----- the document -----

    public static final class TreatyItem extends Item {
        public TreatyItem(Properties p) {
            super(p);
        }

        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            if (!(player instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
            ItemStack stack = p.getItemInHand(hand);
            String msg = sign(p, stack);
            p.sendSystemMessage(Component.literal(msg).withStyle(msg.startsWith(SIGNED) ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
            return msg.startsWith(SIGNED) ? InteractionResult.SUCCESS_SERVER : InteractionResult.FAIL;
        }
    }

    static final String SIGNED = "Treaty signed";

    public static ItemStack write(ServerPlayer from, UUID to, String toName, Treaty.Tier tier) {
        ItemStack stack = new ItemStack(ClaimEvents.TREATY.get());
        CompoundTag tag = new CompoundTag();
        tag.putString("from", from.getUUID().toString());
        tag.putString("from_name", from.getName().getString());
        tag.putString("to", to.toString());
        tag.putString("to_name", toName);
        tag.putString("tier", tier.id);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Treaty of " + tier.title() + ": " + from.getName().getString() + " & " + toName));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("Allows: " + tier.allows).withStyle(ChatFormatting.GRAY),
                Component.literal("Signed by " + from.getName().getString()).withStyle(ChatFormatting.GRAY),
                Component.literal("Awaiting " + toName + "'s signature: they use it to sign").withStyle(ChatFormatting.YELLOW))));
        return stack;
    }

    /** p uses a treaty document: the named partner signs it and it takes effect. */
    public static String sign(ServerPlayer p, ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        if (d == null) return "This treaty is blank. Write one with /treaty write <player> <tier>.";
        CompoundTag t = d.copyTag();
        String fromName = t.getStringOr("from_name", "?"), toName = t.getStringOr("to_name", "?");
        Treaty.Tier tier = Treaty.Tier.byId(t.getStringOr("tier", ""));
        UUID from, to;
        try {
            from = UUID.fromString(t.getStringOr("from", ""));
            to = UUID.fromString(t.getStringOr("to", ""));
        } catch (IllegalArgumentException e) {
            return "This treaty is blank. Write one with /treaty write <player> <tier>.";
        }
        if (tier == null) return "This treaty is damaged.";
        if (t.getBooleanOr("signed", false)) {
            Treaty.Tier now = tier(from, to);
            return "A signed treaty between " + fromName + " and " + toName + ". In force now: " + (now == Treaty.Tier.NONE ? "none (it was ended)" : now.title()) + ".";
        }
        if (p.getUUID().equals(from)) return "You've signed this treaty. Give it to " + toName + " to sign.";
        if (!p.getUUID().equals(to)) return "This treaty is between " + fromName + " and " + toName + "; only " + toName + " can sign it.";
        if (data == null) return "Treaties only work in a Dominion world.";
        set(from, to, tier);
        t.putBoolean("signed", true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("Allows: " + tier.allows).withStyle(ChatFormatting.GRAY),
                Component.literal("Signed by " + fromName + " and " + toName).withStyle(ChatFormatting.GREEN))));
        var server = p.level().getServer();
        ServerPlayer other = server == null ? null : server.getPlayerList().getPlayer(from);
        if (other != null) other.sendSystemMessage(Component.literal(toName + " signed your Treaty of " + tier.title() + ". It's in force.").withStyle(ChatFormatting.GREEN));
        return SIGNED + ": Treaty of " + tier.title() + " with " + fromName + " is in force. Each of you may now use " + tier.allows + " in the other's land.";
    }

    // ----- commands -----

    public static void register(RegisterCommandsEvent event) {
        var tiers = List.of("passage", "trust", "alliance");
        event.getDispatcher().register(Commands.literal("treaty")
                .executes(Treaties::list)
                .then(Commands.literal("write").then(Commands.argument("player", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(c.getSource().getOnlinePlayerNames(), b))
                        .then(Commands.argument("tier", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(tiers, b))
                                .executes(Treaties::writeCommand))))
                .then(Commands.literal("end").then(Commands.argument("player", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(c.getSource().getOnlinePlayerNames(), b))
                        .executes(Treaties::end))));
    }

    private static @Nullable UUID uuidOf(MinecraftServer server, String name) {
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) return online.getUUID();
        var s = Claims.session();
        if (s == null) return null;
        for (UUID u : new java.util.HashSet<>(s.state().map().all().values())) if (Claims.nameOf(u).equalsIgnoreCase(name)) return u;
        return null;
    }

    private static int writeCommand(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String msg = writeFor(p, StringArgumentType.getString(c, "player"), StringArgumentType.getString(c, "tier"));
        if (msg.startsWith("Treaty written")) c.getSource().sendSuccess(() -> Component.literal(msg).withStyle(ChatFormatting.GREEN), false);
        else c.getSource().sendFailure(Component.literal(msg));
        return msg.startsWith("Treaty written") ? 1 : 0;
    }

    /** Writes a treaty document for p to hand to the named player. Starts with "Treaty written" on success. */
    public static String writeFor(ServerPlayer p, String name, String tierId) {
        if (data == null) return "Treaties only work in a Dominion world.";
        Treaty.Tier tier = Treaty.Tier.byId(tierId);
        if (tier == null || tier == Treaty.Tier.NONE) return "Pick a tier: passage, trust or alliance.";
        var server = p.level().getServer();
        UUID to = server == null ? null : uuidOf(server, name);
        if (to == null) return "No player called " + name + " (they need to be online, or hold land).";
        if (to.equals(p.getUUID())) return "A treaty needs two players.";
        var paper = net.minecraft.world.item.Items.PAPER;
        if (!p.isCreative() && Claims.count(p.getInventory(), paper) < 1) return "Writing a treaty takes a sheet of paper.";
        if (!p.isCreative()) Claims.take(p.getInventory(), paper, 1);
        String toName = server.getPlayerList().getPlayer(to) != null ? server.getPlayerList().getPlayer(to).getName().getString() : Claims.nameOf(to);
        ItemStack stack = write(p, to, toName, tier);
        if (!p.getInventory().add(stack)) p.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), stack));
        return "Treaty written: Treaty of " + tier.title() + " with " + toName + ". Give it to them; it takes effect when they sign it.";
    }

    private static int end(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String name = StringArgumentType.getString(c, "player");
        var server = p.level().getServer();
        UUID other = server == null ? null : uuidOf(server, name);
        if (other == null || tier(p.getUUID(), other) == Treaty.Tier.NONE) {
            c.getSource().sendFailure(Component.literal("You have no treaty with " + name + "."));
            return 0;
        }
        set(p.getUUID(), other, Treaty.Tier.NONE);
        c.getSource().sendSuccess(() -> Component.literal("You tore up your treaty with " + name + ".").withStyle(ChatFormatting.YELLOW), false);
        ServerPlayer o = server.getPlayerList().getPlayer(other);
        if (o != null) o.sendSystemMessage(Component.literal(p.getName().getString() + " tore up your treaty.").withStyle(ChatFormatting.RED));
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Data d = data;
        StringBuilder sb = new StringBuilder("Treaties:");
        if (d == null || d.table.of(p.getUUID()).isEmpty()) {
            sb.append("\nNone. /treaty write <player> <passage|trust|alliance> drafts one (a sheet of paper).");
        } else {
            d.table.of(p.getUUID()).forEach((u, t) -> sb.append("\n  ").append(Claims.nameOf(u)).append(": ").append(t.title()).append(" (").append(t.allows).append(")"));
            sb.append("\n/treaty end <player> tears one up.");
        }
        String text = sb.toString();
        c.getSource().sendSuccess(() -> Component.literal(io.github.alexlacy.dominion.core.Pretty.report(text)), false);
        return 1;
    }
}
