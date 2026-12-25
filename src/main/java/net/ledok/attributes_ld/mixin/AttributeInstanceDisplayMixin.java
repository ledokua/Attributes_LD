package net.ledok.attributes_ld.mixin;

import net.ledok.attributes_ld.attribute.WeaponDamageAttribute;
import net.ledok.attributes_ld.util.WeaponBonus;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/**
 * Audit L1 (1.2.4), display only: the value of a weapon attribute ({@link WeaponDamageAttribute}) is the real percent
 * bonus its modifiers give, as a fraction ({@link WeaponBonus#percentPart()}: a +5% skill node shows 0.05, -30% shows
 * -0.3, +10% and x1.15 show 0.265). Vanilla would give {@code (0 + flat) * (1 + Σb) * Π(1 + t)}, which is 0 for any
 * percent-only bonus, so Kev's attribute panel showed 0. Flat bonuses are not in the value (they are listed per
 * modifier in the panel's tooltip). The damage formula reads the raw modifiers and never this value, so damage is the
 * same as in 1.2.3; saved data and the sync packet carry the base value and modifiers only, not the value.
 */
@Mixin(AttributeInstance.class)
public abstract class AttributeInstanceDisplayMixin {
    @Shadow
    public abstract Holder<Attribute> getAttribute();

    @Shadow
    public abstract Set<AttributeModifier> getModifiers();

    @Inject(method = "calculateValue", at = @At("HEAD"), cancellable = true)
    private void attributes_ld$weaponDisplayValue(CallbackInfoReturnable<Double> cir) {
        if (!(this.getAttribute().value() instanceof WeaponDamageAttribute)) {
            return;
        }
        WeaponBonus bonus = new WeaponBonus();
        for (AttributeModifier modifier : this.getModifiers()) {
            switch (modifier.operation()) {
                case ADD_VALUE -> bonus.addFlat(modifier.amount());
                case ADD_MULTIPLIED_BASE -> bonus.addBase(modifier.amount());
                case ADD_MULTIPLIED_TOTAL -> bonus.addTotal(modifier.amount());
            }
        }
        double value = bonus.percentPart();
        cir.setReturnValue(Double.isFinite(value) ? value : 0.0);
    }
}
