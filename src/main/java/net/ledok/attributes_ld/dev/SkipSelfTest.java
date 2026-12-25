package net.ledok.attributes_ld.dev;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.ledok.attributes_ld.registry.AttributeRegistry;
import net.ledok.attributes_ld.util.DevFlags;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dev only ({@code -Dattributes_ld.skipTest=true}): a fake player's attack damage must follow weapon and attribute
 * changes on the very next tick with the 1.2.1 skip; then times 20,000 ticks with and without the skip.
 */
public final class SkipSelfTest {
    private static final Logger LOG = LoggerFactory.getLogger("Attributes_LD test");

    private SkipSelfTest() {
    }

    public static void register() {
        if (!DevFlags.ENABLED) {
            return;
        }
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            FakePlayer player = FakePlayer.get(server.overworld());
            Holder<Attribute> sword = AttributeRegistry.get("sword_damage").orElseThrow();
            int fails = 0;
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            fails += step(player, "iron sword");
            player.getAttribute(sword).addTransientModifier(new AttributeModifier(
                    ResourceLocation.fromNamespaceAndPath("attributes_ld", "test"), 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
            fails += step(player, "sword +50%");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            fails += step(player, "stick");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            fails += step(player, "iron sword again");
            player.getAttribute(sword).removeModifier(ResourceLocation.fromNamespaceAndPath("attributes_ld", "test"));
            fails += step(player, "modifier removed");
            player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(3.0);
            fails += step(player, "base damage 3");
            fails += auditChecks(player);
            LOG.info("[skipTest] {}", fails == 0 ? "PASS" : fails + " FAILED");
            for (int round = 0; round < 2; round++) {
                for (boolean noSkip : new boolean[] {true, false}) {
                    DevFlags.noSkip = noSkip;
                    long t0 = System.nanoTime();
                    for (int i = 0; i < 20000; i++) {
                        player.doTick();
                    }
                    LOG.info("[skipTest] {}: 20000 player ticks in {} ms", noSkip ? "every tick (1.2.0)" : "skip (1.2.1)",
                            (System.nanoTime() - t0) / 1_000_000);
                }
            }
            DevFlags.noSkip = false;
            server.halt(false);
        });
    }

