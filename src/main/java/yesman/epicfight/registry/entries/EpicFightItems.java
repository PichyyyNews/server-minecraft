package yesman.epicfight.registry.entries;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.mmo.bow.MortisBowItem;
import yesman.epicfight.world.item.AppearanceTicketItem;
import yesman.epicfight.world.item.DaggerItem;
import yesman.epicfight.world.item.GloveItem;
import yesman.epicfight.world.item.GreatswordItem;
import yesman.epicfight.world.item.LongswordItem;
import yesman.epicfight.world.item.MmoPotionItem;
import yesman.epicfight.world.item.MmoShieldItem;
import yesman.epicfight.world.item.PassiveResetScrollItem;
import yesman.epicfight.world.item.SkillBookItem;
import yesman.epicfight.world.item.SkillResetScrollItem;
import yesman.epicfight.world.item.SpearItem;
import yesman.epicfight.world.item.TachiItem;
import yesman.epicfight.world.item.TieredWeaponItem;
import yesman.epicfight.world.item.UchigatanaItem;
import yesman.epicfight.world.item.WeaponItem;

public final class EpicFightItems {
	private EpicFightItems() {}
	
	public static final DeferredRegister<Item> REGISTRY = DeferredRegister.create(Registries.ITEM, EpicFightMod.MODID);
	
	// Uchigatana & sheath
	public static final DeferredHolder<Item, UchigatanaItem> UCHIGATANA = REGISTRY.register("uchigatana",
		() -> new UchigatanaItem(new Item.Properties().rarity(Rarity.RARE).durability(2500).attributes(UchigatanaItem.createUchigatanaAttributes()))
	);
	public static final DeferredHolder<Item, Item> UCHIGATANA_SHEATH = REGISTRY.register("uchigatana_sheath",
		() -> new Item(new Item.Properties().rarity(Rarity.EPIC))
	);
	
	// Greatsword variants
	public static final DeferredHolder<Item, GreatswordItem> WOODEN_GREATSWORD = REGISTRY.register("wooden_greatsword", () ->
		new GreatswordItem(Tiers.WOOD, new Item.Properties().attributes(GreatswordItem.createGreatswordAttributes(Tiers.WOOD)))
	);
	public static final DeferredHolder<Item, GreatswordItem> STONE_GREATSWORD = REGISTRY.register("stone_greatsword", () ->
		new GreatswordItem(Tiers.STONE, new Item.Properties().attributes(GreatswordItem.createGreatswordAttributes(Tiers.STONE)))
	);
	public static final DeferredHolder<Item, GreatswordItem> IRON_GREATSWORD = REGISTRY.register("iron_greatsword", () ->
		new GreatswordItem(Tiers.IRON, new Item.Properties().attributes(GreatswordItem.createGreatswordAttributes(Tiers.IRON)))
	);
	public static final DeferredHolder<Item, GreatswordItem> GOLDEN_GREATSWORD = REGISTRY.register("golden_greatsword", () ->
		new GreatswordItem(Tiers.GOLD, new Item.Properties().attributes(GreatswordItem.createGreatswordAttributes(Tiers.GOLD)))
	);
	public static final DeferredHolder<Item, GreatswordItem> DIAMOND_GREATSWORD = REGISTRY.register("diamond_greatsword", () ->
		new GreatswordItem(Tiers.DIAMOND, new Item.Properties().attributes(GreatswordItem.createGreatswordAttributes(Tiers.DIAMOND)))
	);
	public static final DeferredHolder<Item, GreatswordItem> NETHERITE_GREATSWORD = REGISTRY.register("netherite_greatsword", () ->
		new GreatswordItem(Tiers.NETHERITE, new Item.Properties().fireResistant().attributes(GreatswordItem.createGreatswordAttributes(Tiers.NETHERITE)))
	);
	
	// Spear variants
	public static final DeferredHolder<Item, SpearItem> WOODEN_SPEAR = REGISTRY.register("wooden_spear", () ->
		new SpearItem(Tiers.WOOD, new Item.Properties().attributes(SpearItem.createSpearAttributes(Tiers.WOOD)))
	);
	public static final DeferredHolder<Item, SpearItem> STONE_SPEAR = REGISTRY.register("stone_spear", () ->
		new SpearItem(Tiers.STONE, new Item.Properties().attributes(SpearItem.createSpearAttributes(Tiers.STONE)))
	);
	public static final DeferredHolder<Item, SpearItem> IRON_SPEAR = REGISTRY.register("iron_spear", () ->
		new SpearItem(Tiers.IRON, new Item.Properties().attributes(SpearItem.createSpearAttributes(Tiers.IRON)))
	);
	public static final DeferredHolder<Item, SpearItem> GOLDEN_SPEAR = REGISTRY.register("golden_spear", () ->
		new SpearItem(Tiers.GOLD, new Item.Properties().attributes(SpearItem.createSpearAttributes(Tiers.GOLD)))
	);
	public static final DeferredHolder<Item, SpearItem> DIAMOND_SPEAR = REGISTRY.register("diamond_spear", () ->
		new SpearItem(Tiers.DIAMOND, new Item.Properties().attributes(SpearItem.createSpearAttributes(Tiers.DIAMOND)))
	);
	public static final DeferredHolder<Item, SpearItem> NETHERITE_SPEAR = REGISTRY.register("netherite_spear", () ->
		new SpearItem(Tiers.NETHERITE, new Item.Properties().fireResistant().attributes(SpearItem.createSpearAttributes(Tiers.NETHERITE)))
	);
	
	// Tachi variants
	public static final DeferredHolder<Item, TachiItem> WOODEN_TACHI = REGISTRY.register("wooden_tachi", () ->
		new TachiItem(Tiers.WOOD, new Item.Properties().attributes(TachiItem.createTachiAttributes(Tiers.WOOD)))
	);
	public static final DeferredHolder<Item, TachiItem> STONE_TACHI = REGISTRY.register("stone_tachi", () ->
		new TachiItem(Tiers.STONE, new Item.Properties().attributes(TachiItem.createTachiAttributes(Tiers.STONE)))
	);
	public static final DeferredHolder<Item, TachiItem> IRON_TACHI = REGISTRY.register("iron_tachi", () ->
		new TachiItem(Tiers.IRON, new Item.Properties().attributes(TachiItem.createTachiAttributes(Tiers.IRON)))
	);
	public static final DeferredHolder<Item, TachiItem> GOLDEN_TACHI = REGISTRY.register("golden_tachi", () ->
		new TachiItem(Tiers.GOLD, new Item.Properties().attributes(TachiItem.createTachiAttributes(Tiers.GOLD)))
	);
	public static final DeferredHolder<Item, TachiItem> DIAMOND_TACHI = REGISTRY.register("diamond_tachi", () ->
		new TachiItem(Tiers.DIAMOND, new Item.Properties().attributes(TachiItem.createTachiAttributes(Tiers.DIAMOND)))
	);
	public static final DeferredHolder<Item, TachiItem> NETHERITE_TACHI = REGISTRY.register("netherite_tachi", () ->
		new TachiItem(Tiers.NETHERITE, new Item.Properties().fireResistant().attributes(TachiItem.createTachiAttributes(Tiers.NETHERITE)))
	);
	
