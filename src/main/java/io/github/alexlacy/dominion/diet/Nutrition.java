package io.github.alexlacy.dominion.diet;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.core.Diet;
import io.github.alexlacy.dominion.worldgen.ActivePlan;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.CakeBlock;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Nutritional variety in Dominion worlds (rules in core.Diet). Every food eaten moves the player's six
 * group levels; the number of groups in their diet sets a tier, applied as extra max health (a permanent
 * attribute modifier, so it survives relogging) or, for a one-group diet, a little less saturation per meal.
 * Feedback: an action-bar line after each meal, a chat line when the tier changes, /diet for the detail,
 * and each food's groups in its tooltip (DietTooltip).
 */
public final class Nutrition {
    private Nutrition() {}

    static final Identifier HEALTH_ID = Identifier.fromNamespaceAndPath(Dominion.MODID, "diet_health");
    private static @Nullable DietData data;
    private static final Set<String> warnedUnknown = new HashSet<>();

    public static void register(IEventBus gameBus) {
        gameBus.addListener((ServerStartedEvent e) -> start(e.getServer()));
        gameBus.addListener((ServerStoppedEvent e) -> {
            data = null;
            warnedUnknown.clear();
        });
        gameBus.addListener(Nutrition::onFinish);
        gameBus.addListener(EventPriority.LOWEST, Nutrition::onCake);
        gameBus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) apply(p); });
        gameBus.addListener((PlayerEvent.PlayerRespawnEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) apply(p); });
        gameBus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) apply(p); });
        gameBus.addListener(Nutrition::onTick);
        gameBus.addListener(Nutrition::onCommands);
    }

    static void start(MinecraftServer server) {
        FoodGroups.reload(DominionConfig.DIET_OVERRIDES.get());
        data = ActivePlan.get() == null ? null : server.overworld().getDataStorage().computeIfAbsent(DietData.TYPE);
        if (data != null) Dominion.LOGGER.info("Dominion nutrition: {} ({} foods and {} tags in the table)",
                DominionConfig.NUTRITION.getAsBoolean() ? "on" : "off", FoodGroups.table().items().size(), FoodGroups.table().tags().size());
    }

    public static boolean active() {
        return data != null && DominionConfig.NUTRITION.getAsBoolean();
    }

    public static Diet.State state(ServerPlayer p) {
        return data == null ? Diet.State.fresh() : data.get(p.getUUID());
    }

    /** Forgets a player's diet (smoke test clean-up). */
    public static void reset(ServerPlayer p) {
        if (data != null) data.set(p.getUUID(), Diet.State.fresh());
        apply(p);
    }

    private static void onFinish(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !active()) return;
        ItemStack stack = event.getItem();
        var food = stack.get(DataComponents.FOOD);
        if (food == null) return;
        Set<Diet.Group> groups = FoodGroups.of(stack);
        if (groups == null) {
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            if (warnedUnknown.add(id)) Dominion.LOGGER.info("Nutrition: {} has no food group (add it with dietFoodOverrides); it doesn't count", id);
            return;
        }
        meal(p, groups, food.nutrition(), food.saturation());
    }

    /** Cake is eaten from the block: a slice is 2 hunger, grain and sweets. */
    private static void onCake(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer p) || !active()) return;
        var state = event.getLevel().getBlockState(event.getPos());
        if (!(state.getBlock() instanceof CakeBlock) || !p.canEat(false)) return;
        if (p.isSecondaryUseActive() && !(p.getMainHandItem().isEmpty() && p.getOffhandItem().isEmpty())) return;
        if (p.getMainHandItem().is(ItemTags.CANDLES)) return;
        Set<Diet.Group> groups = FoodGroups.table().items().getOrDefault("minecraft:cake", Set.of(Diet.Group.GRAIN, Diet.Group.SWEET));
        meal(p, groups, 2, 0.4f);
    }

    /**
     * Records a meal (after the game has fed the player): a bland diet takes back part of this meal's
     * saturation; then the levels move and the new tier is applied and reported. Public for the smoke test.
     */
    public static Diet.Tier meal(ServerPlayer p, Set<Diet.Group> groups, int nutrition, float saturation) {
        if (data == null) return Diet.Tier.UNSETTLED;
        Diet.State before = data.get(p.getUUID());
        Diet.Tier was = before.tier();
        if (was.saturationKept < 1) {
            var fd = p.getFoodData();
            fd.setSaturation(Math.max(0, fd.getSaturationLevel() - saturation * (float) (1 - was.saturationKept)));
        }
        Diet.State after = Diet.eat(before, groups, nutrition);
        data.set(p.getUUID(), after);
        Diet.Tier now = after.tier();
        if (now != was) {
            p.sendSystemMessage(Component.literal(tierChange(was, now, after)).withStyle(net.minecraft.ChatFormatting.AQUA));
            apply(p);
        }
        if (before.meals() == 0) {
            // The first meal: the action bar fades fast, so explain once in chat too.
            p.sendSystemMessage(Component.literal("Your diet counts here: eat from all six food groups (grain, vegetables, fruit, meat, fish, sweets)"
                    + " for up to 3 extra hearts, and avoid eating only one kind of food. Type /diet any time to see yours.").withStyle(net.minecraft.ChatFormatting.AQUA));
        }
        p.sendOverlayMessage(Component.literal("Diet: " + now.title + " - " + after.healthy().size() + " of 6 food groups"
                + (after.healthy().size() < 6 ? " (" + Diet.missing(after) + ")" : "")).withStyle(net.minecraft.ChatFormatting.AQUA));
        return now;
    }

    static String tierChange(Diet.Tier was, Diet.Tier now, Diet.State s) {
        String head = "Your diet is now " + now.title + " (" + s.healthy().size() + " of 6 food groups): " + now.effect() + ".";
        if (now == Diet.Tier.BLAND) return head + " Eat from other food groups to fix it: " + Diet.missing(s) + ". /diet shows what's what.";
        if (now == Diet.Tier.THRIVING) return head + " Keep eating from all six to stay there.";
        if (was == Diet.Tier.UNSETTLED) return head + " Eating from more of the six food groups gives up to 3 extra hearts; /diet shows yours.";
        return head + " " + Character.toUpperCase(Diet.missing(s).charAt(0)) + Diet.missing(s).substring(1) + ".";
    }

    /** Sets the extra-hearts modifier for the player's tier (removed when off), and keeps health within the new max. */
    public static void apply(ServerPlayer p) {
        var inst = p.getAttribute(Attributes.MAX_HEALTH);
        if (inst == null) return;
        int bonus = active() ? state(p).tier().bonusHealth : 0;
        var current = inst.getModifier(HEALTH_ID);
        if (bonus > 0) {
            if (current == null || current.amount() != bonus) {
                inst.addOrReplacePermanentModifier(new AttributeModifier(HEALTH_ID, bonus, AttributeModifier.Operation.ADD_VALUE));
            }
        } else if (current != null) {
            inst.removeModifier(HEALTH_ID);
        }
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    private static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 200 != 0) return;
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) apply(p);
    }

    private static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("diet").executes(Nutrition::show));
    }

    private static int show(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String text = describe(p);
        c.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    /**
     * The /diet text, coloured and kept short enough not to wrap in chat: a summary, the hearts ladder, then one
     * line per group with a bar. Groups you're missing say what to eat on the line under them.
     */
    public static String describe(ServerPlayer p) {
        if (!active()) return "Nutrition is off (nutrition in config/dominion-synced.toml) or this isn't a Dominion world.";
        Diet.State s = state(p);
        Diet.Tier t = s.tier();
        StringBuilder sb = new StringBuilder();
        if (t == Diet.Tier.UNSETTLED) {
            sb.append("\u00a76\u00a7lDiet\u00a7r\u00a76: settling in \u00a77(").append(s.meals()).append(" of ").append(Diet.SETTLE_MEALS).append(" meals before it counts)\n");
        } else {
            sb.append("\u00a76\u00a7lDiet\u00a7r\u00a76: ").append(t.title).append(" \u00a77(").append(s.healthy().size()).append(" of 6 groups)\n");
            sb.append("\u00a77").append(Character.toUpperCase(t.effect().charAt(0))).append(t.effect().substring(1)).append(".\n");
        }
        sb.append("\u00a78Groups in your diet: 4 = +1\u2764, 5 = +2\u2764, 6 = +3\u2764. 1 = meals fill less.\n");
        Set<Diet.Group> healthy = s.healthy();
        for (Diet.Group g : Diet.Group.values()) {
            int bars = (int) Math.round(Math.min(1, s.level(g) / (2 * Diet.HEALTHY)) * 10);
            boolean in = healthy.contains(g);
            sb.append(in ? "\u00a7a\u2714 " : "\u00a7c\u2716 ").append(in ? "\u00a7f" : "\u00a77").append(g.title).append(' ')
                    .append(in ? "\u00a7a" : "\u00a7e").append("\u25a0".repeat(bars)).append("\u00a78").append("\u25a1".repeat(10 - bars)).append('\n');
            if (!in) sb.append("\u00a78   eat: \u00a77").append(g.examples).append('\n');
        }
        sb.append("\u00a78A group stays in your diet for about 10 meals.");
        return sb.toString();
    }
}
