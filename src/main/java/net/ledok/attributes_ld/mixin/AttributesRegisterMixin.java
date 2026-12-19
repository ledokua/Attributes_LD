package net.ledok.attributes_ld.mixin;

import net.ledok.attributes_ld.registry.AttributeRegistry;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Registers the weapon attributes together with vanilla's. The RPG Series class mods resolve the attributes named in
 * their equipment configs while they register their armor, which can run before this mod's own init; an attribute
 * that isn't registered yet is silently dropped from the armor (seen 2026-11-14: war_archer_weapon_damage missing on
 * Sentinel armor). Same approach as Eden_LD's AttributesRegisterMixin.
 */
@Mixin(Attributes.class)
public abstract class AttributesRegisterMixin {

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void attributes_ld$registerEarly(CallbackInfo ci) {
        AttributeRegistry.register();
    }
}
