package ru.progrevgoev.yasm.registry;

import net.minecraft.world.item.Item;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import ru.progrevgoev.yasm.Main;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS =
            DeferredRegister.createItems(Main.MOD_ID);

    public static final DeferredItem<DeferredSpawnEggItem> EXAMPLE_GIRL_SPAWN_EGG =
            ITEMS.register("example_girl_spawn_egg", () -> new DeferredSpawnEggItem(
                    ModEntities.EXAMPLE_GIRL, 0xE8C7A8, 0x6B4F8A, new Item.Properties()));

    private ModItems() {}
}
