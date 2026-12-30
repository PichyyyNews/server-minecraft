package yesman.epicfight.server.commands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.server.level.ServerPlayer;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.server.SPClearSkills;
import yesman.epicfight.network.server.SPSkinToneSync;
import yesman.epicfight.world.activeskill.ActiveSkillEvents;
import yesman.epicfight.world.activeskill.PlayerActiveSkillData;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.character.PlayerCharacterData;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;
import yesman.epicfight.world.skilltree.SkillTreeEvents;

import java.util.Collection;
import java.util.List;

/**
 * Admin / Testing commands for MMO RPG character progression:
 * - /mmo wipe [targets]                                   : Full brand-new character reset (level, passive, skills, appearance, inventory, vitals)
 * - /mmo reset all [targets]                              : Same as /mmo wipe
 * - /mmo reset progress [targets]                         : Reset level, passive tree, active skills, points & vitals (keeps inventory & appearance)
 * - /mmo reset level [targets]                            : Reset XP level to 0 & resync tracked levels
 * - /mmo reset passive [targets]                          : Refund & clear all allocated Passive Tree nodes
 * - /mmo reset skills [targets]                           : Refund & clear all Active Skills & hotbar slots
 * - /mmo reset points [targets]                           : Clear Passive + Active trees and reset points to 0 / 1 (starter)
 * - /mmo reset appearance [targets]                       : Reset character appearance & reopen Character Creation screen
 * - /mmo reset cooldowns [targets]                        : Clear all skill cooldowns, refill charges, Mana, Stamina & HP
 * - /mmo level <set|add> <amount> [targets]               : Set or add XP level with full Passive/Active point + HP scaling sync
 * - /mmo points <passive|skill|all> <set|add> <amount> [targets] : Set or add Passive / Active Skill points directly
 */
public final class MmoAdminCommand {
    private MmoAdminCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("mmo")
                .requires(src -> src.hasPermission(2));

