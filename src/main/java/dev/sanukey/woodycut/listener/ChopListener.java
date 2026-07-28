package dev.sanukey.woodycut.listener;

import dev.sanukey.woodycut.fell.FellingService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

/**
 * Entry point for the whole plugin.
 *
 * <p>MONITOR + {@code ignoreCancelled} is deliberate: by the time we run, every
 * protection plugin has had its say on the block the player actually hit. If they
 * were not allowed to break that block, we never start a fell. We also never modify
 * the event itself, which is the contract for listening at MONITOR.</p>
 */
public final class ChopListener implements Listener {

    private final FellingService fellingService;

    public ChopListener(FellingService fellingService) {
        this.fellingService = fellingService;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        // Ignore the synthetic events we fire for the rest of the tree.
        if (FellingService.isInternalBreak()) {
            return;
        }
        fellingService.handleChop(event.getPlayer(), event.getBlock());
    }
}