    /**
     * 1.2.2: M3 (an iron sword is in sword, warrior_weapon and tundra_hunter_weapon: +10% in each = +30%, not 1.1^3)
     * and M4 (Better Combat off-hand hit: hands swapped around player.attack, no tick in between).
     */
    private static int auditChecks(FakePlayer player) {
        int fails = 0;
        Holder<Attribute> sword = AttributeRegistry.get("sword_damage").orElseThrow();
        player.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(1.0);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        for (String name : new String[] {"sword_damage", "warrior_weapon_damage", "tundra_hunter_weapon_damage"}) {
            player.getAttribute(AttributeRegistry.get(name).orElseThrow()).addTransientModifier(new AttributeModifier(
                    ResourceLocation.fromNamespaceAndPath("attributes_ld", "audit"), 0.1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
        player.doTick();
        player.doTick();
        fails += expect(player, "M3 iron sword, +10% x3 tags", 0.3);
        for (String name : new String[] {"warrior_weapon_damage", "tundra_hunter_weapon_damage"}) {
            player.getAttribute(AttributeRegistry.get(name).orElseThrow())
                    .removeModifier(ResourceLocation.fromNamespaceAndPath("attributes_ld", "audit"));
        }
        player.getAttribute(AttributeRegistry.get("axe_damage").orElseThrow()).addTransientModifier(new AttributeModifier(
                ResourceLocation.fromNamespaceAndPath("attributes_ld", "audit"), 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.IRON_AXE));
        player.doTick();
        player.doTick();
        fails += expect(player, "M4 main sword +10%, off axe +50%: main", 0.1);
        // What Better Combat's swapHandAttributes does for an off-hand hit (stacks only; enough for the bonus).
        var inventory = player.getInventory();
        ItemStack main = inventory.items.get(inventory.selected);
        ItemStack off = inventory.offhand.get(0);
        inventory.items.set(inventory.selected, off);
        inventory.offhand.set(0, main);
        net.minecraft.world.entity.animal.Pig pig = net.minecraft.world.entity.EntityType.PIG.create(player.level());
        player.attack(pig);
        fails += expect(player, "M4 during the off-hand (axe) hit", 0.5);
        inventory.items.set(inventory.selected, main);
        inventory.offhand.set(0, off);
        player.doTick();
        fails += expect(player, "M4 next tick, back to the sword", 0.1);
        // L4 (1.2.3): a flat bonus after a weapon swap must use the new weapon's damage on the same tick.
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        player.getAttribute(sword).addTransientModifier(new AttributeModifier(
                ResourceLocation.fromNamespaceAndPath("attributes_ld", "audit_flat"), 2.0, AttributeModifier.Operation.ADD_VALUE));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        player.doTick();
        player.doTick();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        player.doTick();
        // iron sword: 1 + 5 = 6; +10% sword node and +2 flat: 6 * 1.1 + 2 = 8.6 -> bonus 8.6 / 6 - 1
        fails += expect(player, "L4 same tick after swapping to the sword", 8.6 / 6.0 - 1.0);
        fails += displayChecks(player);
        return fails;
    }

    /**
     * L1 (1.2.4): the shown value of a weapon attribute is its real percent; the damage bonus stays what 1.2.3 gives.
     * Runs after the L4 state: iron sword (6 damage), sword_damage +10% and +2 flat.
     */
    private static int displayChecks(FakePlayer player) {
        int fails = 0;
        Holder<Attribute> sword = AttributeRegistry.get("sword_damage").orElseThrow();
        Holder<Attribute> axe = AttributeRegistry.get("axe_damage").orElseThrow();
        Holder<Attribute> dagger = AttributeRegistry.get("dagger_damage").orElseThrow();
        fails += shown(player, sword, "mixed +10% and +2 flat", 0.1);
        fails += shown(player, axe, "percent +50%", 0.5);
        player.getAttribute(dagger).addTransientModifier(new AttributeModifier(
                ResourceLocation.fromNamespaceAndPath("attributes_ld", "audit_neg"), -0.3, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        fails += shown(player, dagger, "negative -30%", -0.3);
        player.getAttribute(dagger).removeModifier(ResourceLocation.fromNamespaceAndPath("attributes_ld", "audit_neg"));
        player.getAttribute(dagger).addTransientModifier(new AttributeModifier(
                ResourceLocation.fromNamespaceAndPath("attributes_ld", "audit_flat"), 2.0, AttributeModifier.Operation.ADD_VALUE));
        fails += shown(player, dagger, "flat only +2", 0.0);
        player.getAttribute(dagger).removeModifier(ResourceLocation.fromNamespaceAndPath("attributes_ld", "audit_flat"));
        fails += shown(player, dagger, "no modifiers", 0.0);
        player.getAttribute(sword).addTransientModifier(new AttributeModifier(
                ResourceLocation.fromNamespaceAndPath("attributes_ld", "audit_total"), 0.15, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        fails += shown(player, sword, "mixed +10%, x1.15, +2 flat", 1.1 * 1.15 - 1.0);
        player.doTick();
        // damage unchanged from 1.2.3: (6 * 1.1 + 2) * 1.15 = 9.89 -> bonus 9.89 / 6 - 1
        fails += expect(player, "L1 damage with the shown value changed", (6.0 * 1.1 + 2.0) * 1.15 / 6.0 - 1.0);
        player.getAttribute(sword).removeModifier(ResourceLocation.fromNamespaceAndPath("attributes_ld", "audit_total"));
        player.doTick();
        fails += expect(player, "L1 damage back to the L4 value", 8.6 / 6.0 - 1.0);
        return fails;
    }

    private static int shown(FakePlayer player, Holder<Attribute> attribute, String label, double wanted) {
        double value = player.getAttributeValue(attribute);
        boolean ok = Math.abs(value - wanted) < 1.0E-6;
        LOG.info("[skipTest] L1 shown value, {}: {} (want {}) {}", label, value, wanted, ok ? "OK" : "MISMATCH");
        return ok ? 0 : 1;
    }

    private static int expect(FakePlayer player, String label, double wanted) {
        AttributeModifier modifier = player.getAttribute(Attributes.ATTACK_DAMAGE)
                .getModifier(ResourceLocation.fromNamespaceAndPath("attributes_ld", "final_bonus_damage"));
        double amount = modifier == null ? 0.0 : modifier.amount();
        boolean ok = Math.abs(amount - wanted) < 1.0E-6;
        LOG.info("[skipTest] {}: bonus {} (want {}) {}", label, amount, wanted, ok ? "OK" : "MISMATCH");
        return ok ? 0 : 1;
    }

    /** One tick with the skip, then the value a forced recompute gives: they must match. */
    private static int step(FakePlayer player, String label) {
        player.doTick();
        double skipped = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        DevFlags.noSkip = true;
        player.doTick();
        DevFlags.noSkip = false;
        double full = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        boolean ok = Math.abs(skipped - full) < 1.0E-9;
        LOG.info("[skipTest] {}: attack damage {} (full recompute {}) {}", label, skipped, full, ok ? "OK" : "MISMATCH");
        return ok ? 0 : 1;
    }
}
