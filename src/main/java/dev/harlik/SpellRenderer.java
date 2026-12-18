package dev.harlik;

import dev.harlik.api.RenderContext;
import dev.harlik.api.font.FontManager;
import dev.harlik.api.scale.Scale;
import dev.harlik.api.scissors.Scissors;
import dev.harlik.impl.batch.BatchManager;
import dev.harlik.impl.drag.DragManager;
import dev.harlik.impl.gpu.SpellFrame;
import dev.harlik.impl.gpu.SpellPipelines;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SpellRenderer implements ClientModInitializer {

	public static final String MOD_ID = "spell-renderer";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitializeClient() {
		ClientLifecycleEvents.CLIENT_STARTED.register(client -> SpellPipelines.precompileAll());
        FontManager.INSTANCE.init();
	}

	public static void renderFrame(RenderContext context) {
		Scale.INSTANCE.updateMatrix();
        Scissors.clear();
        DragManager.INSTANCE.beginFrame(context);
        DragManager.INSTANCE.update();

        context.fire();
        try (SpellFrame frame = SpellFrame.begin(context)) {
            BatchManager.INSTANCE.flushBatches(frame, Scale.INSTANCE.getMatrix());
        }
	}

    public static void on(RenderContext context, Runnable listener) {
        context.register(listener);
    }
}