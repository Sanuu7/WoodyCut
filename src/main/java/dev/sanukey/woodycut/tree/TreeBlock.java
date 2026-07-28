package dev.sanukey.woodycut.tree;

/**
 * A single block scheduled for removal.
 *
 * <p>Raw coordinates are stored rather than {@code Block} handles: the felling
 * task spans several ticks, and re-resolving the block from the world right
 * before breaking it keeps everything correct even if the terrain changed in
 * the meantime.</p>
 */
public record TreeBlock(int x, int y, int z, boolean leaf) {

    public int horizontalDistanceSquared(int originX, int originZ) {
        int dx = x - originX;
        int dz = z - originZ;
        return (dx * dx) + (dz * dz);
    }
}
