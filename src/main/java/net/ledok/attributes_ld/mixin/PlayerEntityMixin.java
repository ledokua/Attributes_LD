package net.ledok.attributes_ld.mixin;

import net.ledok.attributes_ld.registry.AttributeRegistry;
import net.ledok.attributes_ld.util.AttributeVersion;
import net.ledok.attributes_ld.util.WeaponBonus;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Applies the weapon-type attributes to the player's attack damage.
 *
 * <p>The weapon in the main hand picks the weapon attributes (dagger, sword, warrior weapon, ...); the off hand only
 * counts for the shield bonus. The result goes onto attack damage as one ADD_MULTIPLIED_TOTAL modifier (final /
 * base - 1), so the final value is exactly the formula's result whatever other multipliers the player has (an
 * ADD_VALUE bonus got multiplied again by them). The modifier is only touched when its value changes, so the
 * attribute isn't re-synced to the client every tick. Runs on the server only.
 *
 * <p>It is also recomputed at the start of every server-side {@link Player#attack}: Better Combat's off-hand attack
 * swaps the hands for the duration of the hit (no tick runs in between), so the weapon in the main-hand slot at that
 * moment is the off-hand weapon and its own type bonus must apply (audit M4, 1.2.2).
 */
@Mixin(Player.class)
public abstract class PlayerEntityMixin extends LivingEntity {

    @Unique
    private static final ResourceLocation ATTRIBUTES_LD_MODIFIER_ID =
            ResourceLocation.fromNamespaceAndPath("attributes_ld", "final_bonus_damage");
    @Unique
    private static final String SHIELD_ATTRIBUTE = "shield_bonus";
    @Unique
    private static final double EPSILON = 1.0E-6;

    @Unique
    private static Map<TagKey<Item>, String> attributes_ld$weaponTagAttributes;
    @Unique
    private static final Logger ATTRIBUTES_LD_LOGGER = LoggerFactory.getLogger("attributes_ld");
    @Unique
    private static boolean attributes_ld$loggedNonFinite;

    protected PlayerEntityMixin(EntityType<? extends LivingEntity> entityType, Level world) {
        super(entityType, world);
    }

    /** A full recompute at least this often, even when nothing seems to have changed (config reloads, tag reloads). */
    @Unique
    private static final int FULL_EVERY_TICKS = 20;

    /** Attribute-map version, held items and tick of the last update ({@code version -1} = never). */
    @Unique
    private int attributes_ld$lastVersion = -1;
    @Unique
    private Item attributes_ld$lastMain;
    @Unique
    private Item attributes_ld$lastOff;
    @Unique
    private int attributes_ld$lastTick;

    /**
     * At RETURN (1.2.3, audit L4; was HEAD): by then LivingEntity.tick has applied the held items' own attribute modifiers
     * (detectEquipmentUpdates), so after a weapon swap the ratio uses the new weapon's base damage on the same tick.
     */
    @Inject(method = "tick", at = @At("RETURN"))
    private void attributes_ld$updateAttackDamageAttribute(CallbackInfo ci) {
        // Server only: the server syncs attack damage (with this modifier) to the client.
        if (this.level().isClientSide) {
            return;
        }
        // The result depends only on attribute values and on which items are held (weapon tags are per item), so
        // while neither changed, the modifiers are already right (live 2026-11-15: 0.46 ms/tick with 27 players).
        AttributeVersion map = (AttributeVersion) this.getAttributes();
        Item main = this.getMainHandItem().getItem();
        Item off = this.getOffhandItem().getItem();
        int age = this.tickCount - this.attributes_ld$lastTick;
        if (!(net.ledok.attributes_ld.util.DevFlags.ENABLED && net.ledok.attributes_ld.util.DevFlags.noSkip)
                && map.attributes_ld$version() == this.attributes_ld$lastVersion && main == this.attributes_ld$lastMain
                && off == this.attributes_ld$lastOff && age >= 0 && age < FULL_EVERY_TICKS) {
            return;
        }
        attributes_ld$update();
        // After our own changes, so they don't count as a change next tick.
        this.attributes_ld$lastVersion = map.attributes_ld$version();
        this.attributes_ld$lastMain = main;
        this.attributes_ld$lastOff = off;
        this.attributes_ld$lastTick = this.tickCount;
    }

    /**
     * Better Combat 2.4.0 runs an off-hand hit as: swap hand stacks and item modifiers, {@code player.attack(target)},
     * swap back. Recompute for whatever is in the main hand right now; if anything differs from the last update (the
     * swap), the next tick does a full update again for the real main hand.
     */
    @Inject(method = "attack", at = @At("HEAD"))
    private void attributes_ld$updateBeforeAttack(Entity target, CallbackInfo ci) {
        if (this.level().isClientSide) {
            return;
        }
        AttributeVersion map = (AttributeVersion) this.getAttributes();
        if (map.attributes_ld$version() == this.attributes_ld$lastVersion
                && this.getMainHandItem().getItem() == this.attributes_ld$lastMain
                && this.getOffhandItem().getItem() == this.attributes_ld$lastOff) {
            return; // same state as the last update: the modifier is already right
        }
        attributes_ld$updateAttackDamage();
        this.attributes_ld$lastVersion = -1; // force a full update on the next tick
    }

    @Unique
    private void attributes_ld$update() {
        attributes_ld$updatePercentConverters();
        attributes_ld$updateAttackDamage();
    }

    @Unique
    private void attributes_ld$updateAttackDamage() {
        if (attributes_ld$weaponTagAttributes == null) {
            attributes_ld$weaponTagAttributes = attributes_ld$buildWeaponTagAttributes();
        }
        AttributeInstance attackDamage = this.getAttribute(Attributes.ATTACK_DAMAGE);
        if (attackDamage == null) {
            return;
        }

        double base = attributes_ld$valueWithoutOwnModifier(attackDamage);
        double damage = attributes_ld$applyHand(this.getMainHandItem(), base, false);
        damage = attributes_ld$applyHand(this.getOffhandItem(), damage, true);

        // Wanted bonus as a fraction of the damage without our modifier (0 = no modifier).
        double wanted = base > EPSILON ? Math.max(0.0, damage) / base - 1.0 : 0.0;
        if (!Double.isFinite(wanted)) {
            // A NaN/infinite modifier from some mod (audit L2): don't write it, or attack damage becomes 0.
            if (!attributes_ld$loggedNonFinite) {
                attributes_ld$loggedNonFinite = true;
                ATTRIBUTES_LD_LOGGER.warn("Weapon bonus for {} is not a finite number (base {}, damage {}); "
                        + "a weapon attribute modifier is NaN or infinite. Bonus skipped (logged once).",
                        this.getName().getString(), base, damage);
            }
            wanted = 0.0;
        }
        AttributeModifier current = attackDamage.getModifier(ATTRIBUTES_LD_MODIFIER_ID);
        if (Math.abs(wanted) <= EPSILON) {
            if (current != null) {
                attackDamage.removeModifier(ATTRIBUTES_LD_MODIFIER_ID);
            }
            return;
        }
        if (current != null
                && current.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
                && Math.abs(current.amount() - wanted) <= EPSILON) {
            return; // unchanged: no update, no sync
        }
        attackDamage.removeModifier(ATTRIBUTES_LD_MODIFIER_ID);
        attackDamage.addTransientModifier(new AttributeModifier(
                ATTRIBUTES_LD_MODIFIER_ID, wanted, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    /**
     * Percent-point converters: attributes_ld:<name> with value v puts one transient ADD_MULTIPLIED_BASE modifier
     * (id attributes_ld:<name>, amount v / 100) on its target (ranged_weapon:damage, spell_power:<school>), removed at 0.
     * Only rewritten when the value changes, so the target isn't re-synced every tick.
     */
    @Unique
    private void attributes_ld$updatePercentConverters() {
        for (Map.Entry<String, Holder<Attribute>> entry : AttributeRegistry.getConverters().entrySet()) {
            Holder<Attribute> target = AttributeRegistry.converterTargetHolder(entry.getKey());
            if (target == null || !this.getAttributes().hasAttribute(entry.getValue())) {
                continue;
            }
            AttributeInstance instance = this.getAttribute(target);
            if (instance == null) {
                continue;
            }
            ResourceLocation id = AttributeRegistry.converterModifierId(entry.getKey());
            double wanted = this.getAttributeValue(entry.getValue()) / 100.0;
            AttributeModifier current = instance.getModifier(id);
            if (Math.abs(wanted) <= EPSILON) {
                if (current != null) {
                    instance.removeModifier(id);
                }
                continue;
            }
            if (current != null && current.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE
                    && Math.abs(current.amount() - wanted) <= EPSILON) {
                continue;
            }
            instance.removeModifier(id);
            instance.addTransientModifier(new AttributeModifier(id, wanted, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    /**
     * Sums the modifiers of every weapon attribute whose tag the stack is in and runs the formula once for the hand
     * (see {@link WeaponBonus}). The off hand only gets the shield bonus, applied on top of the main hand's result.
     */
    @Unique
    private double attributes_ld$applyHand(ItemStack stack, double damage, boolean offHand) {
        if (stack.isEmpty()) {
            return damage;
        }
        WeaponBonus bonus = new WeaponBonus();
        for (Map.Entry<TagKey<Item>, String> entry : attributes_ld$weaponTagAttributes.entrySet()) {
            boolean shield = SHIELD_ATTRIBUTE.equals(entry.getValue());
            if (shield != offHand || !stack.is(entry.getKey())) {
                continue;
            }
            Holder<Attribute> attribute = AttributeRegistry.get(entry.getValue()).orElse(null);
            AttributeInstance instance = attribute == null ? null : this.getAttribute(attribute);
            if (instance != null) {
                Holder<Attribute> twin = AttributeRegistry.percentTwin(entry.getValue()).orElse(null);
                double percent = twin != null && this.getAttributes().hasAttribute(twin) ? this.getAttributeValue(twin) : 0.0;
                attributes_ld$collect(bonus, instance, percent);
            }
        }
        return bonus.isEmpty() ? damage : bonus.apply(damage);
    }

    /**
     * Adds one weapon attribute to the hand's sum: its ADD_MULTIPLIED_BASE modifiers (skill nodes, +5% = 0.05) to b,
     * its ADD_VALUE ones as flat damage (origin powers, e.g. +2 or -4) to a, its ADD_MULTIPLIED_TOTAL ones to the
     * product t. Raw modifiers are read, so negative amounts work even though the attribute itself can't go below 0.
     * The attribute's "_percent" twin (percent points, 232 = +232%, carried by armor so Dungeon Difficulty can scale
     * it) adds percent / 100 to b.
     */
    @Unique
    private static void attributes_ld$collect(WeaponBonus bonus, AttributeInstance instance, double percent) {
        if (percent != 0.0) {
            bonus.addPercentPoints(percent);
        }
        for (AttributeModifier modifier : instance.getModifiers()) {
            switch (modifier.operation()) {
                case ADD_VALUE -> bonus.addFlat(modifier.amount());
                case ADD_MULTIPLIED_BASE -> bonus.addBase(modifier.amount());
                case ADD_MULTIPLIED_TOTAL -> bonus.addTotal(modifier.amount());
            }
        }
    }

    /** Attack damage as vanilla computes it, leaving out our own modifier. */
    @Unique
    private static double attributes_ld$valueWithoutOwnModifier(AttributeInstance instance) {
        double add = instance.getBaseValue();
        double base = 0.0;
        double total = 1.0;
        for (AttributeModifier modifier : instance.getModifiers()) {
            if (ATTRIBUTES_LD_MODIFIER_ID.equals(modifier.id())) {
                continue;
            }
            switch (modifier.operation()) {
                case ADD_VALUE -> add += modifier.amount();
                case ADD_MULTIPLIED_BASE -> base += modifier.amount();
                case ADD_MULTIPLIED_TOTAL -> total *= 1.0 + modifier.amount();
            }
        }
        double value = (add + add * base) * total;
        return instance.getAttribute().value().sanitizeValue(value);
    }

    @Unique
    private static Map<TagKey<Item>, String> attributes_ld$buildWeaponTagAttributes() {
        Map<TagKey<Item>, String> map = new LinkedHashMap<>();
        for (String attributeId : AttributeRegistry.getEnabledAttributes().keySet()) {
            String tagPath = attributes_ld$attributeToTagPath(attributeId);
            ResourceLocation location = ResourceLocation.fromNamespaceAndPath("attributes_ld", tagPath);
            map.put(TagKey.create(Registries.ITEM, location), attributeId);
        }
        return map;
    }

    @Unique
    private static String attributes_ld$attributeToTagPath(String attributeId) {
        if (attributeId.endsWith("_damage")) {
            return attributeId.substring(0, attributeId.length() - "_damage".length());
        }
        if (attributeId.endsWith("_bonus")) {
            return attributeId.substring(0, attributeId.length() - "_bonus".length());
        }
        return attributeId;
    }
}
