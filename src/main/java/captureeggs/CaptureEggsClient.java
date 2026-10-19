package captureeggs;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;

/** Client side: a thrown capture egg is drawn as its item, like an egg. */
public final class CaptureEggsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(CaptureEggs.CAPTURE_EGG_ENTITY, ThrownItemRenderer::new);
    }
}
