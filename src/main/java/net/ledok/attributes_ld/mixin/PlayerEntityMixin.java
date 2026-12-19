package net.ledok.attributes_ld.mixin;

import net.ledok.attributes_ld.registry.AttributeRegistry;
import net.ledok.attributes_ld.util.AttributeVersion;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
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

    @Inject(method = "tick", at = @At("HEAD"))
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
        if (!net.ledok.attributes_ld.util.DevFlags.noSkip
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

    @Unique
    private void attributes_ld$update() {
        attributes_ld$updatePercentConverters();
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
            ResourceLocation targetId = AttributeRegistry.converterTarget(entry.getKey());
            if (targetId == null || !this.getAttributes().hasAttribute(entry.getValue())) {
                continue;
            }
            Holder<Attribute> target = BuiltInRegistries.ATTRIBUTE.getHolder(targetId).orElse(null);
            AttributeInstance instance = target == null ? null : this.getAttribute(target);
            if (instance == null) {
                continue;
            }
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("attributes_ld", entry.getKey());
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

    /** Runs the formula for every weapon attribute whose tag the stack is in. The off hand only gets the shield bonus. */
    @Unique
    private double attributes_ld$applyHand(ItemStack stack, double damage, boolean offHand) {
        if (stack.isEmpty()) {
            return damage;
        }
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
                damage = attributes_ld$formula(damage, instance, percent);
            }
        }
        return damage;
    }

    /**
     * Same formula as before: (damage * (1 + b) + a) * product(1 + t). b sums the weapon attribute's
     * ADD_MULTIPLIED_BASE modifiers (skill nodes, +5% = 0.05), a sums its ADD_VALUE ones as flat damage
     * (origin powers, e.g. +2 or -4), t are its ADD_MULTIPLIED_TOTAL ones. Raw modifiers are read, so negative
     * amounts work even though the attribute itself can't go below 0. The attribute's "_percent" twin (percent points,
     * 232 = +232%, carried by armor so Dungeon Difficulty can scale it) adds percent / 100 to b.
     */
    @Unique
    private static double attributes_ld$formula(double damage, AttributeInstance instance, double percent) {
        double a = 0.0;
        double b = percent / 100.0;
        double t = 1.0;
        for (AttributeModifier modifier : instance.getModifiers()) {
            switch (modifier.operation()) {
                case ADD_VALUE -> a += modifier.amount();
                case ADD_MULTIPLIED_BASE -> b += modifier.amount();
                case ADD_MULTIPLIED_TOTAL -> t *= 1.0 + modifier.amount();
            }
        }
        return (damage * (1.0 + b) + a) * t;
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
