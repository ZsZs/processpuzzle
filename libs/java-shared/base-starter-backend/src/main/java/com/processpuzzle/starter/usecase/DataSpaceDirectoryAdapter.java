package com.processpuzzle.starter.usecase;

import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import com.processpuzzle.core.tenancy.PlatformCommon;
import com.processpuzzle.starter.domain.DataSpaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Membership of a common is what an organization has installed: it is a member of the common of each starter it
 * installed that has one. Nothing is stored for it beyond the starter's own record. Every organization is also a
 * member of the {@link PlatformCommon}, which is not derived from a starter.
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DataSpaceDirectoryAdapter implements DataSpaceDirectory {

    private final DataSpaceRepository dataSpaces;

    /** The common of each installed starter that has one, plus the platform common, by key; a common is not a member of itself. */
    @Override
    public Set<String> commonsOf(String orgKey) {
        Set<String> commons = dataSpaces.findCommonKeysOf(orgKey).stream()
                .filter(common -> !common.equals(orgKey))
                .collect(Collectors.toCollection(TreeSet::new));
        if (!PlatformCommon.KEY.equals(orgKey)) {
            commons.add(PlatformCommon.KEY);
        }
        return new LinkedHashSet<>(commons);
    }

    @Override
    public boolean isCommon(String orgKey) {
        return PlatformCommon.KEY.equals(orgKey) || dataSpaces.existsById(orgKey);
    }

    @Override
    public java.util.Set<String> membersOf(String commonKey) {
        return new java.util.LinkedHashSet<>(dataSpaces.findMemberKeysOf(commonKey));
    }
}
