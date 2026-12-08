package forge.deck;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import forge.game.GameFormat;
import forge.game.GameType;
import forge.gui.util.ListHeading;
import forge.model.FModel;
import forge.util.Localizer;

/** The entries of the Format dropdowns in the lobby and the deck editor. Each entry is a GameType, a GameFormat, a ListHeading or ARCHIVED. */
public final class FormatChoices {
    public static final List<GameType> COMMANDER_GAME_TYPES = List.of(
            GameType.Commander, GameType.Oathbreaker, GameType.Brawl, GameType.TinyLeaders, GameType.DuelCommander);
    public static final List<GameType> GENERATED_GAME_TYPES = List.of(GameType.MomirBasic, GameType.MoJhoSto);
    /** Game types that replace Constructed's deck rules. Only one of them can be applied at a time. */
    public static final List<GameType> FORMAT_GAME_TYPES = Stream.concat(
            COMMANDER_GAME_TYPES.stream(), GENERATED_GAME_TYPES.stream()).collect(Collectors.toList());
    /** Game types the lobby's Variants list applies on top of the format. Several can be applied at once. */
    public static final List<GameType> VARIANTS = List.of(
            GameType.Vanguard, GameType.Planechase, GameType.Archenemy, GameType.ArchenemyRumble, GameType.TwoHeadedGiant);

    /** The entry that opens the archived formats, which are too many to list. */
    public static final Object ARCHIVED = new Object() {
        @Override
        public String toString() {
            return Localizer.getInstance().getMessage("lblArchivedFormats") + "...";
        }
    };

    private FormatChoices() {
    }

    /**
     * Constructed, then the formats and game types of each format group that is on, under the group's heading:
     * Sanctioned, Commander, Community, and Variants for Momir Basic and MoJhoSto when generatedDecks. Custom
     * formats follow under their own heading. ARCHIVED comes last, when an archived group is on.
     */
    public static List<Object> get(final boolean generatedDecks) {
        final Localizer localizer = Localizer.getInstance();
        final Map<FormatGroup, List<Object>> groups = new EnumMap<>(FormatGroup.class);
        // Commander game types lead their group, ahead of formats such as Canadian Highlander
        groups.put(FormatGroup.COMMANDER, new ArrayList<>(COMMANDER_GAME_TYPES));
        final List<Object> custom = new ArrayList<>();
        for (final GameFormat format : FModel.getFormats().getOrderedList()) {
            // Archived formats open from ARCHIVED. Commander card pools are listed through their game types.
            if (format.getFormatType() == GameFormat.FormatType.ARCHIVED
                    || format.getFormatSubType() == GameFormat.FormatSubType.COMMANDER) {
                continue;
            }
            final FormatGroup group = FormatGroup.of(format);
            if (group == null) {
                custom.add(format);
            } else {
                groups.computeIfAbsent(group, g -> new ArrayList<>()).add(format);
            }
        }
        if (generatedDecks) {
            groups.computeIfAbsent(FormatGroup.VARIANTS, g -> new ArrayList<>()).addAll(GENERATED_GAME_TYPES);
        }

        final List<Object> choices = new ArrayList<>();
        choices.add(GameType.Constructed);
        groups.forEach((group, entries) -> {
            if (group.isEnabled()) {
                choices.add(new ListHeading(localizer.getMessage(group.getLabelKey())));
                choices.addAll(entries);
            }
        });
        if (!custom.isEmpty()) {
            choices.add(new ListHeading(localizer.getMessage("lblFormatGroupCustom")));
            choices.addAll(custom);
        }
        if (FormatGroup.isAnyArchivedEnabled()) {
            choices.add(new ListHeading(localizer.getMessage("lblArchived")));
            choices.add(ARCHIVED);
        }
        return choices;
    }

    /** The variants the lobby offers: those of VARIANTS, while the Variants group is on. */
    public static List<GameType> getOfferedVariants() {
        return VARIANTS.stream().filter(variant -> FormatGroup.isOffered(variant)).collect(Collectors.toList());
    }

    /**
     * The archived formats of each archived group that is on, under the group's heading, then a heading for each
     * folder their files are in, newest first in each folder. Formats in no folder follow under Other.
     */
    public static List<Object> getArchivedChoices() {
        final Localizer localizer = Localizer.getInstance();
        final Map<FormatGroup, Map<String, List<GameFormat>>> groups = new EnumMap<>(FormatGroup.class);
        for (final GameFormat format : FModel.getFormats().getArchivedList()) {
            // Extended always loads, so its group may be off
            if (!FormatGroup.isOffered(format)) {
                continue;
            }
            groups.computeIfAbsent(FormatGroup.of(format), g -> new TreeMap<>())
                    .computeIfAbsent(String.join(" / ", folderPath(format)), k -> new ArrayList<>()).add(format);
        }
        final List<Object> choices = new ArrayList<>();
        groups.forEach((group, folders) -> {
            choices.add(new ListHeading(localizer.getMessage(group.getLabelKey())));
            final List<GameFormat> unfiled = folders.remove("");
            folders.forEach((folder, formats) -> addFolder(choices, folder, formats));
            if (unfiled != null) {
                addFolder(choices, localizer.getMessage("lblOther"), unfiled);
            }
        });
        return choices;
    }

    private static void addFolder(final List<Object> choices, final String heading, final List<GameFormat> formats) {
        choices.add(new ListHeading(heading));
        formats.sort(Comparator.comparing(GameFormat::getEffectiveDate).reversed());
        choices.addAll(formats);
    }

    /** The format's folders, without a top folder named after a format type, such as Archived or Casual. */
    private static List<String> folderPath(final GameFormat format) {
        final List<String> path = new ArrayList<>(Arrays.asList(format.getFolder().split("/")));
        path.removeIf(String::isEmpty);
        if (!path.isEmpty() && Arrays.stream(GameFormat.FormatType.values()).anyMatch(t -> t.name().equalsIgnoreCase(path.get(0)))) {
            path.remove(0);
        }
        return path;
    }
}
