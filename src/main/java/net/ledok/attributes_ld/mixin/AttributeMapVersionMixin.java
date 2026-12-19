package net.ledok.attributes_ld.mixin;

import net.ledok.attributes_ld.util.AttributeVersion;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every attribute instance reports its changes (modifier added or removed, base value set) to its map's
 * {@code onAttributeModified}; this counts them, so the player tick can skip its work while nothing changed.
 */
@Mixin(AttributeMap.class)
public abstract class AttributeMapVersionMixin implements AttributeVersion {
    @Unique
    private int attributes_ld$version;

    @Inject(method = "onAttributeModified", at = @At("HEAD"))
    private void attributes_ld$changed(AttributeInstance instance, CallbackInfo ci) {
        this.attributes_ld$version++;
    }

    @Override
    public int attributes_ld$version() {
        return this.attributes_ld$version;
    }
}
