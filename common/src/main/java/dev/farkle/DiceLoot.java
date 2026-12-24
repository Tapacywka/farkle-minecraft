package dev.farkle;

import dev.farkle.game.DieKind;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;

import java.util.Map;
import java.util.function.Consumer;

/** Dice in newly generated chests, each with one independent chance. */
public final class DiceLoot {
    private record Find(DieKind kind, float chance) {
    }

    private static final Map<String, Find> CHESTS = Map.of(
            "chests/abandoned_mineshaft", new Find(DieKind.EVEN, .15f),
            "chests/simple_dungeon", new Find(DieKind.ODD, .15f),
            "chests/shipwreck_treasure", new Find(DieKind.LUCKY, .1f),
            "chests/buried_treasure", new Find(DieKind.FAVOURABLE, .08f),
            "chests/desert_pyramid", new Find(DieKind.PIE, .02f),
            "chests/ancient_city", new Find(DieKind.WEIGHTED, .005f));

    private DiceLoot() {
    }

    public static void add(ResourceLocation id, Consumer<LootPool.Builder> append) {
        if (!id.getNamespace().equals("minecraft")) return;
        var find = CHESTS.get(id.getPath());
        float chance = find == null ? 0 : FarkleConfig.get().chance(find.chance());
        if (chance <= 0) return;
        append.accept(LootPool.lootPool()
                .when(LootItemRandomChanceCondition.randomChance(chance))
                .add(LootItem.lootTableItem(FarkleMod.DICE.get(find.kind()))));
    }
}
