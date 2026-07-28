package dev.sanukey.woodycut.tree;

import dev.sanukey.woodycut.config.WoodyCutConfig;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Works out which blocks belong to the tree the player just cut into.
 *
 * <p>Rules, in order:</p>
 * <ol>
 *   <li>Nothing below the block that was broken is ever touched. Cut the base and the
 *       whole tree goes; cut halfway up and only the top half goes.</li>
 *   <li>Logs are flood filled through neighbours selected by {@code detection.log-connectivity}.
 *       The default of 18 covers faces and edges - enough for 2x2 dark oak trunks and jungle
 *       branches - while refusing to jump corner-to-corner, which is how two trees that merely
 *       brush against each other used to get treated as one.</li>
 *   <li>Optionally the fill is restricted to one wood species.</li>
 *   <li>The shape must be attached to enough <em>natural</em> foliage. Player placed
 *       leaves have {@code persistent=true} and are ignored, which is what stops log
 *       cabins and wooden bridges from being felled.</li>
 *   <li>Leaves still held up by a log we are <em>not</em> removing are left alone, so a
 *       neighbouring tree whose canopy overlaps ours keeps its foliage.</li>
 *   <li>If the trunk exceeds {@code detection.max-logs} the fell is refused outright. Felling
 *       part of a tree and leaving its crown floating is worse than not felling at all.</li>
 * </ol>
 */
public final class TreeScanner {

    /** How many times to look for stems buried inside the canopy before giving up. */
    private static final int MAX_RECLAIM_PASSES = 4;

    private final WoodyCutConfig config;

    public TreeScanner(WoodyCutConfig config) {
        this.config = config;
    }

    /**
     * @param origin     the log the player broke - still present in the world at this point
     * @param originType captured material of {@code origin}
     */
    public ScannedTree scan(Block origin, Material originType) {
        final World world = origin.getWorld();
        final String species = WoodTypes.speciesOf(originType);
        final int baseX = origin.getX();
        final int baseY = origin.getY();
        final int baseZ = origin.getZ();
        final int worldMax = world.getMaxHeight();
        final int maxRadius = config.maxRadius();
        final int maxHeight = config.maxHeight();
        final int maxLogs = config.maxLogs();
        final int logReach = connectivityReach();

        final Bounds bounds = new Bounds(baseX, baseY, baseZ, maxRadius, maxHeight, worldMax);
        final Set<Long> seen = new HashSet<>();
        final List<Block> logs = new ArrayList<>();
        final Deque<Block> queue = new ArrayDeque<>();

        seen.add(key(baseX, baseY, baseZ));
        queue.add(origin);

        // ---- 1. flood fill the trunk and branches -------------------------------
        if (!floodFillLogs(world, queue, seen, logs, species, bounds, logReach, maxLogs)) {
            return ScannedTree.tooLarge();
        }

        if (logs.size() + 1 < config.minLogs()) {
            return ScannedTree.notATree();
        }

        // ---- 1b. hand back anything belonging to a different trunk ---------------
        splitRivalTrunks(logs, origin, baseY, logReach);

        // ---- 2. prove this is a tree and not a build ----------------------------
        final List<Block> logSources = new ArrayList<>(logs.size() + 1);
        logSources.add(origin);
        logSources.addAll(logs);

        if (!hasEnoughNaturalFoliage(world, logSources)) {
            return ScannedTree.notATree();
        }

        // ---- 3. gather the canopy ----------------------------------------------
        final List<Block> canopy = new ArrayList<>();
        if (config.breakLeaves() && config.maxLeaves() > 0) {
            final Set<Long> canopySeen = new HashSet<>();
            gatherCanopy(world, logSources, canopy, canopySeen);

            // Huge fungi can leave a stem block entombed inside the cap, out of reach of the
            // trunk fill, which left the very top of a big fungus floating. Pull those in and
            // look for more canopy hanging off them.
            for (int pass = 0; pass < MAX_RECLAIM_PASSES; pass++) {
                List<Block> buried = findLogsEntombedInCanopy(world, canopy, seen, species, bounds);
                if (buried.isEmpty()) {
                    break;
                }
                Deque<Block> reclaimed = new ArrayDeque<>(buried);
                logs.addAll(buried);
                if (!floodFillLogs(world, reclaimed, seen, logs, species, bounds, logReach, maxLogs)) {
                    return ScannedTree.tooLarge();
                }
                logSources.clear();
                logSources.add(origin);
                logSources.addAll(logs);
                gatherCanopy(world, logSources, canopy, canopySeen);
            }

            // Ownership is settled last, once the log set is final. Running it earlier would
            // treat a not-yet-reclaimed stem as a rival tree and spare the cap around it.
            assignSharedCanopy(world, removalKeys(logSources), canopy);
        }

        // ---- 3b. mangrove roots ------------------------------------------------
        // The only thing allowed to reach below the cut, and only on request. A mangrove
        // without its root tangle is half a tree, so felling one takes the roots with it.
        if (config.breakRoots() && config.rootMaxDepth() > 0) {
            List<Block> roots = gatherRoots(world, logSources, baseX, baseY, baseZ,
                    Math.min(maxRadius, config.rootMaxRadius()));
            logs.addAll(roots);
        }

        // ---- 4. order bottom-up so the tree visibly collapses -------------------
        final List<TreeBlock> ordered = new ArrayList<>(logs.size() + canopy.size());
        for (Block log : logs) {
            ordered.add(new TreeBlock(log.getX(), log.getY(), log.getZ(), false));
        }
        for (Block leaf : canopy) {
            ordered.add(new TreeBlock(leaf.getX(), leaf.getY(), leaf.getZ(), true));
        }

        Comparator<TreeBlock> order = Comparator
                .<TreeBlock>comparingInt(TreeBlock::y)
                .thenComparingInt(block -> block.leaf() ? 1 : 0)
                .thenComparingInt(block -> block.horizontalDistanceSquared(baseX, baseZ));
        ordered.sort(order);

        return new ScannedTree(ScannedTree.Status.OK, species, List.copyOf(ordered),
                logs.size(), canopy.size());
    }

