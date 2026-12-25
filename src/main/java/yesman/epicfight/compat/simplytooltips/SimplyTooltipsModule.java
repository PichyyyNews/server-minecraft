package yesman.epicfight.compat.simplytooltips;

import net.neoforged.bus.api.IEventBus;
import yesman.epicfight.compat.ICompatModule;

public class SimplyTooltipsModule implements ICompatModule {
    @Override
    public void onModEventBus(IEventBus eventBus) {

    }

    @Override
    public void onGameEventBus(IEventBus eventBus) {

    }

    @Override
    public void onModEventBusClient(IEventBus eventBus) {

    }

    @Override
    public void onGameEventBusClient(IEventBus eventBus) {

    }

    public static void registerTooltipProvider() {
        net.sweenus.simplytooltips.api.TooltipProviderRegistry.register(new EpicFightTooltipProvider(), 2);
    }
}
