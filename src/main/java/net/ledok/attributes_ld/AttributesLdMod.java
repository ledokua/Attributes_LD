package net.ledok.attributes_ld;

import net.fabricmc.api.ModInitializer;
import net.ledok.attributes_ld.registry.AttributeRegistry;

public class AttributesLdMod implements ModInitializer {

    @Override
    public void onInitialize() {
        AttributeRegistry.register();
        // The player's attributes come from PlayerDefaultAttributesMixin (Player.createAttributes); 1.2.3 dropped
        // the extra FabricDefaultAttributeRegistry override (audit L3).
        if (net.ledok.attributes_ld.util.DevFlags.ENABLED) {
            // Dev only: dev/ is not in the release jar (build.gradle), so load it by name (audit L5).
            try {
                Class.forName("net.ledok.attributes_ld.dev.SkipSelfTest").getMethod("register").invoke(null);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("attributes_ld.skipTest set, but the dev self-test isn't in this jar", e);
            }
        }
    }
}
