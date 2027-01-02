package yesman.epicfight.world.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Admin Polygon Zone Wand (Creative mode only).
 * - Right-click a block: add a polygon corner (P1 -> P2 -> P3 -> ...)
 * - Shift + Right-click (or Right-click air): open MMO Zone Editor GUI
 */
public class ZoneWandItem extends Item {
    public ZoneWandItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player p = ctx.getPlayer();
        if (p == null || !p.isCreative()) return InteractionResult.PASS;

        if (ctx.getLevel().isClientSide()) {
            if (p.isShiftKeyDown()) {
                openEditorClient();
            } else {
                yesman.epicfight.client.zone.MmoZoneClientCache.addDraftVertex(ctx.getClickedPos());
                int n = yesman.epicfight.client.zone.MmoZoneClientCache.DRAFT_VERTICES.size();
                p.displayClientMessage(
                        Component.literal("Added corner P" + n + " (" + ctx.getClickedPos().toShortString() + ") • Shift+Right-click to edit/save")
                                .withStyle(ChatFormatting.AQUA),
                        true
                );
            }
        }
        return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide());
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack stack = p.getItemInHand(hand);
        if (!p.isCreative()) return InteractionResultHolder.pass(stack);
        if (level.isClientSide()) {
            openEditorClient();
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    private static void openEditorClient() {
        net.minecraft.client.Minecraft.getInstance().setScreen(new yesman.epicfight.client.gui.screen.MmoZoneEditorScreen());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Admin Polygon Zone Tool (Creative)").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("Right-click block: Add corner (P1, P2, P3...)").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Right-click air / Shift+Click: Open Editor").withStyle(ChatFormatting.GRAY));
    }
}
