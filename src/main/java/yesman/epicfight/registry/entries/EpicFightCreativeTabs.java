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
					if (item == EpicFightItems.UCHIGATANA_SHEATH || item == EpicFightItems.SKILLBOOK || item == EpicFightItems.APPEARANCE_TICKET || item == EpicFightItems.PASSIVE_RESET_SCROLL || item == EpicFightItems.TRAINING_DUMMY) {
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
			})
			.build()
		);
}