        // /mmo wipe [targets]
        root.then(Commands.literal("wipe")
                .executes(ctx -> wipeFull(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                .then(Commands.argument("targets", EntityArgument.players())
                        .executes(ctx -> wipeFull(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"))))
        );

        // /mmo reset ...
        LiteralArgumentBuilder<CommandSourceStack> reset = Commands.literal("reset")
                .then(Commands.literal("all")
                        .executes(ctx -> wipeFull(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> wipeFull(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets")))))
                .then(Commands.literal("progress")
                        .executes(ctx -> resetProgress(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> resetProgress(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets")))))
                .then(Commands.literal("level")
                        .executes(ctx -> resetLevel(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> resetLevel(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets")))))
                .then(Commands.literal("passive")
                        .executes(ctx -> resetPassive(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> resetPassive(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets")))))
                .then(Commands.literal("skills")
                        .executes(ctx -> resetActiveSkills(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> resetActiveSkills(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets")))))
                .then(Commands.literal("points")
                        .executes(ctx -> resetPoints(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> resetPoints(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets")))))
                .then(Commands.literal("appearance")
                        .executes(ctx -> resetAppearance(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> resetAppearance(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets")))))
                .then(Commands.literal("cooldowns")
                        .executes(ctx -> resetCooldowns(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> resetCooldowns(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets")))));
        root.then(reset);

        // /mmo level <set|add> <amount> [targets]
        root.then(Commands.literal("level")
                .then(Commands.literal("set")
                        .then(Commands.argument("amount", IntegerArgumentType.integer(0, 1000))
                                .executes(ctx -> setLevel(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException()), IntegerArgumentType.getInteger(ctx, "amount")))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> setLevel(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"), IntegerArgumentType.getInteger(ctx, "amount"))))))
                .then(Commands.literal("add")
                        .then(Commands.argument("amount", IntegerArgumentType.integer(-1000, 1000))
                                .executes(ctx -> addLevel(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException()), IntegerArgumentType.getInteger(ctx, "amount")))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> addLevel(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"), IntegerArgumentType.getInteger(ctx, "amount")))))));

        // /mmo points <passive|skill|all> <set|add> <amount> [targets]
        root.then(Commands.literal("points")
                .then(buildPointsBranch("passive"))
                .then(buildPointsBranch("skill"))
                .then(buildPointsBranch("all")));

        // /mmo scroll [amount]
        root.then(Commands.literal("scroll")
                .executes(ctx -> giveScroll(ctx.getSource(), ctx.getSource().getPlayerOrException(), 10))
                .then(Commands.argument("amount", IntegerArgumentType.integer(1, 64))
                        .executes(ctx -> giveScroll(ctx.getSource(), ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "amount")))));

        // /mmo identify (identifies item in caller's main hand)
        root.then(Commands.literal("identify")
                .executes(ctx -> identifyHeld(ctx.getSource(), ctx.getSource().getPlayerOrException())));

        // /mmo mining [stop|targets] (looping preview test for exported-model.glb Mining animation)
        root.then(Commands.literal("mining")
                .executes(ctx -> playMiningAnim(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                .then(Commands.literal("stop")
                        .executes(ctx -> stopMiningAnim(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> stopMiningAnim(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets")))))
                .then(Commands.argument("targets", EntityArgument.players())
                        .executes(ctx -> playMiningAnim(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets")))));

        // /mmo give <player> <item> [identified|unidentified] [common|uncommon|rare|epic]
        root.then(Commands.literal("give")
                .then(Commands.argument("target", EntityArgument.player())
                        .then(Commands.argument("item", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((ctx, b) -> {
                                    for (var key : net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet()) {
                                        if (key.getNamespace().equals(yesman.epicfight.main.EpicFightMod.MODID)) {
                                            b.suggest(key.getPath());
                                        }
                                    }
                                    return b.buildFuture();
                                })
                                .executes(ctx -> giveMmoItem(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"),
                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "item"), true, null))
                                .then(Commands.argument("state", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .suggests((ctx, b) -> { b.suggest("identified"); b.suggest("unidentified"); return b.buildFuture(); })
                                        .executes(ctx -> giveMmoItem(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"),
                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "item"),
                                                !"unidentified".equalsIgnoreCase(com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "state")),
                                                null))
                                        .then(Commands.argument("rarity", com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .suggests((ctx, b) -> { b.suggest("common"); b.suggest("uncommon"); b.suggest("rare"); b.suggest("epic"); return b.buildFuture(); })
                                                .executes(ctx -> giveMmoItem(ctx.getSource(), EntityArgument.getPlayer(ctx, "target"),
                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "item"),
                                                        !"unidentified".equalsIgnoreCase(com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "state")),
                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "rarity"))))))));

        dispatcher.register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildPointsBranch(String kind) {
        return Commands.literal(kind)
                .then(Commands.literal("set")
                        .then(Commands.argument("amount", IntegerArgumentType.integer(0, 10000))
                                .executes(ctx -> modifyPoints(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException()), kind, false, IntegerArgumentType.getInteger(ctx, "amount")))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> modifyPoints(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"), kind, false, IntegerArgumentType.getInteger(ctx, "amount"))))))
                .then(Commands.literal("add")
                        .then(Commands.argument("amount", IntegerArgumentType.integer(-10000, 10000))
                                .executes(ctx -> modifyPoints(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException()), kind, true, IntegerArgumentType.getInteger(ctx, "amount")))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> modifyPoints(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"), kind, true, IntegerArgumentType.getInteger(ctx, "amount"))))));
    }

    private static int wipeFull(CommandSourceStack src, Collection<ServerPlayer> targets) {
        for (ServerPlayer sp : targets) {
            // 1. Reset Level & XP to 0
            applyRawExperienceLevel(sp, 0);

            // 2. Hard-reset Passive Tree (0 pts, start node only, tracked level 0)
            PlayerSkillTreeData.hardReset(sp);

            // 3. Hard-reset Active Skills (1 starter pt, no skills/slots, full base mana, tracked level 0)
            ActiveSkillEvents.clearPlayerRuntime(sp);
            PlayerActiveSkillData.hardReset(sp);

            // 4. Clear native EpicFight learned/equipped skills
            clearNativeEpicFightSkills(sp);

            // 5. Clear full Inventory (backpack, hotbar, armor, offhand, accessories)
            sp.getInventory().clearContent();
            yesman.epicfight.world.inventory.PlayerAccessoryData.clear(sp);
            sp.getInventory().selected = 0;
            sp.inventoryMenu.broadcastChanges();
            if (sp.containerMenu != sp.inventoryMenu) {
                sp.containerMenu.broadcastChanges();
            }

            // 6. Reset Vitals, Status Effects & Stamina
            restoreVitals(sp);

            // 7. Reset Appearance & broadcast (triggers Character Creation screen on client)
            PlayerCharacterData.reset(sp);
            broadcastAppearance(sp);

            // 8. Sync all RPG data
            SkillTreeEvents.sync(sp);
            ActiveSkillEvents.sync(sp);
        }
        sendFeedback(src, targets, "Wiped character completely (fresh start: Lv.0, Passive/Skills/Points/Inventory/Appearance reset)");
        return targets.size();
    }

    private static int resetProgress(CommandSourceStack src, Collection<ServerPlayer> targets) {
        for (ServerPlayer sp : targets) {
            applyRawExperienceLevel(sp, 0);
            PlayerSkillTreeData.hardReset(sp);
            ActiveSkillEvents.clearPlayerRuntime(sp);
            PlayerActiveSkillData.hardReset(sp);
            clearNativeEpicFightSkills(sp);
            restoreVitals(sp);
            SkillTreeEvents.sync(sp);
            ActiveSkillEvents.sync(sp);
        }
        sendFeedback(src, targets, "Reset MMO progress (Lv.0, Passive=0 pts, Active Skills=1 starter pt; kept inventory & appearance)");
        return targets.size();
    }

    private static int resetLevel(CommandSourceStack src, Collection<ServerPlayer> targets) {
        for (ServerPlayer sp : targets) {
            applyRawExperienceLevel(sp, 0);
            PlayerSkillTreeData.setLastTrackedLevel(sp, 0);
            PlayerActiveSkillData.setLastTrackedLevel(sp, 0);
            PlayerSkillTreeData.applyAttributes(sp, 0);
            SkillTreeEvents.sync(sp);
            ActiveSkillEvents.sync(sp);
        }
        sendFeedback(src, targets, "Reset XP Level to 0 and resynced tracked level counters");
        return targets.size();
    }

    private static int resetPassive(CommandSourceStack src, Collection<ServerPlayer> targets) {
        for (ServerPlayer sp : targets) {
            PlayerSkillTreeData.reset(sp);
            SkillTreeEvents.sync(sp);
            ActiveSkillEvents.sync(sp);
        }
        sendFeedback(src, targets, "Reset Passive Skill Tree and refunded all Passive Points");
        return targets.size();
    }

    private static int resetActiveSkills(CommandSourceStack src, Collection<ServerPlayer> targets) {
        for (ServerPlayer sp : targets) {
            ActiveSkillEvents.clearPlayerRuntime(sp);
            PlayerActiveSkillData.resetAllSkills(sp);
            ActiveSkillEvents.sync(sp);
        }
        sendFeedback(src, targets, "Reset all Active Skills & hotbar slots and refunded all Skill Points");
        return targets.size();
    }

    private static int resetPoints(CommandSourceStack src, Collection<ServerPlayer> targets) {
        for (ServerPlayer sp : targets) {
            int curLvl = Math.max(0, sp.experienceLevel);
            PlayerSkillTreeData.hardReset(sp);
            PlayerSkillTreeData.setLastTrackedLevel(sp, curLvl);
            PlayerSkillTreeData.applyAttributes(sp, curLvl);

            ActiveSkillEvents.clearPlayerRuntime(sp);
            PlayerActiveSkillData.hardReset(sp);
            PlayerActiveSkillData.setLastTrackedLevel(sp, curLvl);

            SkillTreeEvents.sync(sp);
            ActiveSkillEvents.sync(sp);
        }
        sendFeedback(src, targets, "Cleared Passive & Active trees and reset points to Passive=0, Skill=1 (starter)");
        return targets.size();
    }

    private static int resetAppearance(CommandSourceStack src, Collection<ServerPlayer> targets) {
        for (ServerPlayer sp : targets) {
            PlayerCharacterData.reset(sp);
            broadcastAppearance(sp);
        }
        sendFeedback(src, targets, "Reset character appearance (Character Creation screen will open)");
        return targets.size();
    }

    private static int resetCooldowns(CommandSourceStack src, Collection<ServerPlayer> targets) {
        for (ServerPlayer sp : targets) {
            ActiveSkillEvents.clearPlayerRuntime(sp);
            restoreVitals(sp);
            ActiveSkillEvents.sync(sp);
        }
        sendFeedback(src, targets, "Cleared all skill cooldowns and restored Mana, Stamina & HP");
        return targets.size();
    }

    private static int setLevel(CommandSourceStack src, Collection<ServerPlayer> targets, int targetLevel) {
        int clamped = Math.max(0, targetLevel);
        for (ServerPlayer sp : targets) {
            applyRawExperienceLevel(sp, clamped);
            PlayerSkillTreeData.setLastTrackedLevel(sp, clamped);
            PlayerActiveSkillData.setLastTrackedLevel(sp, clamped);

            int spentPassive = PlayerSkillTreeData.getSpentPoints(PlayerSkillTreeData.getAllocatedNodes(sp));
            int spentActive = PlayerActiveSkillData.getSpentPoints(sp);
            PlayerSkillTreeData.setSkillPoints(sp, Math.max(0, clamped - spentPassive));
            PlayerActiveSkillData.setPoints(sp, Math.max(0, (1 + clamped) - spentActive));

            PlayerSkillTreeData.applyAttributes(sp, clamped);
            sp.setHealth(sp.getMaxHealth());
            SkillTreeEvents.sync(sp);
            ActiveSkillEvents.sync(sp);
        }
        sendFeedback(src, targets, "Set MMO Level to " + clamped + " (synced Passive/Active points & Level HP)");
        return targets.size();
    }

    private static int addLevel(CommandSourceStack src, Collection<ServerPlayer> targets, int delta) {
        for (ServerPlayer sp : targets) {
            int newLevel = Math.max(0, sp.experienceLevel + delta);
            int actualDelta = newLevel - sp.experienceLevel;
            applyRawExperienceLevel(sp, newLevel);
            PlayerSkillTreeData.setLastTrackedLevel(sp, newLevel);
            PlayerActiveSkillData.setLastTrackedLevel(sp, newLevel);

            if (actualDelta != 0) {
                PlayerSkillTreeData.addSkillPoints(sp, actualDelta);
                PlayerActiveSkillData.addPoints(sp, actualDelta);
            }
            PlayerSkillTreeData.applyAttributes(sp, newLevel);
            SkillTreeEvents.sync(sp);
            ActiveSkillEvents.sync(sp);
        }
        String sign = delta >= 0 ? "+" : "";
        sendFeedback(src, targets, "Adjusted MMO Level by " + sign + delta + " (synced Passive/Active points & Level HP)");
        return targets.size();
    }

    private static int modifyPoints(CommandSourceStack src, Collection<ServerPlayer> targets, String kind, boolean isAdd, int amount) {
        for (ServerPlayer sp : targets) {
            if ("passive".equals(kind) || "all".equals(kind)) {
                if (isAdd) PlayerSkillTreeData.addSkillPoints(sp, amount);
                else PlayerSkillTreeData.setSkillPoints(sp, amount);
            }
            if ("skill".equals(kind) || "all".equals(kind)) {
                if (isAdd) PlayerActiveSkillData.addPoints(sp, amount);
                else PlayerActiveSkillData.setPoints(sp, amount);
            }
            SkillTreeEvents.sync(sp);
            ActiveSkillEvents.sync(sp);
        }
        String op = isAdd ? ((amount >= 0 ? "Added +" : "Adjusted ") + amount) : ("Set to " + amount);
        sendFeedback(src, targets, op + " " + kind + " points");
        return targets.size();
    }

    private static void applyRawExperienceLevel(ServerPlayer sp, int level) {
        sp.experienceLevel = Math.max(0, level);
        sp.experienceProgress = 0.0F;
        sp.totalExperience = 0;
        sp.connection.send(new ClientboundSetExperiencePacket(0.0F, 0, sp.experienceLevel));
    }

    private static void clearNativeEpicFightSkills(ServerPlayer sp) {
        EpicFightCapabilities.getUnparameterizedEntityPatch(sp, ServerPlayerPatch.class).ifPresent(patch -> {
            patch.getPlayerSkills().clearContainersAndLearnedSkills(true);
            SPClearSkills clearPacket = new SPClearSkills(sp.getId());
            EpicFightNetworkManager.sendToPlayer(clearPacket, sp);
            EpicFightNetworkManager.sendToAllPlayerTrackingThisEntity(clearPacket, sp);
        });
    }

    private static void restoreVitals(ServerPlayer sp) {
        sp.removeAllEffects();
        sp.clearFire();
        sp.getFoodData().setFoodLevel(20);
        sp.getFoodData().setSaturation(5.0F);
        sp.setHealth(sp.getMaxHealth());
        PlayerActiveSkillData.setMana(sp, PlayerActiveSkillData.getMaxMana(sp));
        EpicFightCapabilities.getUnparameterizedEntityPatch(sp, ServerPlayerPatch.class).ifPresent(patch -> {
            patch.setStamina(patch.getMaxStamina());
        });
    }

    private static void broadcastAppearance(ServerPlayer sp) {
        EpicFightNetworkManager.sendToAllPlayerTrackingThisEntityWithSelf(
                new SPSkinToneSync(
                        sp.getUUID(),
                        PlayerCharacterData.getSkinTone(sp).getId(),
                        PlayerCharacterData.getFaceStyle(sp).getId(),
                        PlayerCharacterData.getEyeColor(sp).getId(),
                        PlayerCharacterData.getHairStyle(sp).getId(),
                        PlayerCharacterData.getHairColor(sp).getId(),
                        PlayerCharacterData.getFacialHairStyle(sp).getId(),
                        PlayerCharacterData.getHeight(sp).getId(),
                        PlayerCharacterData.getShirtColor(sp).getId(),
                        PlayerCharacterData.getPantsColor(sp).getId(),
                        PlayerCharacterData.getShoesColor(sp).getId(),
                        PlayerCharacterData.isCustomized(sp),
                        PlayerCharacterData.isHideHelmet(sp)
                ),
                sp
        );
    }

    private static int giveScroll(CommandSourceStack src, ServerPlayer sp, int amount) {
        net.minecraft.world.item.ItemStack st = new net.minecraft.world.item.ItemStack(yesman.epicfight.registry.entries.EpicFightItems.IDENTIFY_SCROLL.get(), amount);
        if (!sp.getInventory().add(st)) {
            sp.drop(st, false);
        }
        sendFeedback(src, List.of(sp), "Gave " + amount + "x Identify Scroll");
        return 1;
    }

    private static int identifyHeld(CommandSourceStack src, ServerPlayer sp) {
        net.minecraft.world.item.ItemStack held = sp.getMainHandItem();
        if (held.isEmpty() || !yesman.epicfight.world.gear.MmoGearData.isEquippableGear(held)) {
            src.sendFailure(Component.literal("[MMO] Hold an equippable gear item in main hand."));
            return 0;
        }
        if (yesman.epicfight.world.gear.MmoGearData.isIdentified(held)) {
            src.sendFailure(Component.literal("[MMO] Held item is already identified."));
            return 0;
        }
        yesman.epicfight.world.gear.MmoGearData.identify(held, sp);
        sp.inventoryMenu.broadcastChanges();
        sendFeedback(src, List.of(sp), "Identified " + held.getHoverName().getString());
        return 1;
    }

    private static int giveMmoItem(CommandSourceStack src, ServerPlayer target, String itemStr, boolean identified, String rarityStr) {
        net.minecraft.resources.ResourceLocation id = itemStr.contains(":")
                ? net.minecraft.resources.ResourceLocation.tryParse(itemStr)
                : yesman.epicfight.main.EpicFightMod.identifier(itemStr);
        if (id == null || !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)) {
            src.sendFailure(Component.literal("[MMO] Unknown item: " + itemStr));
            return 0;
        }
        net.minecraft.world.item.Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(item);
        if (yesman.epicfight.world.gear.MmoGearData.isEquippableGear(stack)) {
            yesman.epicfight.world.gear.MmoGearData.GearRarity rarity = yesman.epicfight.world.gear.MmoGearData.GearRarity.parse(
                    rarityStr, yesman.epicfight.world.gear.MmoGearData.GearRarity.fromItemRarity(stack.getRarity()));
            if (identified) {
                yesman.epicfight.world.gear.MmoGearData.identifyWith(stack, src.getTextName(), rarity, target.getRandom());
            } else {
                yesman.epicfight.world.gear.MmoGearData.setUnidentifiedRarity(stack, rarity);
            }
        }
        if (!target.getInventory().add(stack)) {
            target.drop(stack, false);
        }
        sendFeedback(src, List.of(target), "Gave " + itemStr + (identified ? " [IDENTIFIED]" : " [UNIDENTIFIED]"));
        return 1;
    }

    private static int playMiningAnim(CommandSourceStack src, Collection<ServerPlayer> targets) {
        int played = 0;
        for (ServerPlayer sp : targets) {
            ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(sp, ServerPlayerPatch.class);
            if (patch != null) {
                patch.playAnimationSynchronized(yesman.epicfight.gameasset.Animations.MMO_MINING, 0.05F);
                played++;
            }
        }
        if (played == 0) {
            src.sendFailure(Component.literal("[MMO] Could not play mining animation (no ServerPlayerPatch)."));
            return 0;
        }
        sendFeedback(src, targets, "Playing looping mining animation (use '/mmo mining stop' to stop)");
        return played;
    }

    private static int stopMiningAnim(CommandSourceStack src, Collection<ServerPlayer> targets) {
        int stopped = 0;
        for (ServerPlayer sp : targets) {
            ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(sp, ServerPlayerPatch.class);
            if (patch != null) {
                patch.playAnimationSynchronized(yesman.epicfight.gameasset.Animations.BIPED_IDLE, 0.12F);
                stopped++;
            }
        }
        sendFeedback(src, targets, "Stopped mining animation");
        return stopped;
    }

    private static void sendFeedback(CommandSourceStack src, Collection<ServerPlayer> targets, String message) {
        String who = targets.size() == 1
                ? targets.iterator().next().getName().getString()
                : (targets.size() + " players");
        src.sendSuccess(
                () -> Component.literal("[MMO] ").withStyle(ChatFormatting.GOLD)
                        .append(Component.literal(message + " (" + who + ")").withStyle(ChatFormatting.GREEN)),
                true
        );
    }
}
