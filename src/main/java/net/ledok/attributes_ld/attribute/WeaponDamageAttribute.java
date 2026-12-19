package net.ledok.attributes_ld.attribute;

import net.minecraft.world.entity.ai.attributes.RangedAttribute;

/**
 * A weapon damage attribute (and {@code shield_bonus}): works with the items in #attributes_ld:<name without _damage>.
 *
 * <p>Modifier container only (audit L1): the weapon formula reads the raw modifiers (ADD_MULTIPLIED_BASE = %,
 * ADD_VALUE = flat damage, ADD_MULTIPLIED_TOTAL = multiplier), not {@code getValue()}. The base value (0) and the
 * clamp (0..10240) are not used, so the number vanilla shows for the attribute (e.g. 0 for a +5% node) is not the
 * bonus, and {@code /attribute ... base set} does nothing. 1.2.3 and later: the 16 per-weapon copies of this class
 * were merged into this one (same translation keys and ranges).
 */
public class WeaponDamageAttribute extends RangedAttribute {
    public WeaponDamageAttribute(String name) {
        super("attribute.name.attributes_ld." + name, 0.0, 0.0, 10240.0);
        this.setSyncable(true);
    }
}
