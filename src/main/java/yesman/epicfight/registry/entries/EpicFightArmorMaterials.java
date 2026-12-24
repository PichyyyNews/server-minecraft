package yesman.epicfight.registry.entries;

import java.util.EnumMap;
import java.util.List;

import net.minecraft.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import yesman.epicfight.main.EpicFightMod;

public final class EpicFightArmorMaterials {
	private EpicFightArmorMaterials() {}

	public static final DeferredRegister<ArmorMaterial> REGISTRY = DeferredRegister.create(Registries.ARMOR_MATERIAL, EpicFightMod.MODID);

	public static final DeferredHolder<ArmorMaterial, ArmorMaterial> STRAY_CLOTH =
		REGISTRY.register(
			  "stray_cloth"
			, () ->
				new ArmorMaterial(
					Util.make(
						new EnumMap<>(ArmorItem.Type.class),
						enumMap -> {
					        enumMap.put(ArmorItem.Type.BOOTS, 1);
					        enumMap.put(ArmorItem.Type.LEGGINGS, 2);
					        enumMap.put(ArmorItem.Type.CHESTPLATE, 3);
					        enumMap.put(ArmorItem.Type.HELMET, 1);
					        enumMap.put(ArmorItem.Type.BODY, 2);
						}
					)
					, 15
					, SoundEvents.ARMOR_EQUIP_LEATHER
					, () -> Ingredient.of(Items.STRING)
					, List.of(new ArmorMaterial.Layer(EpicFightMod.identifier("stray_cloth")))
					, 0.0F
					, 0.0F
				)
		);

	public static final DeferredHolder<ArmorMaterial, ArmorMaterial> RAIDER =
		REGISTRY.register("raider", () -> new ArmorMaterial(
			Util.make(new EnumMap<>(ArmorItem.Type.class), m -> {
				m.put(ArmorItem.Type.BOOTS, 4);
				m.put(ArmorItem.Type.LEGGINGS, 6);
				m.put(ArmorItem.Type.CHESTPLATE, 7);
				m.put(ArmorItem.Type.HELMET, 4);
				m.put(ArmorItem.Type.BODY, 6);
			}),
			15, SoundEvents.ARMOR_EQUIP_LEATHER, () -> Ingredient.of(Items.LEATHER),
			List.of(new ArmorMaterial.Layer(EpicFightMod.identifier("raider"))),
			0.5F, 0.0F
		));

	public static final DeferredHolder<ArmorMaterial, ArmorMaterial> BULWARK =
		REGISTRY.register("bulwark", () -> new ArmorMaterial(
			Util.make(new EnumMap<>(ArmorItem.Type.class), m -> {
				m.put(ArmorItem.Type.BOOTS, 7);
				m.put(ArmorItem.Type.LEGGINGS, 11);
				m.put(ArmorItem.Type.CHESTPLATE, 14);
				m.put(ArmorItem.Type.HELMET, 8);
				m.put(ArmorItem.Type.BODY, 11);
			}),
			12, SoundEvents.ARMOR_EQUIP_IRON, () -> Ingredient.of(Items.IRON_INGOT),
			List.of(new ArmorMaterial.Layer(EpicFightMod.identifier("bulwark"))),
			2.0F, 0.1F
		));

	public static final DeferredHolder<ArmorMaterial, ArmorMaterial> ARCANE =
		REGISTRY.register("arcane", () -> new ArmorMaterial(
			Util.make(new EnumMap<>(ArmorItem.Type.class), m -> {
				m.put(ArmorItem.Type.BOOTS, 3);
				m.put(ArmorItem.Type.LEGGINGS, 5);
				m.put(ArmorItem.Type.CHESTPLATE, 6);
				m.put(ArmorItem.Type.HELMET, 3);
				m.put(ArmorItem.Type.BODY, 5);
			}),
			22, SoundEvents.ARMOR_EQUIP_LEATHER, () -> Ingredient.of(Items.LAPIS_LAZULI),
			List.of(new ArmorMaterial.Layer(EpicFightMod.identifier("arcane"))),
			0.0F, 0.0F
		));
}
