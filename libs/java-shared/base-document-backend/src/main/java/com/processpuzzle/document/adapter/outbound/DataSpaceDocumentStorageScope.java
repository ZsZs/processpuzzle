package com.processpuzzle.document.adapter.outbound;

import com.processpuzzle.core.tenancy.DataSpaceDirectory;
import com.processpuzzle.document.usecase.port.DocumentStorageScope;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Answers the document storage scope from the platform's data-space directory, the same source entities use. */
@Component
public class DataSpaceDocumentStorageScope implements DocumentStorageScope {

    private final ObjectProvider<DataSpaceDirectory> directories;

    public DataSpaceDocumentStorageScope(ObjectProvider<DataSpaceDirectory> directories) {
        this.directories = directories;
    }

    @Override
    public Set<String> commonsOf(String orgKey) {
        DataSpaceDirectory directory = directories.getIfAvailable();
        return directory == null ? Set.of() : directory.commonsOf(orgKey);
    }
}
