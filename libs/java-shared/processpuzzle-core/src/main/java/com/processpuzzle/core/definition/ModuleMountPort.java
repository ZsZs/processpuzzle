package com.processpuzzle.core.definition;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Mounts the modules of an installed domain starter into the organization's application, and takes them out again.
 * Declared here, implemented by {@code base-app}, called by {@code base-starter-backend}: the starter feature knows
 * nothing of applications, and the application nothing of starters (business-starters design §11.3).
 *
 * <p>All calls write through the transaction they are called in and must not commit it, as a
 * {@link DefinitionImportParticipant} must not, so a dry run that rolls the install back rolls the mounts back too.
 * What is written is the application's <em>draft</em>; whether it is released at once is the implementation's rule
 * (business-starters design, decision 11a), and {@link MountOutcome#released()} says what it did.
 */
public interface ModuleMountPort {

    /**
     * Mounts the modules the hints name — modules the same install has just written — into the organization's
     * application: a mount, a sidenav entry and the launcher card the hint describes. A hint that cannot be honoured
     * (no application, the module is mounted already, the path is taken) is skipped and reported, never an error:
     * the modules are installed either way and the customer can mount them by hand.
     */
    MountOutcome mount(String orgKey, List<MountHint> hints);

    /**
     * Adds navigation entries introduced by a newer version to modules already mounted in the application's draft.
     * Existing entries are retained, and a mount or sidenav entry the customer removed is not recreated.
     */
    default MountOutcome refreshNavigation(String orgKey, List<MountHint> hints) {
        return MountOutcome.nothing();
    }

    /**
     * As {@link #refreshNavigation(String, List)}, and also brings the launcher card and the sidenav entry's landing route of
     * a mount up to date when they still are what {@code previousHints} — the hints of the version being upgraded from —
     * made. A card or route the customer changed is left as it is.
     */
    default MountOutcome refreshNavigation(String orgKey, List<MountHint> hints, List<MountHint> previousHints) {
        return refreshNavigation(orgKey, hints);
    }

    /** Removes the mounts of {@code moduleKeys}, with the sidenav entries made for them; keys not mounted are ignored. */
    MountOutcome unmount(String orgKey, Collection<String> moduleKeys);

    /**
     * A manifest's {@code mounts} entry.
     *
     * @param basePath where the module's routes go, a suggestion: a taken path skips the mount
     * @param nav      the sidenav entry; null for none
     * @param launcher the card of the application's launcher; null for none
     */
    record MountHint(String moduleKey, String basePath, Nav nav, Launcher launcher) {
    }

    /**
     * @param labelKey a text of the module's own translations, relative to its scope
     * @param children nested links below the mount's sidenav entry
     */
    record Nav(String icon, String labelKey, List<NavItem> children) {

        public Nav {
            children = children == null ? List.of() : List.copyOf(children);
        }

        public Nav(String icon, String labelKey) {
            this(icon, labelKey, List.of());
        }
    }

    /** A nested sidenav entry; its route and translation key are relative to the mounted module. */
    record NavItem(String id, String label, String labelKey, String icon, String routePath, List<NavItem> children) {

        public NavItem {
            children = children == null ? List.of() : List.copyOf(children);
        }
    }

    /**
     * @param image       an asset of the module, {@code module:<path>}
     * @param titleKey    texts of the module's own translations, relative to its scope
     * @param link        the module route the card opens, relative to the mount; the module's first route when null
     */
    record Launcher(String image, String titleKey, String subtitleKey, List<String> contentKeys, String link) {

        public Launcher {
            contentKeys = contentKeys == null ? List.of() : List.copyOf(contentKeys);
        }
    }

    /**
     * What a call did.
     *
     * @param done     the module keys mounted, refreshed, or unmounted
     * @param skipped  the module keys it did not touch, with the reason
     * @param released whether the application was released as well, because it was still the untouched default shell
     */
    record MountOutcome(List<String> done, Map<String, String> skipped, boolean released) {

        public MountOutcome {
            done = done == null ? List.of() : List.copyOf(done);
            skipped = skipped == null ? Map.of() : Map.copyOf(skipped);
        }

        public static MountOutcome nothing() {
            return new MountOutcome(List.of(), Map.of(), false);
        }
    }
}
