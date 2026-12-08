package forge.deck;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import forge.game.GameFormat;
import forge.game.GameFormat.FormatSubType;
import forge.game.GameFormat.FormatType;
import forge.game.GameType;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;

/**
 * The groups of formats a player can turn on or off in the preferences. The first four decide which formats and
 * variants Forge offers. The archived groups also decide which archived format files are loaded at startup.
 */
public enum FormatGroup {
    SANCTIONED(FPref.FORMATS_SANCTIONED, "lblSanctioned"),
    COMMANDER(FPref.FORMATS_COMMANDER, "lblCommander"),
    COMMUNITY(FPref.FORMATS_COMMUNITY, "lblCommunity"),
    VARIANTS(FPref.FORMATS_VARIANTS, "lblVariants"),
    ARCHIVED_BLOCK(FPref.FORMATS_ARCHIVED_BLOCK, "cbFormatsArchivedBlock"),
    ARCHIVED_PAST(FPref.FORMATS_ARCHIVED_PAST, "cbFormatsArchivedPast"),
    ARCHIVED_ARENA(FPref.FORMATS_ARCHIVED_ARENA, "cbFormatsArchivedArena");

    /** Folders of archived Arena formats, under Archived in the formats folder. */
    private static final Set<String> ARENA_FOLDERS = Set.of("Alchemy", "Arena Standard", "Historic", "Timeless");
    /** Highlander formats such as Canadian Highlander play 100-card singleton decks, like the commander formats. */
    private static final int HIGHLANDER_DECK_SIZE = 100;

    private final FPref pref;
    /** The group's heading in the Format dropdowns and the archived formats picker. */
    private final String labelKey;

    FormatGroup(final FPref pref, final String labelKey) {
        this.pref = pref;
        this.labelKey = labelKey;
    }

    public FPref getPref() {
        return pref;
    }

    public String getLabelKey() {
        return labelKey;
    }

    /** Past ban lists are off while the groups of their formats are, Community for Pauper and Sanctioned for the rest. */
    public boolean isEnabled() {
        if (this == ARCHIVED_PAST && !SANCTIONED.isEnabled() && !COMMUNITY.isEnabled()) {
            return false;
        }
        return FModel.getPreferences().getPrefBoolean(pref);
    }

    public boolean isArchived() {
        return this == ARCHIVED_BLOCK || this == ARCHIVED_PAST || this == ARCHIVED_ARENA;
    }

    /**
     * The formats and game types the group offers, by name, for its note in the preferences. Empty for an archived
     * group, whose formats may not be loaded and are too many to list.
     */
    public List<String> getMemberNames() {
        final List<String> names = new ArrayList<>();
        if (isArchived()) {
            return names;
        }
        for (final GameFormat format : FModel.getFormats().getOrderedList()) {
            if (of(format) == this) {
                names.add(format.getName());
            }
        }
        for (final GameType type : GameType.values()) {
            if (of(type) == this && names.stream().noneMatch(type.toString()::equalsIgnoreCase)) {
                names.add(type.toString());
            }
        }
        return names;
    }

    /** The group of a format, or null for a custom format, which is always offered. */
    public static FormatGroup of(final GameFormat format) {
        final FormatType type = format.getFormatType();
        if (type == FormatType.ARCHIVED) {
            return ofArchivedFolder(format.getFolder());
        }
        if (format.getFormatSubType() == FormatSubType.PAUPER) {
            return COMMUNITY;
        }
        if (type == FormatType.SANCTIONED || type == FormatType.DIGITAL) {
            return SANCTIONED;
        }
        if (format.getFormatSubType() == FormatSubType.COMMANDER || isHighlander(format)) {
            return COMMANDER;
        }
        if (type == FormatType.CASUAL) {
            return COMMUNITY;
        }
        return null;
    }

    /** The group of a game type, or null for one that is always offered, such as Constructed. */
    public static FormatGroup of(final GameType type) {
        if (FormatChoices.COMMANDER_GAME_TYPES.contains(type)) {
            return COMMANDER;
        }
        if (FormatChoices.VARIANTS.contains(type) || FormatChoices.GENERATED_GAME_TYPES.contains(type)) {
            return VARIANTS;
        }
        return null;
    }

