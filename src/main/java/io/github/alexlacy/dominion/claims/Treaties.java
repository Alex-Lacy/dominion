package io.github.alexlacy.dominion.claims;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.core.Treaty;
import java.util.ArrayList;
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
 * Treaties, signed at a treaty table (see {@link TreatyTableBlockEntity}). A treaty is one-way: the land's owner
 * (the host) grants a guest what its tier allows in the host's own land. Signing makes two copies, one for each;
 * if either copy is destroyed (burnt, despawned, blown up) the treaty is void. /treaty lists yours and
 * /treaty end &lt;player&gt; ends any between you. Saved with the world (data/dominion_treaties.dat).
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

    public static boolean active() {
        return data != null;
    }

    /** What visitor may do in owner's land (ALLIANCE for the owner themself). */
    public static Treaty.Tier tier(UUID owner, @Nullable UUID visitor) {
        if (visitor == null) return Treaty.Tier.NONE;
        if (owner.equals(visitor)) return Treaty.Tier.ALLIANCE;
        Data d = data;
        return d == null ? Treaty.Tier.NONE : d.table.get(owner, visitor);
    }

    /** Records a treaty and returns its two copies: [host's, guest's]. */
    public static ItemStack[] conclude(UUID host, String hostName, UUID guest, String guestName, Treaty.Tier tier, String terms) {
        Data d = data;
        if (d == null) throw new IllegalStateException("not a Dominion world");
        Treaty.Grant g = d.table.sign(host, guest, tier, terms);
        d.setDirty();
        return new ItemStack[] {copy(g, hostName, guestName, true), copy(g, hostName, guestName, false)};
    }

    /** Ends every treaty between two players, either way. Returns how many. */
    public static int endBetween(UUID a, UUID b) {
        Data d = data;
        if (d == null) return 0;
        int n = d.table.endBetween(a, b);
        if (n > 0) d.setDirty();
        return n;
    }

    // ----- the documents -----

    public static final class TreatyItem extends Item {
        public TreatyItem(Properties p) {
            super(p);
        }

        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer p) {
                p.sendSystemMessage(Component.literal(read(p.getItemInHand(hand))).withStyle(ChatFormatting.YELLOW));
            }
            return InteractionResult.SUCCESS;
        }
    }

    static ItemStack copy(Treaty.Grant g, String hostName, String guestName, boolean hostCopy) {
        ItemStack stack = new ItemStack(ClaimEvents.TREATY.get());
        CompoundTag tag = new CompoundTag();
        tag.putLong("serial", g.serial());
        tag.putString("host", g.host().toString());
        tag.putString("host_name", hostName);
        tag.putString("guest", g.guest().toString());
        tag.putString("guest_name", guestName);
        tag.putString("tier", g.tier().id);
        tag.putString("terms", g.terms());
        tag.putBoolean("host_copy", hostCopy);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Treaty of " + g.tier().title() + ": " + guestName + " in " + hostName + "'s land"));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.literal(hostName + " grants " + guestName + ": " + g.tier().allows).withStyle(ChatFormatting.GRAY));
        lore.add(Component.literal("Only in " + hostName + "'s land.").withStyle(ChatFormatting.GRAY));
        if (!g.terms().isEmpty()) {
            for (String line : wrap("Terms: " + g.terms(), 40)) lore.add(Component.literal(line).withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
        }
        lore.add(Component.literal("Signed by " + hostName + " and " + guestName + ". " + (hostCopy ? hostName : guestName) + "'s copy, No. " + g.serial()).withStyle(ChatFormatting.GREEN));
        lore.add(Component.literal("If either copy is destroyed, the treaty is void.").withStyle(ChatFormatting.DARK_GRAY));
        stack.set(DataComponents.LORE, new ItemLore(lore));
        return stack;
    }

    static List<String> wrap(String text, int width) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > width) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) out.add(line.toString());
        return out;
    }

    /** The serial on a treaty copy, or 0 for a blank or old one. */
    public static long serial(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        return d == null ? 0 : d.copyTag().getLongOr("serial", 0);
    }

    /** Is this copy's treaty still in force? */
    public static boolean live(ItemStack stack) {
        Data d = data;
        long serial = serial(stack);
        return d != null && serial > 0 && d.table.bySerial(serial) != null;
    }

    /** What the document says, and whether it's in force. */
    public static String read(ItemStack stack) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        if (d == null || serial(stack) == 0) return "An old or blank treaty. Treaties are signed at a treaty table now.";
        CompoundTag t = d.copyTag();
        Treaty.Tier tier = Treaty.Tier.byId(t.getStringOr("tier", ""));
        String host = t.getStringOr("host_name", "?"), guest = t.getStringOr("guest_name", "?");
        String terms = t.getStringOr("terms", "");
        return "Treaty No. " + serial(stack) + ": " + host + " grants " + guest + " " + (tier == null ? "?" : tier.title() + " (" + tier.allows + ")")
                + " in " + host + "'s land." + (terms.isEmpty() ? "" : " Terms: " + terms)
                + (live(stack) ? " In force." : " VOID: a copy was destroyed, the treaty was ended, or a newer one replaced it.");
    }

    /** A treaty copy was destroyed: the treaty is void. Tells both sides. */
    public static boolean destroyed(ItemStack stack, @Nullable MinecraftServer server) {
        Data d = data;
        if (d == null || !live(stack)) return false;
        Treaty.Grant g = d.table.voidSerial(serial(stack));
        if (g == null) return false;
        d.setDirty();
        if (server != null) {
            for (UUID id : new UUID[] {g.host(), g.guest()}) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p != null) p.sendSystemMessage(Component.literal("A copy of the Treaty of " + g.tier().title() + " (" + Claims.nameOf(g.guest())
                        + " in " + Claims.nameOf(g.host()) + "'s land) was destroyed. The treaty is void.").withStyle(ChatFormatting.RED));
            }
        }
        return true;
    }

    // ----- commands -----

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("treaty")
                .executes(Treaties::list)
                .then(Commands.literal("end").then(Commands.argument("player", StringArgumentType.word())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(c.getSource().getOnlinePlayerNames(), b))
                        .executes(Treaties::end))));
    }

    static @Nullable UUID uuidOf(MinecraftServer server, String name) {
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) return online.getUUID();
        var s = Claims.session();
        if (s == null) return null;
        for (UUID u : new java.util.HashSet<>(s.state().map().all().values())) if (Claims.nameOf(u).equalsIgnoreCase(name)) return u;
        return null;
    }

    private static int end(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String name = StringArgumentType.getString(c, "player");
        var server = p.level().getServer();
        UUID other = server == null ? null : uuidOf(server, name);
        int n = other == null ? 0 : endBetween(p.getUUID(), other);
        if (n == 0) {
            c.getSource().sendFailure(Component.literal("You have no treaty with " + name + "."));
            return 0;
        }
        c.getSource().sendSuccess(() -> Component.literal("You ended " + (n == 1 ? "your treaty" : "both your treaties") + " with " + name + ". The copies are void.").withStyle(ChatFormatting.YELLOW), false);
        ServerPlayer o = server.getPlayerList().getPlayer(other);
        if (o != null) o.sendSystemMessage(Component.literal(p.getName().getString() + " ended your treaty. The copies are void.").withStyle(ChatFormatting.RED));
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Data d = data;
        StringBuilder sb = new StringBuilder("Treaties:");
        List<Treaty.Grant> mine = d == null ? List.of() : d.table.of(p.getUUID());
        if (mine.isEmpty()) {
            sb.append("\nNone. Sign one at a treaty table in the host's land: the owner picks the tier and terms, both sign.");
        } else {
            for (Treaty.Grant g : mine) {
                boolean host = g.host().equals(p.getUUID());
                sb.append("\n  ").append(host ? Claims.nameOf(g.guest()) + " in your land" : "You in " + Claims.nameOf(g.host()) + "'s land")
                        .append(": ").append(g.tier().title()).append(" (").append(g.tier().allows).append(")");
            }
            sb.append("\nEach is one-way. /treaty end <player> ends yours with them.");
        }
        String text = sb.toString();
        c.getSource().sendSuccess(() -> Component.literal(io.github.alexlacy.dominion.core.Pretty.report(text)), false);
        return 1;
    }
}
