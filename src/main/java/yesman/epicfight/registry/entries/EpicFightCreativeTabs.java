package yesman.epicfight.registry.entries;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import yesman.epicfight.main.EpicFightMod;

public final class EpicFightCreativeTabs {
	private EpicFightCreativeTabs() {}
	
	public static final DeferredRegister<CreativeModeTab> REGISTRY = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, EpicFightMod.MODID);

	public static final DeferredHolder<CreativeModeTab, CreativeModeTab> ITEMS = REGISTRY.register("items", () ->
		CreativeModeTab.builder()
			.title(Component.translatable("itemGroup.epicfight.items"))
			.icon(() -> new ItemStack(EpicFightItems.SKILLBOOK.get()))
			.withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
			.backgroundTexture(EpicFightMod.identifier("textures/gui/container/epicfight_creative_tab.png"))
			.hideTitle()
			.displayItems((params, output) -> {
				EpicFightItems.REGISTRY.getEntries().forEach(item -> {
					// FIXME: bad implement, maybe based protocol better yet.
					// ignore UCHIGATANA_SHEATH
					if (item == EpicFightItems.UCHIGATANA_SHEATH
							|| item == EpicFightItems.SKILLBOOK
							|| item == EpicFightItems.APPEARANCE_TICKET
							|| item == EpicFightItems.PASSIVE_RESET_SCROLL
							|| item == EpicFightItems.SKILL_RESET_SCROLL
							|| item == EpicFightItems.COPPER_SIGNET_RING
							|| item == EpicFightItems.SILVER_ARCANE_RING
							|| item == EpicFightItems.TRAVELER_AMULET
							|| item == EpicFightItems.IRON_WARD_BRACELET
							|| item == EpicFightItems.TRAINING_DUMMY
							|| item == EpicFightItems.ORE_ROCK_SMALL
							|| item == EpicFightItems.ORE_ROCK_LARGE
							|| item == EpicFightItems.ORE_ROCK_HUGE
							|| item == EpicFightItems.MMO_SPAWNER
							|| item == EpicFightItems.ZONE_WAND
							|| item == EpicFightItems.ROTTING_SHAMBLER_SPAWN_EGG
							|| item == EpicFightItems.FERAL_GHOUL_SPAWN_EGG
							|| item == EpicFightItems.WRETCHED_CRAWLER_SPAWN_EGG
							|| item == EpicFightItems.HYTALE_SKELETON_SPAWN_EGG
							|| item == EpicFightItems.HYTALE_SKELETON_ZOMBIE_SPAWN_EGG
							|| item == EpicFightItems.ORBIS_SKELETON_SPAWN_EGG
							|| item == EpicFightItems.SKELETON_FIGHTER_SPAWN_EGG
							|| item == EpicFightItems.SKELETON_GREATSWORD_SPAWN_EGG
							|| item == EpicFightItems.SKELETON_SHIELD_SPAWN_EGG
							|| item == EpicFightItems.SKELETON_ARCHER_SPAWN_EGG
							|| item == EpicFightItems.SKELETON_MAGE_SPAWN_EGG
							|| item == EpicFightItems.STARTER_SWORD
							|| item == EpicFightItems.STARTER_GREATSWORD
							|| item == EpicFightItems.STARTER_SPEAR
							|| item == EpicFightItems.STARTER_TACHI
							|| item == EpicFightItems.STARTER_LONGSWORD
							|| item == EpicFightItems.STARTER_DAGGER
							|| item == EpicFightItems.STARTER_GLOVE
							|| item == EpicFightItems.STARTER_STAFF
							|| item == EpicFightItems.STARTER_GRIMOIRE
							|| item == EpicFightItems.STARTER_BOW
							|| item == EpicFightItems.STARTER_ROUND_SHIELD
							|| item == EpicFightItems.STARTER_TOWER_SHIELD
							|| item == EpicFightItems.RAIDER_HELMET
							|| item == EpicFightItems.RAIDER_CHESTPLATE
							|| item == EpicFightItems.RAIDER_LEGGINGS
							|| item == EpicFightItems.RAIDER_BOOTS
							|| item == EpicFightItems.BULWARK_HELMET
							|| item == EpicFightItems.BULWARK_CHESTPLATE
							|| item == EpicFightItems.BULWARK_LEGGINGS
							|| item == EpicFightItems.BULWARK_BOOTS
							|| item == EpicFightItems.ARCANE_HELMET
							|| item == EpicFightItems.ARCANE_CHESTPLATE
							|| item == EpicFightItems.ARCANE_LEGGINGS
							|| item == EpicFightItems.ARCANE_BOOTS
							|| item.getId().getPath().startsWith("t2_")
							|| item.getId().getPath().startsWith("t3_")
							|| item == EpicFightItems.MORTIS_BOW) {
						return;
					}
					
					output.accept(item.get());
				});
			})
			.build()
		);

	public static final DeferredHolder<CreativeModeTab, CreativeModeTab> UTIL_ITEMS = REGISTRY.register("util_items", () ->
		CreativeModeTab.builder()
			.title(Component.translatable("itemGroup.epicfight.util_items"))
			.icon(() -> new ItemStack(EpicFightItems.APPEARANCE_TICKET.get()))
			.withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
			.displayItems((params, output) -> {
				output.accept(EpicFightItems.APPEARANCE_TICKET.get());
				output.accept(EpicFightItems.PASSIVE_RESET_SCROLL.get());
				output.accept(EpicFightItems.SKILL_RESET_SCROLL.get());
				output.accept(EpicFightItems.IDENTIFY_SCROLL.get());
				output.accept(EpicFightItems.COPPER_SIGNET_RING.get());
				output.accept(EpicFightItems.SILVER_ARCANE_RING.get());
				output.accept(EpicFightItems.TRAVELER_AMULET.get());
				output.accept(EpicFightItems.IRON_WARD_BRACELET.get());
				output.accept(EpicFightItems.ROTTING_SHAMBLER_SPAWN_EGG.get());
				output.accept(EpicFightItems.FERAL_GHOUL_SPAWN_EGG.get());
				output.accept(EpicFightItems.WRETCHED_CRAWLER_SPAWN_EGG.get());
				output.accept(EpicFightItems.HYTALE_SKELETON_SPAWN_EGG.get());
				output.accept(EpicFightItems.HYTALE_SKELETON_ZOMBIE_SPAWN_EGG.get());
				output.accept(EpicFightItems.ORBIS_SKELETON_SPAWN_EGG.get());
				output.accept(EpicFightItems.SKELETON_FIGHTER_SPAWN_EGG.get());
				output.accept(EpicFightItems.SKELETON_GREATSWORD_SPAWN_EGG.get());
				output.accept(EpicFightItems.SKELETON_SHIELD_SPAWN_EGG.get());
				output.accept(EpicFightItems.SKELETON_ARCHER_SPAWN_EGG.get());
				output.accept(EpicFightItems.SKELETON_MAGE_SPAWN_EGG.get());
				output.accept(EpicFightItems.HEALTH_POTION_1.get());
				output.accept(EpicFightItems.HEALTH_POTION_2.get());
				output.accept(EpicFightItems.HEALTH_POTION_3.get());
				output.accept(EpicFightItems.HEALTH_POTION_4.get());
				output.accept(EpicFightItems.HEALTH_POTION_5.get());
				output.accept(EpicFightItems.MANA_POTION_1.get());
				output.accept(EpicFightItems.MANA_POTION_2.get());
				output.accept(EpicFightItems.MANA_POTION_3.get());
				output.accept(EpicFightItems.MANA_POTION_4.get());
				output.accept(EpicFightItems.MANA_POTION_5.get());
				output.accept(EpicFightItems.EMPTY_HEALTH_BOTTLE_1.get());
				output.accept(EpicFightItems.EMPTY_HEALTH_BOTTLE_2.get());
				output.accept(EpicFightItems.EMPTY_HEALTH_BOTTLE_3.get());
				output.accept(EpicFightItems.EMPTY_HEALTH_BOTTLE_4.get());
				output.accept(EpicFightItems.EMPTY_HEALTH_BOTTLE_5.get());
				output.accept(EpicFightItems.EMPTY_MANA_BOTTLE_1.get());
				output.accept(EpicFightItems.EMPTY_MANA_BOTTLE_2.get());
				output.accept(EpicFightItems.EMPTY_MANA_BOTTLE_3.get());
				output.accept(EpicFightItems.EMPTY_MANA_BOTTLE_4.get());
				output.accept(EpicFightItems.EMPTY_MANA_BOTTLE_5.get());
			})
			.build()
		);

	public static final DeferredHolder<CreativeModeTab, CreativeModeTab> BLOCKS = REGISTRY.register("blocks", () ->
		CreativeModeTab.builder()
			.title(Component.translatable("itemGroup.epicfight.blocks"))
			.icon(() -> new ItemStack(EpicFightItems.TRAINING_DUMMY.get()))
			.withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
			.displayItems((params, output) -> {
				output.accept(EpicFightItems.TRAINING_DUMMY.get());
				output.accept(EpicFightItems.ORE_ROCK_SMALL.get());
				output.accept(EpicFightItems.ORE_ROCK_LARGE.get());
				output.accept(EpicFightItems.ORE_ROCK_HUGE.get());
				output.accept(EpicFightItems.MMO_SPAWNER.get());
				output.accept(EpicFightItems.ZONE_WAND.get());
			})
			.build()
		);

	public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MMO_WEAPONS = REGISTRY.register("mmo_weapons", () ->
		CreativeModeTab.builder()
			.title(Component.translatable("itemGroup.epicfight.mmo_weapons"))
			.icon(() -> new ItemStack(EpicFightItems.STARTER_STAFF.get()))
			.withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
			.displayItems((params, output) -> {
				output.accept(EpicFightItems.STARTER_SWORD.get());
				output.accept(EpicFightItems.STARTER_GREATSWORD.get());
				output.accept(EpicFightItems.STARTER_SPEAR.get());
				output.accept(EpicFightItems.STARTER_TACHI.get());
				output.accept(EpicFightItems.STARTER_LONGSWORD.get());
				output.accept(EpicFightItems.STARTER_DAGGER.get());
				output.accept(EpicFightItems.STARTER_GLOVE.get());
				output.accept(EpicFightItems.STARTER_STAFF.get());
				output.accept(EpicFightItems.STARTER_GRIMOIRE.get());
				output.accept(EpicFightItems.STARTER_BOW.get());
				output.accept(EpicFightItems.STARTER_ROUND_SHIELD.get());
				output.accept(EpicFightItems.STARTER_TOWER_SHIELD.get());
				output.accept(EpicFightItems.T2_SWORD.get());
				output.accept(EpicFightItems.T2_GREATSWORD.get());
				output.accept(EpicFightItems.T2_SPEAR.get());
				output.accept(EpicFightItems.T2_TACHI.get());
				output.accept(EpicFightItems.T2_LONGSWORD.get());
				output.accept(EpicFightItems.T2_DAGGER.get());
				output.accept(EpicFightItems.T2_GLOVE.get());
				output.accept(EpicFightItems.T2_STAFF.get());
				output.accept(EpicFightItems.T2_GRIMOIRE.get());
				output.accept(EpicFightItems.T2_BOW.get());
				output.accept(EpicFightItems.T2_ROUND_SHIELD.get());
				output.accept(EpicFightItems.T2_TOWER_SHIELD.get());
				output.accept(EpicFightItems.T3_SWORD.get());
				output.accept(EpicFightItems.T3_GREATSWORD.get());
				output.accept(EpicFightItems.T3_SPEAR.get());
				output.accept(EpicFightItems.T3_TACHI.get());
				output.accept(EpicFightItems.T3_LONGSWORD.get());
				output.accept(EpicFightItems.T3_DAGGER.get());
				output.accept(EpicFightItems.T3_GLOVE.get());
				output.accept(EpicFightItems.T3_STAFF.get());
				output.accept(EpicFightItems.T3_GRIMOIRE.get());
				output.accept(EpicFightItems.T3_BOW.get());
				output.accept(EpicFightItems.T3_ROUND_SHIELD.get());
				output.accept(EpicFightItems.T3_TOWER_SHIELD.get());
				output.accept(EpicFightItems.MORTIS_BOW.get());
			})
			.build()
		);

	public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MMO_ARMOR = REGISTRY.register("mmo_armor", () ->
		CreativeModeTab.builder()
			.title(Component.translatable("itemGroup.epicfight.mmo_armor"))
			.icon(() -> new ItemStack(EpicFightItems.BULWARK_CHESTPLATE.get()))
			.withTabsBefore(CreativeModeTabs.SPAWN_EGGS)
			.displayItems((params, output) -> {
				output.accept(EpicFightItems.RAIDER_HELMET.get());
				output.accept(EpicFightItems.RAIDER_CHESTPLATE.get());
				output.accept(EpicFightItems.RAIDER_LEGGINGS.get());
				output.accept(EpicFightItems.RAIDER_BOOTS.get());
				output.accept(EpicFightItems.BULWARK_HELMET.get());
				output.accept(EpicFightItems.BULWARK_CHESTPLATE.get());
				output.accept(EpicFightItems.BULWARK_LEGGINGS.get());
				output.accept(EpicFightItems.BULWARK_BOOTS.get());
				output.accept(EpicFightItems.ARCANE_HELMET.get());
				output.accept(EpicFightItems.ARCANE_CHESTPLATE.get());
				output.accept(EpicFightItems.ARCANE_LEGGINGS.get());
				output.accept(EpicFightItems.ARCANE_BOOTS.get());
				output.accept(EpicFightItems.T2_RAIDER_HELMET.get());
				output.accept(EpicFightItems.T2_RAIDER_CHESTPLATE.get());
				output.accept(EpicFightItems.T2_RAIDER_LEGGINGS.get());
				output.accept(EpicFightItems.T2_RAIDER_BOOTS.get());
				output.accept(EpicFightItems.T2_BULWARK_HELMET.get());
				output.accept(EpicFightItems.T2_BULWARK_CHESTPLATE.get());
				output.accept(EpicFightItems.T2_BULWARK_LEGGINGS.get());
				output.accept(EpicFightItems.T2_BULWARK_BOOTS.get());
				output.accept(EpicFightItems.T2_ARCANE_HELMET.get());
				output.accept(EpicFightItems.T2_ARCANE_CHESTPLATE.get());
				output.accept(EpicFightItems.T2_ARCANE_LEGGINGS.get());
				output.accept(EpicFightItems.T2_ARCANE_BOOTS.get());
				output.accept(EpicFightItems.T3_RAIDER_HELMET.get());
				output.accept(EpicFightItems.T3_RAIDER_CHESTPLATE.get());
				output.accept(EpicFightItems.T3_RAIDER_LEGGINGS.get());
				output.accept(EpicFightItems.T3_RAIDER_BOOTS.get());
				output.accept(EpicFightItems.T3_BULWARK_HELMET.get());
				output.accept(EpicFightItems.T3_BULWARK_CHESTPLATE.get());
				output.accept(EpicFightItems.T3_BULWARK_LEGGINGS.get());
				output.accept(EpicFightItems.T3_BULWARK_BOOTS.get());
				output.accept(EpicFightItems.T3_ARCANE_HELMET.get());
				output.accept(EpicFightItems.T3_ARCANE_CHESTPLATE.get());
				output.accept(EpicFightItems.T3_ARCANE_LEGGINGS.get());
				output.accept(EpicFightItems.T3_ARCANE_BOOTS.get());
			})
			.build()
		);
}