	// Longsword variants
	public static final DeferredHolder<Item, LongswordItem> WOODEN_LONGSWORD = REGISTRY.register("wooden_longsword", () ->
		new LongswordItem(Tiers.WOOD, new Item.Properties().attributes(LongswordItem.createLongswordAttributes(Tiers.WOOD)))
	);
	public static final DeferredHolder<Item, LongswordItem> STONE_LONGSWORD = REGISTRY.register("stone_longsword", () ->
		new LongswordItem(Tiers.STONE, new Item.Properties().attributes(LongswordItem.createLongswordAttributes(Tiers.STONE)))
	);
	public static final DeferredHolder<Item, LongswordItem> IRON_LONGSWORD = REGISTRY.register("iron_longsword", () ->
		new LongswordItem(Tiers.IRON, new Item.Properties().attributes(LongswordItem.createLongswordAttributes(Tiers.IRON)))
	);
	public static final DeferredHolder<Item, LongswordItem> GOLDEN_LONGSWORD = REGISTRY.register("golden_longsword", () ->
		new LongswordItem(Tiers.GOLD, new Item.Properties().attributes(LongswordItem.createLongswordAttributes(Tiers.GOLD)))
	);
	public static final DeferredHolder<Item, LongswordItem> DIAMOND_LONGSWORD = REGISTRY.register("diamond_longsword", () ->
		new LongswordItem(Tiers.DIAMOND, new Item.Properties().attributes(LongswordItem.createLongswordAttributes(Tiers.DIAMOND)))
	);
	public static final DeferredHolder<Item, LongswordItem> NETHERITE_LONGSWORD = REGISTRY.register("netherite_longsword", () ->
		new LongswordItem(Tiers.NETHERITE, new Item.Properties().fireResistant().attributes(LongswordItem.createLongswordAttributes(Tiers.NETHERITE)))
	);
	
	// Dagger variants
	public static final DeferredHolder<Item, DaggerItem> WOODEN_DAGGER = REGISTRY.register("wooden_dagger", () ->
		new DaggerItem(Tiers.WOOD, new Item.Properties().attributes(DaggerItem.createDaggerAttributes(Tiers.WOOD)))
	);
	public static final DeferredHolder<Item, DaggerItem> STONE_DAGGER = REGISTRY.register("stone_dagger", () ->
		new DaggerItem(Tiers.STONE, new Item.Properties().attributes(DaggerItem.createDaggerAttributes(Tiers.STONE)))
	);
	public static final DeferredHolder<Item, DaggerItem> IRON_DAGGER = REGISTRY.register("iron_dagger", () ->
		new DaggerItem(Tiers.IRON, new Item.Properties().attributes(DaggerItem.createDaggerAttributes(Tiers.IRON)))
	);
	public static final DeferredHolder<Item, DaggerItem> GOLDEN_DAGGER = REGISTRY.register("golden_dagger", () ->
		new DaggerItem(Tiers.GOLD, new Item.Properties().attributes(DaggerItem.createDaggerAttributes(Tiers.GOLD)))
	);
	public static final DeferredHolder<Item, DaggerItem> DIAMOND_DAGGER = REGISTRY.register("diamond_dagger", () ->
		new DaggerItem(Tiers.DIAMOND, new Item.Properties().attributes(DaggerItem.createDaggerAttributes(Tiers.DIAMOND)))
	);
	public static final DeferredHolder<Item, DaggerItem> NETHERITE_DAGGER = REGISTRY.register("netherite_dagger", () ->
		new DaggerItem(Tiers.NETHERITE, new Item.Properties().fireResistant().attributes(DaggerItem.createDaggerAttributes(Tiers.NETHERITE)))
	);
	
	// Weapons etc
	public static final DeferredHolder<Item, GloveItem> GLOVE = REGISTRY.register("glove", () ->
		new GloveItem(new Item.Properties().durability(2500).attributes(TieredWeaponItem.createAttributes(2.0F, 0.0F)))
	);
	public static final DeferredHolder<Item, SwordItem> BOKKEN = REGISTRY.register("bokken", () ->
		new SwordItem(Tiers.WOOD, new Item.Properties().attributes(SwordItem.createAttributes(Tiers.WOOD, 3, -2.4F)))
	);
	
	// Stray armor
	public static final DeferredHolder<Item, ArmorItem> STRAY_HAT = REGISTRY.register("stray_hat", () -> new ArmorItem(EpicFightArmorMaterials.STRAY_CLOTH, ArmorItem.Type.HELMET, new Item.Properties()));
	public static final DeferredHolder<Item, ArmorItem> STRAY_ROBE = REGISTRY.register("stray_robe", () -> new ArmorItem(EpicFightArmorMaterials.STRAY_CLOTH, ArmorItem.Type.CHESTPLATE, new Item.Properties()));
	public static final DeferredHolder<Item, ArmorItem> STRAY_PANTS = REGISTRY.register("stray_pants", () -> new ArmorItem(EpicFightArmorMaterials.STRAY_CLOTH, ArmorItem.Type.LEGGINGS, new Item.Properties()));
	
	public static final DeferredHolder<Item, SkillBookItem> SKILLBOOK = REGISTRY.register("skillbook", () -> new SkillBookItem(new Item.Properties().rarity(Rarity.RARE).stacksTo(1)));
	public static final DeferredHolder<Item, AppearanceTicketItem> APPEARANCE_TICKET = REGISTRY.register("appearance_ticket", () -> new AppearanceTicketItem(new Item.Properties().rarity(Rarity.RARE).stacksTo(16)));
	public static final DeferredHolder<Item, PassiveResetScrollItem> PASSIVE_RESET_SCROLL = REGISTRY.register("passive_reset_scroll", () -> new PassiveResetScrollItem(new Item.Properties().rarity(Rarity.EPIC).stacksTo(16)));
	public static final DeferredHolder<Item, SkillResetScrollItem> SKILL_RESET_SCROLL = REGISTRY.register("skill_reset_scroll", () -> new SkillResetScrollItem(new Item.Properties().rarity(Rarity.EPIC).stacksTo(16)));
	public static final DeferredHolder<Item, yesman.epicfight.world.item.IdentifyScrollItem> IDENTIFY_SCROLL = REGISTRY.register("identify_scroll", () -> new yesman.epicfight.world.item.IdentifyScrollItem(new Item.Properties().rarity(Rarity.UNCOMMON).stacksTo(64)));

