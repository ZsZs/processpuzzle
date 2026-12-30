package com.processpuzzle.calendar.definition.usecases.outbound;

import java.util.List;

/** Supplies the starter catalogs installed in an organization without coupling calendar to starter persistence. */
@FunctionalInterface
public interface InstalledCalendarStarterLookupPort {

    /** @return installed starter ids, in stable order */
    List<String> installedStarterIds(String orgKey);

    /** @return organizations using this starter, in stable order */
    default List<String> organizationsUsingStarter(String starterId) {
        return List.of();
    }
}