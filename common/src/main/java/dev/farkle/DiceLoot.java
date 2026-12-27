package dev.farkle;

import dev.farkle.game.DieKind;
import dev.farkle.game.PouchKind;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

/** Dice and pouches in newly generated chests, each with one independent chance. */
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

    /** An empty pouch waits where it comes from, in chests without dice. */
    private record Bag(PouchKind kind, float chance) {
    }

    private static final Map<String, Bag> POUCHES = Map.of(
            "chests/woodland_mansion", new Bag(PouchKind.FOREST, .15f),
            "chests/underwater_ruin_big", new Bag(PouchKind.OCEAN, .1f),
            "chests/nether_bridge", new Bag(PouchKind.NETHER, .1f),
            "chests/end_city_treasure", new Bag(PouchKind.END, .1f));

    private DiceLoot() {
    }

    /** One of the dice that also lie in chests, the rare ones less often. The weighted die is not given away. */
    public static DieKind gift(Random random) {
        List<Find> finds = CHESTS.values().stream().filter(find -> find.kind() != DieKind.WEIGHTED)
                .sorted(Comparator.comparing(Find::kind)).toList();
        double left = random.nextDouble() * finds.stream().mapToDouble(Find::chance).sum();
        for (Find find : finds) if ((left -= find.chance()) < 0) return find.kind();
        return finds.getLast().kind();
    }

    public static void add(ResourceLocation id, Consumer<LootPool.Builder> append) {
        if (!id.getNamespace().equals("minecraft")) return;
        var die = CHESTS.get(id.getPath());
        if (die != null) add(FarkleMod.DICE.get(die.kind()), die.chance(), append);
        var bag = POUCHES.get(id.getPath());
        if (bag != null) add(FarkleMod.POUCHES.get(bag.kind()), bag.chance(), append);
    }

    private static void add(Item item, float usual, Consumer<LootPool.Builder> append) {
        float chance = FarkleConfig.get().chance(usual);
        if (chance <= 0) return;
        append.accept(LootPool.lootPool()
                .when(LootItemRandomChanceCondition.randomChance(chance)).add(LootItem.lootTableItem(item)));
    }
}
