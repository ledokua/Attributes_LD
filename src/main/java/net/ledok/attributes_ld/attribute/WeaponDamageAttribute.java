package net.ledok.attributes_ld.attribute;

import net.minecraft.world.entity.ai.attributes.RangedAttribute;

/** A weapon damage attribute: works with the items in #attributes_ld:<name without _damage>. */
public class WeaponDamageAttribute extends RangedAttribute {
    public WeaponDamageAttribute(String name) {
        super("attribute.name.attributes_ld." + name, 0.0, 0.0, 10240.0);
        this.setSyncable(true);
    }
}