    /**
     * The group of a deck chooser's deck type, such as Random Pauper Archetype Decks or Commander Decks, or null for
     * one tied to no format, such as the player's own Constructed decks.
     */
    public static FormatGroup of(final DeckType type) {
        return switch (type) {
            case COMMANDER_DECK, RANDOM_COMMANDER_DECK, RANDOM_CARDGEN_COMMANDER_DECK, OATHBREAKER_DECK,
                 TINY_LEADERS_DECK, BRAWL_DECK, PRECON_COMMANDER_DECK, NET_COMMANDER_DECK,
                 NET_ARCHIVE_COMMANDER_DECK -> COMMANDER;
            case SCHEME_DECK, PLANAR_DECK -> VARIANTS;
            case STANDARD_CARDGEN_DECK, PIONEER_CARDGEN_DECK, HISTORIC_CARDGEN_DECK, MODERN_CARDGEN_DECK,
                 LEGACY_CARDGEN_DECK, VINTAGE_CARDGEN_DECK, STANDARD_COLOR_DECK, MODERN_COLOR_DECK,
                 NET_ARCHIVE_STANDARD_DECK, NET_ARCHIVE_PIONEER_DECK, NET_ARCHIVE_MODERN_DECK,
                 NET_ARCHIVE_LEGACY_DECK, NET_ARCHIVE_VINTAGE_DECK -> SANCTIONED;
            case PAUPER_CARDGEN_DECK, PAUPER_COLOR_DECK, NET_ARCHIVE_PAUPER_DECK -> COMMUNITY;
            case NET_ARCHIVE_BLOCK_DECK -> ARCHIVED_BLOCK;
            default -> null;
        };
    }

    /**
     * The archived group of a format file's folder, relative to the formats folder, such as Block or
     * Archived/Standard. Known before the file is read, so it can decide whether the file is loaded.
     */
    public static FormatGroup ofArchivedFolder(final String folder) {
        final List<String> path = Arrays.asList(folder.split("/"));
        if (path.contains("Block")) {
            return ARCHIVED_BLOCK;
        }
        if (path.stream().anyMatch(ARENA_FOLDERS::contains)) {
            return ARCHIVED_ARENA;
        }
        return ARCHIVED_PAST;
    }

    /**
     * Whether the archived formats in a folder are offered: their group is on and, for past ban lists, the group of
     * their format too, Community for Pauper and Sanctioned for the rest.
     */
    public static boolean isArchivedFolderOffered(final String folder) {
        final FormatGroup group = ofArchivedFolder(folder);
        if (group != ARCHIVED_PAST) {
            return group.isEnabled();
        }
        final FormatGroup formatGroup = Arrays.asList(folder.split("/")).contains("Pauper") ? COMMUNITY : SANCTIONED;
        return group.isEnabled() && formatGroup.isEnabled();
    }

    /** True when any archived group is on, so the archived formats picker has something to offer. */
    public static boolean isAnyArchivedEnabled() {
        return Arrays.stream(values()).anyMatch(group -> group.isArchived() && group.isEnabled());
    }

    /** The formats in the list that are offered, in the list's order. */
    public static List<GameFormat> offered(final Iterable<GameFormat> formats) {
        final List<GameFormat> result = new ArrayList<>();
        for (final GameFormat format : formats) {
            if (isOffered(format)) {
                result.add(format);
            }
        }
        return result;
    }

    /**
     * The offered formats in the list, or the whole list when none is offered, for game modes such as quests that
     * stay available and need a format to pick.
     */
    public static List<GameFormat> offeredOrAll(final Iterable<GameFormat> formats) {
        final List<GameFormat> result = offered(formats);
        if (!result.isEmpty()) {
            return result;
        }
        formats.forEach(result::add);
        return result;
    }

    public static boolean isOffered(final GameFormat format) {
        if (format.getFormatType() == FormatType.ARCHIVED) {
            return isArchivedFolderOffered(format.getFolder());
        }
        final FormatGroup group = of(format);
        return group == null || group.isEnabled();
    }

    public static boolean isOffered(final GameType type) {
        final FormatGroup group = of(type);
        return group == null || group.isEnabled();
    }

    public static boolean isOffered(final DeckType type) {
        final FormatGroup group = of(type);
        return group == null || group.isEnabled();
    }

    private static boolean isHighlander(final GameFormat format) {
        final GameFormat.DeckRules rules = format.getDeckRules();
        return rules.singleton() && rules.minMainDeckSize() >= HIGHLANDER_DECK_SIZE;
    }
}
