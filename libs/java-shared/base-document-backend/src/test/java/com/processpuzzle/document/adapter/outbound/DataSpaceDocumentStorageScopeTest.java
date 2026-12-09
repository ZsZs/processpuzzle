package com.processpuzzle.document.adapter.outbound;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

class DataSpaceDocumentStorageScopeTest {

    @Test
    void answersTheCommonsOfTheDirectory() {
        DataSpaceDirectory directory = mock(DataSpaceDirectory.class);
        when(directory.commonsOf("club-b")).thenReturn(Set.of("sailrc-common"));
        @SuppressWarnings("unchecked")
        ObjectProvider<DataSpaceDirectory> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(directory);

        assertThat(new DataSpaceDocumentStorageScope(provider).commonsOf("club-b")).containsExactly("sailrc-common");
    }

    @Test
    void sharesNothingWithoutADirectory() {
        @SuppressWarnings("unchecked")
        ObjectProvider<DataSpaceDirectory> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        assertThat(new DataSpaceDocumentStorageScope(provider).commonsOf("club-b")).isEmpty();
    }
}
