package dev.sanukey.woodycut.tree;

import org.bukkit.Material;
import org.bukkit.Tag;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Material classification helpers.
 *
 * <p>Everything here is driven by vanilla block tags ({@code minecraft:logs},
 * {@code minecraft:leaves}, {@code minecraft:axes}) plus a purely string based
 * species derivation. That means wood types added by future Minecraft versions
 * are picked up automatically without touching this class.</p>
 */
public final class WoodTypes {

    /** Cache for {@link #speciesOf(Material)} - materials are a fixed enum, so this never grows unbounded. */
    private static final Map<Material, String> SPECIES_CACHE = new EnumMap<>(Material.class);

    /** Suffixes stripped when deriving a species, longest-first so "_hyphae" wins over "_ae". */
    private static final String[] SUFFIXES = {
            "_hyphae", "_leaves", "_roots", "_stem", "_wood", "_block", "_log"
    };

    /** Prefixes stripped when deriving a species. */
    private static final String[] PREFIXES = {
            "stripped_", "muddy_", "flowering_"
    };

    /** Huge mushroom parts, which do not follow the normal wood naming scheme. */
    private static final Set<Material> MUSHROOM_STEMS = EnumSet.of(Material.MUSHROOM_STEM);

    private static final Set<Material> MUSHROOM_CAPS = EnumSet.of(
            Material.BROWN_MUSHROOM_BLOCK,
            Material.RED_MUSHROOM_BLOCK
    );

    /** The "canopy" of a nether fungus - these never decay in vanilla, but they are the fungus' foliage. */
    private static final Set<Material> NETHER_WARTS = EnumSet.of(
            Material.NETHER_WART_BLOCK,
            Material.WARPED_WART_BLOCK
    );

    /** Mangrove root blocks. Not in the vanilla logs tag, so they need handling of their own. */
    private static final Set<Material> ROOTS = EnumSet.of(
            Material.MANGROVE_ROOTS,
            Material.MUDDY_MANGROVE_ROOTS
    );

    public static final String MUSHROOM_SPECIES = "huge_mushroom";

    private WoodTypes() {
    }

    public static boolean isVanillaLog(Material material) {
        return Tag.LOGS.isTagged(material);
    }

    public static boolean isVanillaLeaf(Material material) {
        return Tag.LEAVES.isTagged(material);
    }

    public static boolean isAxe(Material material) {
        return Tag.ITEMS_AXES.isTagged(material);
    }

    public static boolean isMushroomStem(Material material) {
        return MUSHROOM_STEMS.contains(material);
    }

    public static boolean isMushroomCap(Material material) {
        return MUSHROOM_CAPS.contains(material);
    }

    public static boolean isNetherWart(Material material) {
        return NETHER_WARTS.contains(material);
    }

    public static boolean isShroomlight(Material material) {
        return material == Material.SHROOMLIGHT;
    }

    public static boolean isRoot(Material material) {
        return ROOTS.contains(material);
    }

    /**
     * Derives a species key from a material name.
     *
     * <pre>
     *   OAK_LOG                 -&gt; oak
     *   STRIPPED_DARK_OAK_WOOD  -&gt; dark_oak
     *   CRIMSON_HYPHAE          -&gt; crimson
     *   PALE_OAK_LOG            -&gt; pale_oak
     *   MUDDY_MANGROVE_ROOTS    -&gt; mangrove
     *   BAMBOO_BLOCK            -&gt; bamboo
     *   MUSHROOM_STEM           -&gt; huge_mushroom (special cased)
     * </pre>
     */
    public static String speciesOf(Material material) {
        String cached = SPECIES_CACHE.get(material);
        if (cached != null) {
            return cached;
        }

        String species;
        if (isMushroomStem(material) || isMushroomCap(material)) {
            species = MUSHROOM_SPECIES;
        } else {
            String name = material.name().toLowerCase(Locale.ROOT);
            for (String prefix : PREFIXES) {
                if (name.startsWith(prefix)) {
                    name = name.substring(prefix.length());
                }
            }
            for (String suffix : SUFFIXES) {
                if (name.endsWith(suffix)) {
                    name = name.substring(0, name.length() - suffix.length());
                    break;
                }
            }
            species = name;
        }

        SPECIES_CACHE.put(material, species);
        return species;
    }
}
