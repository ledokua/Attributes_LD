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
        if (!Boolean.getBoolean("attributes_ld.skipTest")) {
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