    /**
     * Collects the root tangle hanging off a mangrove.
     *
     * <p>Roots are the one exception to "nothing below the cut is ever touched", because a
     * mangrove trunk taken without its roots leaves an obvious mess. They are flood filled from
     * the logs and bounded by {@code root-max-depth} below the cut, so the search cannot run
     * away along a root mat that spans half a swamp.</p>
     *
     * <p>The visited set is seeded with the log positions only. It must not reuse the log
     * fill's set: that fill examines - and rejects, for not being a log - every root at or
     * above the cut, so consulting it here used to make exactly those roots unreachable.
     * Mangrove root mats routinely rise above the block that was broken.</p>
     */
    private List<Block> gatherRoots(World world, List<Block> logSources,
                                    int baseX, int baseY, int baseZ, int maxRadius) {
        final int floor = baseY - config.rootMaxDepth();
        final int worldMin = world.getMinHeight();
        final List<Block> roots = new ArrayList<>();
        final Deque<Block> queue = new ArrayDeque<>(logSources);
        final Set<Long> rootSeen = removalKeys(logSources);

        while (!queue.isEmpty()) {
            Block current = queue.poll();
            int cx = current.getX();
            int cy = current.getY();
            int cz = current.getZ();

            for (int[] dir : neighbourOffsets(3)) {
                int nx = cx + dir[0];
                int ny = cy + dir[1];
                int nz = cz + dir[2];

                if (ny < floor || ny < worldMin) {
                    continue;
                }
                if (Math.abs(nx - baseX) > maxRadius || Math.abs(nz - baseZ) > maxRadius) {
                    continue;
                }
                long nk = key(nx, ny, nz);
                if (!rootSeen.add(nk)) {
                    continue;
                }
                if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                    continue;
                }

                Block neighbour = world.getBlockAt(nx, ny, nz);
                if (!WoodTypes.isRoot(neighbour.getType())) {
                    continue;
                }
                roots.add(neighbour);
                queue.add(neighbour);
            }
        }
        return roots;
    }

    /** Max Manhattan distance of an accepted neighbour offset, from the connectivity setting. */
    private int connectivityReach() {
        return switch (config.logConnectivity()) {
            case 6 -> 1;
            case 26 -> 3;
            default -> 2;
        };
    }

    /**
     * Separates two trees whose branches touch.
     *
     * <p>Trees growing close together - mangroves in a swamp especially, but also dark oaks in
     * a roofed forest - interlock their branches, and a plain flood fill happily walks from one
     * trunk into the other and fells both.</p>
     *
     * <p>The giveaway is that each tree stands on its own trunk, and a trunk is a vertical
     * thing. Every log is grouped by column, and columns are linked only when they physically
     * touch: face-adjacent in x/z with logs at most one block apart in y. Corner-to-corner
     * contact is deliberately not a link - it is the one contact a leaning trunk never needs,
     * and exactly how two neighbouring mangroves end up touching. Each resulting component is
     * one tree's worth of wood; a 2x2 trunk or a leaning trunk still resolves to a single
     * component, because those always step sideways through face-adjacent columns.</p>
     *
     * <p>A component without the origin that clearly stands on its own trunk - a stacked
     * column reaching into the {@code trunk-band-height} base band - is a rival tree and is
     * handed back whole. Anything else is a detached fragment (a branch tip that only
     * corner-touches its own tree) and goes to whichever trunk's wood is nearer, ties
     * staying with the rival: a stray log left standing decays into sticks, a stripped
     * neighbour does not grow back.</p>
     *
     * <p>This replaces the earlier approach of restricting log connectivity, which did stop
     * trees merging but also starved dark oak and mangrove of the diagonal steps their real
     * branches need - which is why their crowns were being left behind.</p>
     */
    private void splitRivalTrunks(List<Block> logs, Block origin, int baseY, int logReach) {
        if (!config.respectSurvivingLogs() || logs.isEmpty()) {
            return;
        }

        final int bandTop = baseY + config.trunkBandHeight();
        final Map<Long, Block> logByKey = new HashMap<>((logs.size() + 1) * 2);
        logByKey.put(key(origin.getX(), origin.getY(), origin.getZ()), origin);
        for (Block log : logs) {
            logByKey.put(key(log.getX(), log.getY(), log.getZ()), log);
        }

        // Group every log by vertical column.
        final Map<Long, List<Block>> byColumn = new HashMap<>();
        for (Block log : logByKey.values()) {
            byColumn.computeIfAbsent(columnKey(log.getX(), log.getZ()), k -> new ArrayList<>()).add(log);
        }

        // Union-find over the columns: each finished component is one tree's worth of wood.
        final Map<Long, Long> parent = new HashMap<>();
        for (Long column : byColumn.keySet()) {
            parent.put(column, column);
        }
        for (Map.Entry<Long, List<Block>> entry : byColumn.entrySet()) {
            int cx = (int) (entry.getKey() >> 32);
            int cz = (int) (long) entry.getKey();
            for (int[] dir : HORIZONTAL) {
                long other = columnKey(cx + dir[0], cz + dir[1]);
                List<Block> otherLogs = byColumn.get(other);
                if (otherLogs != null && columnsTouch(entry.getValue(), otherLogs)) {
                    union(parent, entry.getKey(), other);
                }
            }
        }

        final long ourRoot = find(parent, columnKey(origin.getX(), origin.getZ()));

        // A rival component is one that clearly stands on its own trunk: a column of at
        // least two logs reaching down into the base band.
        final Set<Long> rivalRoots = new HashSet<>();
        for (Map.Entry<Long, List<Block>> entry : byColumn.entrySet()) {
            long root = find(parent, entry.getKey());
            if (root == ourRoot || entry.getValue().size() < 2) {
                continue;
            }
            int minY = Integer.MAX_VALUE;
            for (Block log : entry.getValue()) {
                minY = Math.min(minY, log.getY());
            }
            if (minY <= bandTop) {
                rivalRoots.add(root);
            }
        }

        if (rivalRoots.isEmpty()) {
            return;
        }

        // Seeds for the fragment assignment: every log of each side's settled wood.
        final Set<Long> ourLogs = new HashSet<>();
        final Set<Long> rivalLogs = new HashSet<>();
        for (Map.Entry<Long, List<Block>> entry : byColumn.entrySet()) {
            long root = find(parent, entry.getKey());
            Set<Long> sink = (root == ourRoot) ? ourLogs : (rivalRoots.contains(root) ? rivalLogs : null);
            if (sink != null) {
                for (Block log : entry.getValue()) {
                    sink.add(key(log.getX(), log.getY(), log.getZ()));
                }
            }
        }

        final Map<Long, Integer> distOurs = logDistances(ourLogs, logByKey, logReach);
        final Map<Long, Integer> distTheirs = logDistances(rivalLogs, logByKey, logReach);

        logs.removeIf(log -> {
            long columnRoot = find(parent, columnKey(log.getX(), log.getZ()));
            if (columnRoot == ourRoot) {
                return false; // our own tree
            }
            if (rivalRoots.contains(columnRoot)) {
                return true; // a neighbouring tree, trunk and branches
            }
            // Detached fragment: felled only if it is strictly nearer to us than to a rival.
            long k = key(log.getX(), log.getY(), log.getZ());
            Integer ours = distOurs.get(k);
            Integer theirs = distTheirs.get(k);
            return ours == null || (theirs != null && theirs <= ours);
        });
    }

    /** Two columns touch when any of their logs sit at most one block apart vertically. */
    private static boolean columnsTouch(List<Block> a, List<Block> b) {
        for (Block x : a) {
            for (Block y : b) {
                if (Math.abs(x.getY() - y.getY()) <= 1) {
                    return true;
                }
            }
        }
        return false;
    }

    private static long find(Map<Long, Long> parent, long column) {
        long root = column;
        while (parent.get(root) != root) {
            root = parent.get(root);
        }
        while (parent.get(column) != column) {
            long next = parent.get(column);
            parent.put(column, root);
            column = next;
        }
        return root;
    }

    private static void union(Map<Long, Long> parent, long a, long b) {
        long ra = find(parent, a);
        long rb = find(parent, b);
        if (ra != rb) {
            parent.put(ra, rb);
        }
    }

    /** The four horizontal directions, used to walk from one trunk column to the next. */
    private static final int[][] HORIZONTAL = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** Packs a horizontal column position into a long, sign-safe for negative coordinates. */
    private static long columnKey(int x, int z) {
        return ((long) x << 32) | (z & 0xffffffffL);
    }

    /** Breadth-first distance from a set of seed logs, walking only through logs. */
    private Map<Long, Integer> logDistances(Set<Long> seeds, Map<Long, Block> logByKey, int logReach) {
        Map<Long, Integer> distance = new HashMap<>();
        Deque<Long> queue = new ArrayDeque<>();
        for (Long seed : seeds) {
            distance.put(seed, 0);
            queue.add(seed);
        }

        while (!queue.isEmpty()) {
            long current = queue.poll();
            int next = distance.get(current) + 1;
            Block block = logByKey.get(current);
            if (block == null) {
                continue;
            }
            for (int[] dir : neighbourOffsets(logReach)) {
                long nk = key(block.getX() + dir[0], block.getY() + dir[1], block.getZ() + dir[2]);
                if (logByKey.containsKey(nk) && !distance.containsKey(nk)) {
                    distance.put(nk, next);
                    queue.add(nk);
                }
            }
        }
        return distance;
    }

    private static final int[][][] OFFSET_CACHE = new int[4][][];

    private static int[][] neighbourOffsets(int reach) {
        if (OFFSET_CACHE[reach] == null) {
            List<int[]> out = new ArrayList<>(26);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) <= reach) {
                            out.add(new int[]{dx, dy, dz});
                        }
                    }
                }
            }
            OFFSET_CACHE[reach] = out.toArray(new int[0][]);
        }
        return OFFSET_CACHE[reach];
    }

    private static Set<Long> removalKeys(List<Block> logs) {
        Set<Long> keys = new HashSet<>(logs.size() * 2);
        for (Block log : logs) {
            keys.add(key(log.getX(), log.getY(), log.getZ()));
        }
        return keys;
    }

    /** The search box a fell is allowed to touch. */
    private record Bounds(int baseX, int baseY, int baseZ, int maxRadius, int maxHeight, int worldMax) {

        boolean contains(int x, int y, int z) {
            return y >= baseY
                    && y < worldMax
                    && y - baseY <= maxHeight
                    && Math.abs(x - baseX) <= maxRadius
                    && Math.abs(z - baseZ) <= maxRadius;
        }
    }

    /**
     * Flood fills logs out of {@code queue}.
     *
     * @return false if the trunk went over {@code maxLogs}, in which case the caller refuses the fell
     */
    private boolean floodFillLogs(World world,
                                  Deque<Block> queue,
                                  Set<Long> seen,
                                  List<Block> logs,
                                  String species,
                                  Bounds bounds,
                                  int logReach,
                                  int maxLogs) {
        while (!queue.isEmpty()) {
            Block current = queue.poll();
            int cx = current.getX();
            int cy = current.getY();
            int cz = current.getZ();

            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > logReach) {
                            continue;
                        }

                        int nx = cx + dx;
                        int ny = cy + dy;
                        int nz = cz + dz;

                        if (!bounds.contains(nx, ny, nz)) {
                            continue;
                        }
                        if (!seen.add(key(nx, ny, nz))) {
                            continue;
                        }
                        if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                            continue;
                        }

                        Block neighbour = world.getBlockAt(nx, ny, nz);
                        if (!isFellableLog(neighbour.getType(), species)) {
                            continue;
                        }

                        logs.add(neighbour);
                        queue.add(neighbour);

                        // +1 accounts for the origin, which vanilla breaks for us.
                        if (logs.size() + 1 > maxLogs) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    /**
     * Finds logs the trunk fill could not reach that are completely entombed in our canopy.
     *
     * <p>This exists for huge fungi, which can leave a stem block sealed inside the wart cap
     * with no face-connected route back to the trunk.</p>
     *
     * <p>"Entombed" means every one of the six orthogonal neighbours is canopy we are already
     * taking. That strictness is the whole point. A looser test - "touches our canopy" - finds
     * a neighbouring tree's trunk wherever two crowns overlap and quietly fells it too. A real
     * second trunk always has at least one neighbour that is another log or open air, so it
     * fails this test; a sealed stem fragment is the only thing that passes.</p>
     */
    private List<Block> findLogsEntombedInCanopy(World world,
                                                 List<Block> canopy,
                                                 Set<Long> seen,
                                                 String species,
                                                 Bounds bounds) {
        final Set<Long> canopyKeys = new HashSet<>(canopy.size() * 2);
        for (Block leaf : canopy) {
            canopyKeys.add(key(leaf.getX(), leaf.getY(), leaf.getZ()));
        }

        final List<Block> found = new ArrayList<>();
        final Set<Long> examined = new HashSet<>();

        for (Block leaf : canopy) {
            int cx = leaf.getX();
            int cy = leaf.getY();
            int cz = leaf.getZ();
            for (int[] dir : ORTHOGONAL) {
                int nx = cx + dir[0];
                int ny = cy + dir[1];
                int nz = cz + dir[2];
                long nk = key(nx, ny, nz);

                if (!bounds.contains(nx, ny, nz) || seen.contains(nk) || !examined.add(nk)) {
                    continue;
                }
                if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                    continue;
                }

                Block candidate = world.getBlockAt(nx, ny, nz);
                if (!isFellableLog(candidate.getType(), species)) {
                    continue;
                }
                if (!isEntombed(nx, ny, nz, canopyKeys)) {
                    continue;
                }

                seen.add(nk);
                found.add(candidate);
            }
        }
        return found;
    }

    private boolean isEntombed(int x, int y, int z, Set<Long> canopyKeys) {
        for (int[] dir : ORTHOGONAL) {
            if (!canopyKeys.contains(key(x + dir[0], y + dir[1], z + dir[2]))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Breadth-first walk outward from the logs, one canopy ring per depth level.
     *
     * <p>Expansion travels through anything that counts as foliage, while only blocks this
     * configuration is willing to break end up in {@code out}. That distinction matters in the
     * nether: shroomlight is embedded throughout a fungus cap, and if the walk could not pass
     * through it the wart blocks on the far side were never found, leaving the top of the cap
     * behind.</p>
     */
    private void gatherCanopy(World world, List<Block> logSources, List<Block> out, Set<Long> seen) {
        final int maxLeaves = config.maxLeaves();
        final int maxDepth = config.leafSearchDepth();

        List<Block> frontier = new ArrayList<>();
        for (Block log : logSources) {
            addCanopyNeighbours(world, log, seen, frontier);
        }

        int depth = 1;
        while (!frontier.isEmpty() && depth <= maxDepth) {
            List<Block> next = new ArrayList<>();
            for (Block block : frontier) {
                if (out.size() >= maxLeaves) {
                    return;
                }
                if (isBreakableCanopy(block)) {
                    out.add(block);
                }
                if (depth < maxDepth) {
                    addCanopyNeighbours(world, block, seen, next);
                }
            }
            frontier = next;
            depth++;
        }
    }

    /** The six orthogonal directions - the same ones vanilla uses to propagate leaf distance. */
    private static final int[][] ORTHOGONAL = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    /**
     * Gives every overlapping leaf back to whichever tree it actually belongs to.
     *
     * <p>When two crowns grow into each other the naive answer - "delete every leaf connected
     * to my logs" - strips the neighbour bare and leaves a lone trunk to chop by hand. The
     * equally naive opposite - "keep anything a surviving log could hold up" - spares almost
     * the entire shared canopy and leaves our own tree's leaves hanging in the air.</p>
     *
     * <p>So we measure both. Two breadth-first passes compute, for each candidate leaf, its
     * leaf-path distance to the logs we are removing and to any log that will still be
     * standing. A leaf falls only if it is strictly closer to our tree. Ties and unreachable
     * cases are resolved in favour of leaving the leaf alone, which keeps the failure mode on
     * the safe side: a few extra leaves that vanilla will decay by itself, rather than a
     * neighbour's tree pulled apart.</p>
     *
     * <p>Distances propagate orthogonally, exactly as vanilla's {@code distance} block state
     * does. Propagating diagonally would let support leap roughly 1.7x further per step and
     * spare far too much.</p>
     */
    private void assignSharedCanopy(World world, Set<Long> removalLogs, List<Block> candidates) {
        if (!config.respectSurvivingLogs() || candidates.isEmpty()) {
            return;
        }

        final Map<Long, Block> byKey = new HashMap<>(candidates.size() * 2);
        for (Block leaf : candidates) {
            byKey.put(key(leaf.getX(), leaf.getY(), leaf.getZ()), leaf);
        }

        final Map<Long, Integer> distanceToOurs = leafDistances(world, byKey, removalLogs, true);
        final Map<Long, Integer> distanceToOthers = leafDistances(world, byKey, removalLogs, false);

        candidates.removeIf(leaf -> {
            long k = key(leaf.getX(), leaf.getY(), leaf.getZ());
            Integer theirs = distanceToOthers.get(k);
            if (theirs == null) {
                return false; // nothing else holds it up, so it comes down with us
            }
            Integer ours = distanceToOurs.get(k);
            return ours == null || theirs <= ours; // closer to a tree that is staying: leave it
        });
    }

    /**
     * Multi-source BFS over the candidate leaves.
     *
     * @param fromRemovedLogs true to measure distance to the logs this fell removes,
     *                        false to measure distance to logs that will still be standing
     * @return leaf key to distance, for every leaf reachable within the configured depth
     */
    private Map<Long, Integer> leafDistances(World world,
                                             Map<Long, Block> byKey,
                                             Set<Long> removalLogs,
                                             boolean fromRemovedLogs) {
        final int maxDepth = config.leafSearchDepth();
        final int worldMax = world.getMaxHeight();
        final int worldMin = world.getMinHeight();
        final Map<Long, Integer> distance = new HashMap<>();
        List<Block> frontier = new ArrayList<>();

        for (Block leaf : byKey.values()) {
            int cx = leaf.getX();
            int cy = leaf.getY();
            int cz = leaf.getZ();
            boolean seeded = false;

            for (int[] dir : ORTHOGONAL) {
                int nx = cx + dir[0];
                int ny = cy + dir[1];
                int nz = cz + dir[2];
                if (ny < worldMin || ny >= worldMax) {
                    continue;
                }
                boolean ours = removalLogs.contains(key(nx, ny, nz));
                if (ours != fromRemovedLogs) {
                    continue;
                }
                if (!ours) {
                    if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                        continue;
                    }
                    if (!isAnyLog(world.getBlockAt(nx, ny, nz).getType())) {
                        continue;
                    }
                }
                seeded = true;
                break;
            }

            if (seeded) {
                distance.put(key(cx, cy, cz), 1);
                frontier.add(leaf);
            }
        }

        int depth = 1;
        while (!frontier.isEmpty() && depth < maxDepth) {
            List<Block> next = new ArrayList<>();
            for (Block leaf : frontier) {
                int cx = leaf.getX();
                int cy = leaf.getY();
                int cz = leaf.getZ();
                for (int[] dir : ORTHOGONAL) {
                    long nk = key(cx + dir[0], cy + dir[1], cz + dir[2]);
                    Block neighbour = byKey.get(nk);
                    if (neighbour != null && !distance.containsKey(nk)) {
                        distance.put(nk, depth + 1);
                        next.add(neighbour);
                    }
                }
            }
            frontier = next;
            depth++;
        }
        return distance;
    }

    /**
     * Cheap early-exit check used to reject player builds. Deliberately independent of
     * the "which canopy blocks do we break" settings so that, for example, a crimson
     * fungus still validates when nether wart breaking is switched off.
     */
    private boolean hasEnoughNaturalFoliage(World world, List<Block> logSources) {
        final int required = config.minLeaves();
        if (required <= 0) {
            return true;
        }

        final int worldMax = world.getMaxHeight();
        final int worldMin = world.getMinHeight();
        final Set<Long> counted = new HashSet<>();
        int found = 0;

        for (Block log : logSources) {
            int cx = log.getX();
            int cy = log.getY();
            int cz = log.getZ();

            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) {
                            continue;
                        }
                        int nx = cx + dx;
                        int ny = cy + dy;
                        int nz = cz + dz;

                        if (ny < worldMin || ny >= worldMax) {
                            continue;
                        }
                        if (!counted.add(key(nx, ny, nz))) {
                            continue;
                        }
                        if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                            continue;
                        }

                        if (isNaturalFoliage(world.getBlockAt(nx, ny, nz))) {
                            found++;
                            if (found >= required) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    private void addCanopyNeighbours(World world, Block from, Set<Long> seen, List<Block> out) {
        final int worldMax = world.getMaxHeight();
        final int worldMin = world.getMinHeight();
        int cx = from.getX();
        int cy = from.getY();
        int cz = from.getZ();

        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) {
                        continue;
                    }
                    int nx = cx + dx;
                    int ny = cy + dy;
                    int nz = cz + dz;

                    if (ny < worldMin || ny >= worldMax) {
                        continue;
                    }
                    if (!seen.add(key(nx, ny, nz))) {
                        continue;
                    }
                    if (!world.isChunkLoaded(nx >> 4, nz >> 4)) {
                        continue;
                    }

                    Block neighbour = world.getBlockAt(nx, ny, nz);
                    if (isTraversableCanopy(neighbour)) {
                        out.add(neighbour);
                    }
                }
            }
        }
    }

    /**
     * Anything that counts as foliage for the purpose of walking through a crown, regardless of
     * whether this configuration will actually break it.
     */
    private boolean isTraversableCanopy(Block block) {
        Material type = block.getType();

        if (WoodTypes.isVanillaLeaf(type)) {
            return isNaturalLeaf(block);
        }
        return WoodTypes.isNetherWart(type)
                || WoodTypes.isShroomlight(type)
                || WoodTypes.isMushroomCap(type);
    }

    /** True if breaking this material should be able to start a fell. */
    public boolean canStartFell(Material type) {
        return isFellableLog(type, WoodTypes.speciesOf(type));
    }

    private boolean isAnyLog(Material type) {
        return WoodTypes.isVanillaLog(type)
                || WoodTypes.isMushroomStem(type)
                || config.extraLogMaterials().contains(type);
    }

    private boolean isFellableLog(Material type, String species) {
        if (config.excludedLogMaterials().contains(type)) {
            return false;
        }

        boolean candidate = WoodTypes.isVanillaLog(type)
                || config.extraLogMaterials().contains(type)
                || (config.includeHugeMushrooms() && WoodTypes.isMushroomStem(type));

        if (!candidate) {
            return false;
        }
        if (!config.sameSpeciesOnly()) {
            return true;
        }
        return WoodTypes.speciesOf(type).equals(species);
    }

    /** Canopy blocks this configuration is willing to remove. */
    private boolean isBreakableCanopy(Block block) {
        Material type = block.getType();

        if (WoodTypes.isVanillaLeaf(type)) {
            return isNaturalLeaf(block);
        }
        if (config.includeHugeMushrooms() && WoodTypes.isMushroomCap(type)) {
            return true;
        }
        if (config.includeNetherFungiCanopy() && WoodTypes.isNetherWart(type)) {
            return true;
        }
        return config.includeShroomlight() && WoodTypes.isShroomlight(type);
    }

    /** Canopy blocks that count as evidence of a real tree, regardless of break settings. */
    private boolean isNaturalFoliage(Block block) {
        Material type = block.getType();

        if (WoodTypes.isVanillaLeaf(type)) {
            return isNaturalLeaf(block);
        }
        return WoodTypes.isNetherWart(type)
                || WoodTypes.isShroomlight(type)
                || (config.includeHugeMushrooms() && WoodTypes.isMushroomCap(type));
    }

    /**
     * Leaves generated by a tree have {@code persistent=false} and decay on their own.
     * Leaves a player placed have {@code persistent=true}, which is our strongest signal
     * that we are looking at a build rather than a tree.
     */
    private boolean isNaturalLeaf(Block block) {
        if (!config.requireNaturalLeaves()) {
            return true;
        }
        BlockData data = block.getBlockData();
        if (data instanceof Leaves leaves) {
            return !leaves.isPersistent();
        }
        // Leaf-tagged blocks without the persistent property (none in vanilla today).
        return true;
    }

    /** Packs a block position into a long using Minecraft's 26/12/26 bit layout. */
    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38)
                | ((long) (z & 0x3FFFFFF) << 12)
                | (y & 0xFFFL);
    }
}