	// Starter Accessories (Ring 1/2, Amulet, Bracelet)
	public static final DeferredHolder<Item, yesman.epicfight.world.item.AccessoryItem> COPPER_SIGNET_RING = REGISTRY.register("copper_signet_ring", () ->
		new yesman.epicfight.world.item.AccessoryItem(yesman.epicfight.world.item.AccessoryItem.Type.RING, new Item.Properties().rarity(Rarity.UNCOMMON), 0.5D, 4.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D));
	public static final DeferredHolder<Item, yesman.epicfight.world.item.AccessoryItem> SILVER_ARCANE_RING = REGISTRY.register("silver_arcane_ring", () ->
		new yesman.epicfight.world.item.AccessoryItem(yesman.epicfight.world.item.AccessoryItem.Type.RING, new Item.Properties().rarity(Rarity.UNCOMMON), 0.0D, 0.0D, 0.0D, 0.8D, 0.03D, 0.0D, 0.0D, 0.0D));
	public static final DeferredHolder<Item, yesman.epicfight.world.item.AccessoryItem> TRAVELER_AMULET = REGISTRY.register("traveler_amulet", () ->
		new yesman.epicfight.world.item.AccessoryItem(yesman.epicfight.world.item.AccessoryItem.Type.AMULET, new Item.Properties().rarity(Rarity.UNCOMMON), 0.0D, 10.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.04D, 0.0D));
	public static final DeferredHolder<Item, yesman.epicfight.world.item.AccessoryItem> IRON_WARD_BRACELET = REGISTRY.register("iron_ward_bracelet", () ->
		new yesman.epicfight.world.item.AccessoryItem(yesman.epicfight.world.item.AccessoryItem.Type.BRACELET, new Item.Properties().rarity(Rarity.UNCOMMON), 0.0D, 0.0D, 1.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.04D));
	public static final DeferredHolder<Item, BlockItem> TRAINING_DUMMY = REGISTRY.register("training_dummy", () -> new BlockItem(EpicFightBlocks.TRAINING_DUMMY.get(), new Item.Properties()));
	public static final DeferredHolder<Item, BlockItem> ORE_ROCK_SMALL = REGISTRY.register("ore_rock_small", () -> new BlockItem(EpicFightBlocks.ORE_ROCK_SMALL.get(), new Item.Properties()));
	public static final DeferredHolder<Item, BlockItem> ORE_ROCK_LARGE = REGISTRY.register("ore_rock_large", () -> new BlockItem(EpicFightBlocks.ORE_ROCK_LARGE.get(), new Item.Properties()));
	public static final DeferredHolder<Item, BlockItem> ORE_ROCK_HUGE = REGISTRY.register("ore_rock_huge", () -> new BlockItem(EpicFightBlocks.ORE_ROCK_HUGE.get(), new Item.Properties()));
	public static final DeferredHolder<Item, BlockItem> MMO_SPAWNER = REGISTRY.register("mmo_spawner", () -> new BlockItem(EpicFightBlocks.MMO_SPAWNER.get(), new Item.Properties().rarity(Rarity.EPIC)));
	public static final DeferredHolder<Item, yesman.epicfight.world.item.ZoneWandItem> ZONE_WAND = REGISTRY.register("zone_wand", () -> new yesman.epicfight.world.item.ZoneWandItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
	public static final DeferredHolder<Item, net.neoforged.neoforge.common.DeferredSpawnEggItem> ROTTING_SHAMBLER_SPAWN_EGG = REGISTRY.register("rotting_shambler_spawn_egg", () ->
		new net.neoforged.neoforge.common.DeferredSpawnEggItem(EpicFightEntityTypes.ROTTING_SHAMBLER, 0x4E5E44, 0x9BB85A, new Item.Properties()));
	public static final DeferredHolder<Item, net.neoforged.neoforge.common.DeferredSpawnEggItem> FERAL_GHOUL_SPAWN_EGG = REGISTRY.register("feral_ghoul_spawn_egg", () ->
		new net.neoforged.neoforge.common.DeferredSpawnEggItem(EpicFightEntityTypes.FERAL_GHOUL, 0x4A3238, 0xC82834, new Item.Properties()));
	public static final DeferredHolder<Item, net.neoforged.neoforge.common.DeferredSpawnEggItem> WRETCHED_CRAWLER_SPAWN_EGG = REGISTRY.register("wretched_crawler_spawn_egg", () ->
		new net.neoforged.neoforge.common.DeferredSpawnEggItem(EpicFightEntityTypes.WRETCHED_CRAWLER, 0x3A4A54, 0x70C8DE, new Item.Properties()));
	public static final DeferredHolder<Item, net.neoforged.neoforge.common.DeferredSpawnEggItem> HYTALE_SKELETON_SPAWN_EGG = REGISTRY.register("hytale_skeleton_spawn_egg", () ->
		new net.neoforged.neoforge.common.DeferredSpawnEggItem(EpicFightEntityTypes.HYTALE_SKELETON, 0xCFC7B4, 0x39E6FF, new Item.Properties()));
	public static final DeferredHolder<Item, net.neoforged.neoforge.common.DeferredSpawnEggItem> HYTALE_SKELETON_ZOMBIE_SPAWN_EGG = REGISTRY.register("hytale_skeleton_zombie_spawn_egg", () ->
		new net.neoforged.neoforge.common.DeferredSpawnEggItem(EpicFightEntityTypes.HYTALE_SKELETON_ZOMBIE, 0x9C927E, 0xD94B4B, new Item.Properties()));
	public static final DeferredHolder<Item, net.neoforged.neoforge.common.DeferredSpawnEggItem> ORBIS_SKELETON_SPAWN_EGG = REGISTRY.register("orbis_skeleton_spawn_egg", () ->
		new net.neoforged.neoforge.common.DeferredSpawnEggItem(EpicFightEntityTypes.ORBIS_SKELETON, 0xE5DCC8, 0x2CE0FF, new Item.Properties()));
	public static final DeferredHolder<Item, net.neoforged.neoforge.common.DeferredSpawnEggItem> SKELETON_FIGHTER_SPAWN_EGG = REGISTRY.register("skeleton_fighter_spawn_egg", () ->
		new net.neoforged.neoforge.common.DeferredSpawnEggItem(EpicFightEntityTypes.SKELETON_FIGHTER, 0x6B4828, 0xD94B4B, new Item.Properties()));
	public static final DeferredHolder<Item, net.neoforged.neoforge.common.DeferredSpawnEggItem> SKELETON_GREATSWORD_SPAWN_EGG = REGISTRY.register("skeleton_greatsword_spawn_egg", () ->
		new net.neoforged.neoforge.common.DeferredSpawnEggItem(EpicFightEntityTypes.SKELETON_GREATSWORD, 0x52371E, 0xF0C040, new Item.Properties()));
	public static final DeferredHolder<Item, net.neoforged.neoforge.common.DeferredSpawnEggItem> SKELETON_SHIELD_SPAWN_EGG = REGISTRY.register("skeleton_shield_spawn_egg", () ->
		new net.neoforged.neoforge.common.DeferredSpawnEggItem(EpicFightEntityTypes.SKELETON_SHIELD, 0x5C4B38, 0xEE8A30, new Item.Properties()));
	public static final DeferredHolder<Item, net.neoforged.neoforge.common.DeferredSpawnEggItem> SKELETON_ARCHER_SPAWN_EGG = REGISTRY.register("skeleton_archer_spawn_egg", () ->
		new net.neoforged.neoforge.common.DeferredSpawnEggItem(EpicFightEntityTypes.SKELETON_ARCHER, 0x4E5730, 0x39E6FF, new Item.Properties()));
	public static final DeferredHolder<Item, net.neoforged.neoforge.common.DeferredSpawnEggItem> SKELETON_MAGE_SPAWN_EGG = REGISTRY.register("skeleton_mage_spawn_egg", () ->
		new net.neoforged.neoforge.common.DeferredSpawnEggItem(EpicFightEntityTypes.SKELETON_MAGE, 0x2F4728, 0xB44CFF, new Item.Properties()));
	public static final DeferredHolder<Item, Item> MARTIAL_ARTIST_VFX = REGISTRY.register("martial_artist_vfx", () -> new Item(new Item.Properties().stacksTo(1)));
	public static final DeferredHolder<Item, Item> AWAKENED_CLERIC_VFX = REGISTRY.register("awakened_cleric_vfx", () -> new Item(new Item.Properties().stacksTo(1)));

	// Empty Bottles (returned after drinking matching potions)
	public static final DeferredHolder<Item, Item> EMPTY_HEALTH_BOTTLE_1 = REGISTRY.register("empty_health_bottle_1", () -> new Item(new Item.Properties().stacksTo(10)));
	public static final DeferredHolder<Item, Item> EMPTY_HEALTH_BOTTLE_2 = REGISTRY.register("empty_health_bottle_2", () -> new Item(new Item.Properties().stacksTo(10)));
	public static final DeferredHolder<Item, Item> EMPTY_HEALTH_BOTTLE_3 = REGISTRY.register("empty_health_bottle_3", () -> new Item(new Item.Properties().stacksTo(10)));
	public static final DeferredHolder<Item, Item> EMPTY_HEALTH_BOTTLE_4 = REGISTRY.register("empty_health_bottle_4", () -> new Item(new Item.Properties().stacksTo(10)));
	public static final DeferredHolder<Item, Item> EMPTY_HEALTH_BOTTLE_5 = REGISTRY.register("empty_health_bottle_5", () -> new Item(new Item.Properties().stacksTo(10)));

	public static final DeferredHolder<Item, Item> EMPTY_MANA_BOTTLE_1 = REGISTRY.register("empty_mana_bottle_1", () -> new Item(new Item.Properties().stacksTo(10)));
	public static final DeferredHolder<Item, Item> EMPTY_MANA_BOTTLE_2 = REGISTRY.register("empty_mana_bottle_2", () -> new Item(new Item.Properties().stacksTo(10)));
	public static final DeferredHolder<Item, Item> EMPTY_MANA_BOTTLE_3 = REGISTRY.register("empty_mana_bottle_3", () -> new Item(new Item.Properties().stacksTo(10)));
	public static final DeferredHolder<Item, Item> EMPTY_MANA_BOTTLE_4 = REGISTRY.register("empty_mana_bottle_4", () -> new Item(new Item.Properties().stacksTo(10)));
	public static final DeferredHolder<Item, Item> EMPTY_MANA_BOTTLE_5 = REGISTRY.register("empty_mana_bottle_5", () -> new Item(new Item.Properties().stacksTo(10)));

	// Health Potions (15% / 25% / 40% / 60% / 85% Max HP, stack 10)
	public static final DeferredHolder<Item, MmoPotionItem> HEALTH_POTION_1 = REGISTRY.register("health_potion_1", () -> new MmoPotionItem(MmoPotionItem.Type.HEALTH, 0.15F, EMPTY_HEALTH_BOTTLE_1, new Item.Properties().rarity(Rarity.COMMON)));
	public static final DeferredHolder<Item, MmoPotionItem> HEALTH_POTION_2 = REGISTRY.register("health_potion_2", () -> new MmoPotionItem(MmoPotionItem.Type.HEALTH, 0.25F, EMPTY_HEALTH_BOTTLE_2, new Item.Properties().rarity(Rarity.COMMON)));
	public static final DeferredHolder<Item, MmoPotionItem> HEALTH_POTION_3 = REGISTRY.register("health_potion_3", () -> new MmoPotionItem(MmoPotionItem.Type.HEALTH, 0.40F, EMPTY_HEALTH_BOTTLE_3, new Item.Properties().rarity(Rarity.UNCOMMON)));
	public static final DeferredHolder<Item, MmoPotionItem> HEALTH_POTION_4 = REGISTRY.register("health_potion_4", () -> new MmoPotionItem(MmoPotionItem.Type.HEALTH, 0.60F, EMPTY_HEALTH_BOTTLE_4, new Item.Properties().rarity(Rarity.RARE)));
	public static final DeferredHolder<Item, MmoPotionItem> HEALTH_POTION_5 = REGISTRY.register("health_potion_5", () -> new MmoPotionItem(MmoPotionItem.Type.HEALTH, 0.85F, EMPTY_HEALTH_BOTTLE_5, new Item.Properties().rarity(Rarity.EPIC)));

	// Mana Potions (15% / 25% / 40% / 60% / 85% Max Mana, stack 10)
	public static final DeferredHolder<Item, MmoPotionItem> MANA_POTION_1 = REGISTRY.register("mana_potion_1", () -> new MmoPotionItem(MmoPotionItem.Type.MANA, 0.15F, EMPTY_MANA_BOTTLE_1, new Item.Properties().rarity(Rarity.COMMON)));
	public static final DeferredHolder<Item, MmoPotionItem> MANA_POTION_2 = REGISTRY.register("mana_potion_2", () -> new MmoPotionItem(MmoPotionItem.Type.MANA, 0.25F, EMPTY_MANA_BOTTLE_2, new Item.Properties().rarity(Rarity.COMMON)));
	public static final DeferredHolder<Item, MmoPotionItem> MANA_POTION_3 = REGISTRY.register("mana_potion_3", () -> new MmoPotionItem(MmoPotionItem.Type.MANA, 0.40F, EMPTY_MANA_BOTTLE_3, new Item.Properties().rarity(Rarity.UNCOMMON)));
	public static final DeferredHolder<Item, MmoPotionItem> MANA_POTION_4 = REGISTRY.register("mana_potion_4", () -> new MmoPotionItem(MmoPotionItem.Type.MANA, 0.60F, EMPTY_MANA_BOTTLE_4, new Item.Properties().rarity(Rarity.RARE)));
	public static final DeferredHolder<Item, MmoPotionItem> MANA_POTION_5 = REGISTRY.register("mana_potion_5", () -> new MmoPotionItem(MmoPotionItem.Type.MANA, 0.85F, EMPTY_MANA_BOTTLE_5, new Item.Properties().rarity(Rarity.EPIC)));

	// High-durability MMO Starter Tier (10,000 uses — prevents TieredItem from overwriting durability to Tiers.WOOD's 59!)
	public static final int STARTER_DURABILITY = 10000;
	private static final Tier STARTER_TIER = new Tier() {
		@Override public int getUses() { return STARTER_DURABILITY; }
		@Override public float getSpeed() { return 6.0F; }
		@Override public float getAttackDamageBonus() { return 0.0F; }
		@Override public TagKey<Block> getIncorrectBlocksForDrops() { return Tiers.IRON.getIncorrectBlocksForDrops(); }
		@Override public int getEnchantmentValue() { return 15; }
		@Override public Ingredient getRepairIngredient() { return Tiers.IRON.getRepairIngredient(); }
	};

	// MMO Starter Weapons (Balanced DPS: 1H ~5.9-6.0, 2H ~6.7-6.8 Bare DPS; 10,000 durability)
	public static final DeferredHolder<Item, SwordItem> STARTER_SWORD = REGISTRY.register("starter_sword", () ->
		new SwordItem(STARTER_TIER, new Item.Properties().durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 2.3D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -2.2D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, GreatswordItem> STARTER_GREATSWORD = REGISTRY.register("starter_greatsword", () ->
		new GreatswordItem(STARTER_TIER, new Item.Properties().durability(STARTER_DURABILITY).attributes(GreatswordItem.createGreatswordAttributes(6.5F, -3.1F)))
	);
	public static final DeferredHolder<Item, SpearItem> STARTER_SPEAR = REGISTRY.register("starter_spear", () ->
		new SpearItem(STARTER_TIER, new Item.Properties().durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 3.2F, -2.6F, 0.0F)))
	);
	public static final DeferredHolder<Item, TachiItem> STARTER_TACHI = REGISTRY.register("starter_tachi", () ->
		new TachiItem(STARTER_TIER, new Item.Properties().durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 3.8F, -2.6F, 0.0F)))
	);
	public static final DeferredHolder<Item, LongswordItem> STARTER_LONGSWORD = REGISTRY.register("starter_longsword", () ->
		new LongswordItem(STARTER_TIER, new Item.Properties().durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 3.5F, -2.7F, 0.0F)))
	);
	public static final DeferredHolder<Item, DaggerItem> STARTER_DAGGER = REGISTRY.register("starter_dagger", () ->
		new DaggerItem(STARTER_TIER, new Item.Properties().durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 1.7F, -1.8F, 0.0F)))
	);
	public static final DeferredHolder<Item, GloveItem> STARTER_GLOVE = REGISTRY.register("starter_glove", () ->
		new GloveItem(new Item.Properties().durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 1.6D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -1.7D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, WeaponItem> STARTER_STAFF = REGISTRY.register("starter_staff", () ->
		new WeaponItem(new Item.Properties().durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 0.5D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -2.8D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.MAGIC_DAMAGE, new AttributeModifier(EpicFightMod.identifier("starter_staff_magic_damage"), 1.5D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.SPELL_POWER, new AttributeModifier(EpicFightMod.identifier("starter_staff_spell_power"), 0.05D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, WeaponItem> STARTER_GRIMOIRE = REGISTRY.register("starter_grimoire", () ->
		new WeaponItem(new Item.Properties().durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 0.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -2.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.MAGIC_DAMAGE, new AttributeModifier(EpicFightMod.identifier("starter_grimoire_magic_damage"), 1.3D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.SPELL_POWER, new AttributeModifier(EpicFightMod.identifier("starter_grimoire_spell_power"), 0.06D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, BowItem> STARTER_BOW = REGISTRY.register("starter_bow", () ->
		new BowItem(new Item.Properties().durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 1.8D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -3.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, MmoShieldItem> STARTER_ROUND_SHIELD = REGISTRY.register("starter_round_shield", () ->
		new MmoShieldItem(MmoShieldItem.Variant.ROUND, new Item.Properties().durability(STARTER_DURABILITY))
	);
	public static final DeferredHolder<Item, MmoShieldItem> STARTER_TOWER_SHIELD = REGISTRY.register("starter_tower_shield", () ->
		new MmoShieldItem(MmoShieldItem.Variant.TOWER, new Item.Properties().durability(STARTER_DURABILITY))
	);

	// MMO Starter Armor Sets (Bulwark 17+3=20 Tank, Raider 12+3=15 DPS, Arcane 9+3=12 Magic)
	public static final DeferredHolder<Item, ArmorItem> RAIDER_HELMET = registerRpgArmor("raider_helmet", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.HELMET, 2.0D, 0.0D, 0.6D, 0.03D, 0.0D, 0.0D, 0.0D, 0.0D, 0.02D);
	public static final DeferredHolder<Item, ArmorItem> RAIDER_CHESTPLATE = registerRpgArmor("raider_chestplate", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.CHESTPLATE, 4.0D, 0.0D, 1.0D, 0.05D, 0.0D, 0.0D, 0.0D, 0.0D, 0.03D);
	public static final DeferredHolder<Item, ArmorItem> RAIDER_LEGGINGS = registerRpgArmor("raider_leggings", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.LEGGINGS, 4.0D, 0.0D, 0.8D, 0.0D, 0.04D, 0.0D, 0.0D, 0.0D, 0.03D);
	public static final DeferredHolder<Item, ArmorItem> RAIDER_BOOTS = registerRpgArmor("raider_boots", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.BOOTS, 2.0D, 0.0D, 0.6D, 0.0D, 0.04D, 0.0D, 0.0D, 0.0D, 0.02D);

	public static final DeferredHolder<Item, ArmorItem> BULWARK_HELMET = registerRpgArmor("bulwark_helmet", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.HELMET, 3.0D, 10.0D, 0.0D, 0.0D, 0.0D, 0.10D, 0.0D, 0.0D, 0.05D);
	public static final DeferredHolder<Item, ArmorItem> BULWARK_CHESTPLATE = registerRpgArmor("bulwark_chestplate", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.CHESTPLATE, 7.0D, 24.0D, 0.5D, 0.0D, 0.0D, 0.20D, 0.0D, 0.0D, 0.08D);
	public static final DeferredHolder<Item, ArmorItem> BULWARK_LEGGINGS = registerRpgArmor("bulwark_leggings", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.LEGGINGS, 5.0D, 16.0D, 0.0D, 0.0D, 0.0D, 0.15D, 0.0D, 0.0D, 0.07D);
	public static final DeferredHolder<Item, ArmorItem> BULWARK_BOOTS = registerRpgArmor("bulwark_boots", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.BOOTS, 2.0D, 10.0D, 0.0D, 0.0D, 0.0D, 0.10D, 0.0D, 0.0D, 0.05D);

	public static final DeferredHolder<Item, ArmorItem> ARCANE_HELMET = registerRpgArmor("arcane_helmet", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.HELMET, 2.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.5D, 0.02D, 0.04D);
	public static final DeferredHolder<Item, ArmorItem> ARCANE_CHESTPLATE = registerRpgArmor("arcane_chestplate", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.CHESTPLATE, 3.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.8D, 0.04D, 0.06D);
	public static final DeferredHolder<Item, ArmorItem> ARCANE_LEGGINGS = registerRpgArmor("arcane_leggings", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.LEGGINGS, 2.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.7D, 0.03D, 0.05D);
	public static final DeferredHolder<Item, ArmorItem> ARCANE_BOOTS = registerRpgArmor("arcane_boots", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.BOOTS, 2.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.5D, 0.03D, 0.04D);

	// MMO Tier 2 Weapons (Lv.8-10, ~+30% over Starter; requires 5-8 allocated Passive branch points; reuses Starter visuals)
	public static final DeferredHolder<Item, SwordItem> T2_SWORD = REGISTRY.register("t2_sword", () ->
		new SwordItem(STARTER_TIER, new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 3.3D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -2.2D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, GreatswordItem> T2_GREATSWORD = REGISTRY.register("t2_greatsword", () ->
		new GreatswordItem(STARTER_TIER, new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(GreatswordItem.createGreatswordAttributes(8.8F, -3.1F)))
	);
	public static final DeferredHolder<Item, SpearItem> T2_SPEAR = REGISTRY.register("t2_spear", () ->
		new SpearItem(STARTER_TIER, new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 4.5F, -2.6F, 0.0F)))
	);
	public static final DeferredHolder<Item, TachiItem> T2_TACHI = REGISTRY.register("t2_tachi", () ->
		new TachiItem(STARTER_TIER, new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 5.2F, -2.6F, 0.0F)))
	);
	public static final DeferredHolder<Item, LongswordItem> T2_LONGSWORD = REGISTRY.register("t2_longsword", () ->
		new LongswordItem(STARTER_TIER, new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 4.9F, -2.7F, 0.0F)))
	);
	public static final DeferredHolder<Item, DaggerItem> T2_DAGGER = REGISTRY.register("t2_dagger", () ->
		new DaggerItem(STARTER_TIER, new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 2.5F, -1.8F, 0.0F)))
	);
	public static final DeferredHolder<Item, GloveItem> T2_GLOVE = REGISTRY.register("t2_glove", () ->
		new GloveItem(new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 2.4D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -1.7D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, WeaponItem> T2_STAFF = REGISTRY.register("t2_staff", () ->
		new WeaponItem(new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 0.8D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -2.8D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.MAGIC_DAMAGE, new AttributeModifier(EpicFightMod.identifier("t2_staff_magic_damage"), 2.4D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.SPELL_POWER, new AttributeModifier(EpicFightMod.identifier("t2_staff_spell_power"), 0.08D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, WeaponItem> T2_GRIMOIRE = REGISTRY.register("t2_grimoire", () ->
		new WeaponItem(new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 0.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -2.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.MAGIC_DAMAGE, new AttributeModifier(EpicFightMod.identifier("t2_grimoire_magic_damage"), 2.1D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.SPELL_POWER, new AttributeModifier(EpicFightMod.identifier("t2_grimoire_spell_power"), 0.09D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, BowItem> T2_BOW = REGISTRY.register("t2_bow", () ->
		new BowItem(new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 2.7D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -3.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, MmoShieldItem> T2_ROUND_SHIELD = REGISTRY.register("t2_round_shield", () ->
		new MmoShieldItem(MmoShieldItem.Variant.ROUND, new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ARMOR, new AttributeModifier(EpicFightMod.identifier("t2_round_shield_armor"), 4.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.OFFHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, MmoShieldItem> T2_TOWER_SHIELD = REGISTRY.register("t2_tower_shield", () ->
		new MmoShieldItem(MmoShieldItem.Variant.TOWER, new Item.Properties().rarity(Rarity.UNCOMMON).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ARMOR, new AttributeModifier(EpicFightMod.identifier("t2_tower_shield_armor"), 4.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.OFFHAND)
				.add(Attributes.KNOCKBACK_RESISTANCE, new AttributeModifier(EpicFightMod.identifier("t2_tower_shield_kb"), 0.30D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.OFFHAND)
				.build()
		))
	);

	// MMO Tier 2 Armor Sets (Lv.8-10, ~+25-30% over Starter; UNCOMMON rarity)
	public static final DeferredHolder<Item, ArmorItem> T2_RAIDER_HELMET = registerRpgArmor("t2_raider_helmet", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.HELMET, 3.0D, 0.0D, 0.8D, 0.04D, 0.0D, 0.0D, 0.0D, 0.0D, 0.03D, Rarity.UNCOMMON);
	public static final DeferredHolder<Item, ArmorItem> T2_RAIDER_CHESTPLATE = registerRpgArmor("t2_raider_chestplate", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.CHESTPLATE, 5.0D, 0.0D, 1.3D, 0.06D, 0.0D, 0.0D, 0.0D, 0.0D, 0.04D, Rarity.UNCOMMON);
	public static final DeferredHolder<Item, ArmorItem> T2_RAIDER_LEGGINGS = registerRpgArmor("t2_raider_leggings", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.LEGGINGS, 5.0D, 0.0D, 1.0D, 0.0D, 0.05D, 0.0D, 0.0D, 0.0D, 0.04D, Rarity.UNCOMMON);
	public static final DeferredHolder<Item, ArmorItem> T2_RAIDER_BOOTS = registerRpgArmor("t2_raider_boots", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.BOOTS, 3.0D, 0.0D, 0.8D, 0.0D, 0.05D, 0.0D, 0.0D, 0.0D, 0.03D, Rarity.UNCOMMON);

	public static final DeferredHolder<Item, ArmorItem> T2_BULWARK_HELMET = registerRpgArmor("t2_bulwark_helmet", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.HELMET, 4.0D, 13.0D, 0.0D, 0.0D, 0.0D, 0.12D, 0.0D, 0.0D, 0.06D, Rarity.UNCOMMON);
	public static final DeferredHolder<Item, ArmorItem> T2_BULWARK_CHESTPLATE = registerRpgArmor("t2_bulwark_chestplate", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.CHESTPLATE, 9.0D, 31.0D, 0.7D, 0.0D, 0.0D, 0.25D, 0.0D, 0.0D, 0.10D, Rarity.UNCOMMON);
	public static final DeferredHolder<Item, ArmorItem> T2_BULWARK_LEGGINGS = registerRpgArmor("t2_bulwark_leggings", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.LEGGINGS, 6.0D, 21.0D, 0.0D, 0.0D, 0.0D, 0.18D, 0.0D, 0.0D, 0.08D, Rarity.UNCOMMON);
	public static final DeferredHolder<Item, ArmorItem> T2_BULWARK_BOOTS = registerRpgArmor("t2_bulwark_boots", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.BOOTS, 3.0D, 13.0D, 0.0D, 0.0D, 0.0D, 0.12D, 0.0D, 0.0D, 0.06D, Rarity.UNCOMMON);

	public static final DeferredHolder<Item, ArmorItem> T2_ARCANE_HELMET = registerRpgArmor("t2_arcane_helmet", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.HELMET, 2.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.7D, 0.03D, 0.05D, Rarity.UNCOMMON);
	public static final DeferredHolder<Item, ArmorItem> T2_ARCANE_CHESTPLATE = registerRpgArmor("t2_arcane_chestplate", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.CHESTPLATE, 4.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 1.0D, 0.05D, 0.08D, Rarity.UNCOMMON);
	public static final DeferredHolder<Item, ArmorItem> T2_ARCANE_LEGGINGS = registerRpgArmor("t2_arcane_leggings", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.LEGGINGS, 3.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.9D, 0.04D, 0.06D, Rarity.UNCOMMON);
	public static final DeferredHolder<Item, ArmorItem> T2_ARCANE_BOOTS = registerRpgArmor("t2_arcane_boots", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.BOOTS, 2.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.7D, 0.03D, 0.05D, Rarity.UNCOMMON);

	// MMO Tier 3 Weapons (Lv.18-20, ~+65% over Starter / ~+28% over T2; RARE rarity; req 12-16 passive points)
	public static final DeferredHolder<Item, SwordItem> T3_SWORD = REGISTRY.register("t3_sword", () ->
		new SwordItem(STARTER_TIER, new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 4.5D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -2.2D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, GreatswordItem> T3_GREATSWORD = REGISTRY.register("t3_greatsword", () ->
		new GreatswordItem(STARTER_TIER, new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(GreatswordItem.createGreatswordAttributes(11.4F, -3.1F)))
	);
	public static final DeferredHolder<Item, SpearItem> T3_SPEAR = REGISTRY.register("t3_spear", () ->
		new SpearItem(STARTER_TIER, new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 6.0F, -2.6F, 0.0F)))
	);
	public static final DeferredHolder<Item, TachiItem> T3_TACHI = REGISTRY.register("t3_tachi", () ->
		new TachiItem(STARTER_TIER, new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 6.9F, -2.6F, 0.0F)))
	);
	public static final DeferredHolder<Item, LongswordItem> T3_LONGSWORD = REGISTRY.register("t3_longsword", () ->
		new LongswordItem(STARTER_TIER, new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 6.5F, -2.7F, 0.0F)))
	);
	public static final DeferredHolder<Item, DaggerItem> T3_DAGGER = REGISTRY.register("t3_dagger", () ->
		new DaggerItem(STARTER_TIER, new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(TieredWeaponItem.createAttributes(STARTER_TIER, 3.5F, -1.8F, 0.0F)))
	);
	public static final DeferredHolder<Item, GloveItem> T3_GLOVE = REGISTRY.register("t3_glove", () ->
		new GloveItem(new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 3.3D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -1.7D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, WeaponItem> T3_STAFF = REGISTRY.register("t3_staff", () ->
		new WeaponItem(new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 1.2D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -2.8D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.MAGIC_DAMAGE, new AttributeModifier(EpicFightMod.identifier("t3_staff_magic_damage"), 3.4D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.SPELL_POWER, new AttributeModifier(EpicFightMod.identifier("t3_staff_spell_power"), 0.12D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, WeaponItem> T3_GRIMOIRE = REGISTRY.register("t3_grimoire", () ->
		new WeaponItem(new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 0.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -2.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.MAGIC_DAMAGE, new AttributeModifier(EpicFightMod.identifier("t3_grimoire_magic_damage"), 3.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(EpicFightAttributes.SPELL_POWER, new AttributeModifier(EpicFightMod.identifier("t3_grimoire_spell_power"), 0.13D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, BowItem> T3_BOW = REGISTRY.register("t3_bow", () ->
		new BowItem(new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 3.8D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -3.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, MmoShieldItem> T3_ROUND_SHIELD = REGISTRY.register("t3_round_shield", () ->
		new MmoShieldItem(MmoShieldItem.Variant.ROUND, new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ARMOR, new AttributeModifier(EpicFightMod.identifier("t3_round_shield_armor"), 5.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.OFFHAND)
				.build()
		))
	);
	public static final DeferredHolder<Item, MmoShieldItem> T3_TOWER_SHIELD = REGISTRY.register("t3_tower_shield", () ->
		new MmoShieldItem(MmoShieldItem.Variant.TOWER, new Item.Properties().rarity(Rarity.RARE).durability(STARTER_DURABILITY).attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ARMOR, new AttributeModifier(EpicFightMod.identifier("t3_tower_shield_armor"), 5.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.OFFHAND)
				.add(Attributes.KNOCKBACK_RESISTANCE, new AttributeModifier(EpicFightMod.identifier("t3_tower_shield_kb"), 0.35D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.OFFHAND)
				.build()
		))
	);

	// MMO Tier 3 Armor Sets (Lv.18-20, RARE rarity)
	public static final DeferredHolder<Item, ArmorItem> T3_RAIDER_HELMET = registerRpgArmor("t3_raider_helmet", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.HELMET, 4.0D, 0.0D, 1.1D, 0.05D, 0.0D, 0.0D, 0.0D, 0.0D, 0.04D, Rarity.RARE);
	public static final DeferredHolder<Item, ArmorItem> T3_RAIDER_CHESTPLATE = registerRpgArmor("t3_raider_chestplate", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.CHESTPLATE, 6.0D, 0.0D, 1.7D, 0.07D, 0.0D, 0.0D, 0.0D, 0.0D, 0.05D, Rarity.RARE);
	public static final DeferredHolder<Item, ArmorItem> T3_RAIDER_LEGGINGS = registerRpgArmor("t3_raider_leggings", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.LEGGINGS, 6.0D, 0.0D, 1.3D, 0.0D, 0.06D, 0.0D, 0.0D, 0.0D, 0.05D, Rarity.RARE);
	public static final DeferredHolder<Item, ArmorItem> T3_RAIDER_BOOTS = registerRpgArmor("t3_raider_boots", EpicFightArmorMaterials.RAIDER, ArmorItem.Type.BOOTS, 4.0D, 0.0D, 1.1D, 0.0D, 0.06D, 0.0D, 0.0D, 0.0D, 0.04D, Rarity.RARE);

	public static final DeferredHolder<Item, ArmorItem> T3_BULWARK_HELMET = registerRpgArmor("t3_bulwark_helmet", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.HELMET, 5.0D, 18.0D, 0.0D, 0.0D, 0.0D, 0.14D, 0.0D, 0.0D, 0.07D, Rarity.RARE);
	public static final DeferredHolder<Item, ArmorItem> T3_BULWARK_CHESTPLATE = registerRpgArmor("t3_bulwark_chestplate", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.CHESTPLATE, 11.0D, 40.0D, 1.0D, 0.0D, 0.0D, 0.28D, 0.0D, 0.0D, 0.12D, Rarity.RARE);
	public static final DeferredHolder<Item, ArmorItem> T3_BULWARK_LEGGINGS = registerRpgArmor("t3_bulwark_leggings", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.LEGGINGS, 8.0D, 28.0D, 0.0D, 0.0D, 0.0D, 0.20D, 0.0D, 0.0D, 0.10D, Rarity.RARE);
	public static final DeferredHolder<Item, ArmorItem> T3_BULWARK_BOOTS = registerRpgArmor("t3_bulwark_boots", EpicFightArmorMaterials.BULWARK, ArmorItem.Type.BOOTS, 4.0D, 18.0D, 0.0D, 0.0D, 0.0D, 0.14D, 0.0D, 0.0D, 0.07D, Rarity.RARE);

	public static final DeferredHolder<Item, ArmorItem> T3_ARCANE_HELMET = registerRpgArmor("t3_arcane_helmet", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.HELMET, 3.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 1.0D, 0.04D, 0.06D, Rarity.RARE);
	public static final DeferredHolder<Item, ArmorItem> T3_ARCANE_CHESTPLATE = registerRpgArmor("t3_arcane_chestplate", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.CHESTPLATE, 5.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 1.4D, 0.06D, 0.09D, Rarity.RARE);
	public static final DeferredHolder<Item, ArmorItem> T3_ARCANE_LEGGINGS = registerRpgArmor("t3_arcane_leggings", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.LEGGINGS, 4.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 1.2D, 0.05D, 0.08D, Rarity.RARE);
	public static final DeferredHolder<Item, ArmorItem> T3_ARCANE_BOOTS = registerRpgArmor("t3_arcane_boots", EpicFightArmorMaterials.ARCANE, ArmorItem.Type.BOOTS, 3.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 1.0D, 0.04D, 0.06D, Rarity.RARE);

	private static DeferredHolder<Item, ArmorItem> registerRpgArmor(
			String id,
			Holder<ArmorMaterial> material,
			ArmorItem.Type type,
			double armor,
			double maxHp,
			double atkDmg,
			double atkSpdPct,
			double moveSpdPct,
			double kbResist,
			double magicDmg,
			double spellPower,
			double magicResist
	) {
		return registerRpgArmor(id, material, type, armor, maxHp, atkDmg, atkSpdPct, moveSpdPct, kbResist, magicDmg, spellPower, magicResist, Rarity.COMMON);
	}

	private static DeferredHolder<Item, ArmorItem> registerRpgArmor(
			String id,
			Holder<ArmorMaterial> material,
			ArmorItem.Type type,
			double armor,
			double maxHp,
			double atkDmg,
			double atkSpdPct,
			double moveSpdPct,
			double kbResist,
			double magicDmg,
			double spellPower,
			double magicResist,
			Rarity rarity
	) {
		return REGISTRY.register(id, () -> {
			EquipmentSlotGroup group = switch (type) {
				case HELMET -> EquipmentSlotGroup.HEAD;
				case CHESTPLATE -> EquipmentSlotGroup.CHEST;
				case LEGGINGS -> EquipmentSlotGroup.LEGS;
				case BOOTS -> EquipmentSlotGroup.FEET;
				default -> EquipmentSlotGroup.ARMOR;
			};
			ItemAttributeModifiers.Builder b = ItemAttributeModifiers.builder()
					.add(Attributes.ARMOR, new AttributeModifier(EpicFightMod.identifier(id + "_armor"), armor, AttributeModifier.Operation.ADD_VALUE), group);
			if (maxHp > 0.0D) b.add(Attributes.MAX_HEALTH, new AttributeModifier(EpicFightMod.identifier(id + "_hp"), maxHp, AttributeModifier.Operation.ADD_VALUE), group);
			if (atkDmg > 0.0D) b.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(EpicFightMod.identifier(id + "_atk"), atkDmg, AttributeModifier.Operation.ADD_VALUE), group);
			if (atkSpdPct > 0.0D) b.add(Attributes.ATTACK_SPEED, new AttributeModifier(EpicFightMod.identifier(id + "_aspd"), atkSpdPct, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), group);
			if (moveSpdPct > 0.0D) b.add(Attributes.MOVEMENT_SPEED, new AttributeModifier(EpicFightMod.identifier(id + "_spd"), moveSpdPct, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL), group);
			if (kbResist > 0.0D) b.add(Attributes.KNOCKBACK_RESISTANCE, new AttributeModifier(EpicFightMod.identifier(id + "_kb"), kbResist, AttributeModifier.Operation.ADD_VALUE), group);
			if (magicDmg > 0.0D) b.add(EpicFightAttributes.MAGIC_DAMAGE, new AttributeModifier(EpicFightMod.identifier(id + "_mag"), magicDmg, AttributeModifier.Operation.ADD_VALUE), group);
			if (spellPower > 0.0D) b.add(EpicFightAttributes.SPELL_POWER, new AttributeModifier(EpicFightMod.identifier(id + "_sp"), spellPower, AttributeModifier.Operation.ADD_VALUE), group);
			if (magicResist > 0.0D) b.add(EpicFightAttributes.MAGIC_RESISTANCE, new AttributeModifier(EpicFightMod.identifier(id + "_mres"), magicResist, AttributeModifier.Operation.ADD_VALUE), group);
			return new ArmorItem(material, type, new Item.Properties().rarity(rarity).durability(STARTER_DURABILITY).attributes(b.build()));
		});
	}
	public static final DeferredHolder<Item, MortisBowItem> MORTIS_BOW = REGISTRY.register("mortis", () ->
		new MortisBowItem(new Item.Properties().rarity(Rarity.EPIC).durability(4000).fireResistant().attributes(
			ItemAttributeModifiers.builder()
				.add(Attributes.ATTACK_DAMAGE, new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, 5.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.add(Attributes.ATTACK_SPEED, new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, -3.0D, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
				.build()
		))
	);

	// Skeleton Lv.1-5 Monster Drops (30% chance)
	public static final DeferredHolder<Item, Item> CRACKED_BONE = REGISTRY.register("cracked_bone", () ->
		new Item(new Item.Properties().rarity(Rarity.COMMON).stacksTo(64))
	);
	public static final DeferredHolder<Item, Item> BROKEN_ARROW = REGISTRY.register("broken_arrow", () ->
		new Item(new Item.Properties().rarity(Rarity.COMMON).stacksTo(64))
	);
	public static final DeferredHolder<Item, Item> TATTERED_CLOTH = REGISTRY.register("tattered_cloth", () ->
		new Item(new Item.Properties().rarity(Rarity.COMMON).stacksTo(64))
	);
}