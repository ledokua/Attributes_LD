package net.ledok.attributes_ld.util;

/** On every AttributeMap: counts attribute changes (any modifier or base value), so unchanged maps can be skipped. */
public interface AttributeVersion {
    int attributes_ld$version();
}
