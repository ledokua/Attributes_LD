package net.ledok.attributes_ld.attribute;

import net.minecraft.world.entity.ai.attributes.RangedAttribute;

/** A percent-point attribute (232 = +232%), carried on items as ADD_VALUE so Dungeon Difficulty can scale it. */
public class PercentAttribute extends RangedAttribute {
    public PercentAttribute(String name) {
        super("attribute.name.attributes_ld." + name, 0.0, 0.0, 100000.0);
        this.setSyncable(true);
    }
}
