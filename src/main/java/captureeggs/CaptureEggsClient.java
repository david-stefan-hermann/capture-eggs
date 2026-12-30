package captureeggs;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;

/** Client side: a thrown capture egg is drawn as its item, like an egg. */
public final class CaptureEggsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, CaptureEggs.CAPTURE_EGG_ENTITY,
                ThrownItemRenderer::new);
    }
}
