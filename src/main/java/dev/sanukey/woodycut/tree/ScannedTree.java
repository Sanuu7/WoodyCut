package dev.sanukey.woodycut.tree;

import java.util.List;

/**
 * Result of a {@link TreeScanner} pass.
 *
 * @param status    outcome of the scan
 * @param species   derived species key of the trunk, e.g. {@code oak}
 * @param blocks    every block to remove, already ordered bottom-up for the fall animation
 * @param logCount  how many of {@link #blocks} are logs (these cost durability)
 * @param leafCount how many of {@link #blocks} are leaves / canopy (these are free)
 */
public record ScannedTree(
        Status status,
        String species,
        List<TreeBlock> blocks,
        int logCount,
        int leafCount
) {

    public enum Status {
        /** A tree was found and the whole thing fits within the configured limits. */
        OK,
        /** The shape failed the "is this actually a tree" checks. Break the single block only. */
        NOT_A_TREE,
        /**
         * More logs than {@code detection.max-logs}. The fell is refused outright rather than
         * done halfway - a partly felled tree leaving its crown floating is worse than no fell.
         */
        TOO_LARGE
    }

    private static final ScannedTree NOT_A_TREE = new ScannedTree(Status.NOT_A_TREE, "", List.of(), 0, 0);
    private static final ScannedTree TOO_LARGE = new ScannedTree(Status.TOO_LARGE, "", List.of(), 0, 0);

    public static ScannedTree notATree() {
        return NOT_A_TREE;
    }

    public static ScannedTree tooLarge() {
        return TOO_LARGE;
    }

    public boolean isFellable() {
        return status == Status.OK && !blocks.isEmpty();
    }
}
