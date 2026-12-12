package com.processpuzzle.app.adapter.inbound;

import com.processpuzzle.app.domain.AppAssetRepository;
import com.processpuzzle.app.domain.AppDefinitionTranslationRepository;
import com.processpuzzle.app.domain.AppDefinitionRepository;
import com.processpuzzle.app.domain.ModelMapLayoutRepository;
import com.processpuzzle.app.domain.ModuleAssetRepository;
import com.processpuzzle.app.domain.ModuleDefinitionRepository;
import com.processpuzzle.app.domain.ModuleTranslationRepository;
import com.processpuzzle.app.usecase.service.ModuleAssetSweeper;
import com.processpuzzle.app.i18n.AppTranslationRepository;
import com.processpuzzle.shared.event.OrganizationDeletedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * The cascade that used to be three lines inside {@code DeleteOrganization}, now reached by event
 * because that use case lives in another module.
 */
class TenantDataCleanerTest {

    private final AppDefinitionRepository appDefinitionRepository = mock(AppDefinitionRepository.class);
    private final ModuleDefinitionRepository moduleDefinitionRepository = mock(ModuleDefinitionRepository.class);
    private final AppTranslationRepository translationRepository = mock(AppTranslationRepository.class);
    private final ModuleTranslationRepository moduleTranslationRepository = mock(ModuleTranslationRepository.class);
    private final ModuleAssetRepository moduleAssetRepository = mock(ModuleAssetRepository.class);
    private final AppAssetRepository appAssetRepository = mock(AppAssetRepository.class);
    private final AppDefinitionTranslationRepository appTextRepository = mock(AppDefinitionTranslationRepository.class);
    private final ModelMapLayoutRepository modelMapLayoutRepository = mock(ModelMapLayoutRepository.class);
    private final ModuleAssetSweeper assetSweeper = mock(ModuleAssetSweeper.class);
    private final TenantDataCleaner cleaner = new TenantDataCleaner(appDefinitionRepository,
            moduleDefinitionRepository, translationRepository, moduleTranslationRepository, moduleAssetRepository, appAssetRepository,
            appTextRepository, modelMapLayoutRepository, assetSweeper);

    @Test
    void deletesEveryOneOfThisFeaturesTenantScopedTables() {
        cleaner.onOrganizationDeleted(new OrganizationDeletedEvent("my-org"));

        verify(appDefinitionRepository).deleteByOrgKey("my-org");
        verify(moduleDefinitionRepository).deleteByOrgKey("my-org");
        verify(translationRepository).eraseByOrgKey("my-org");
        verify(moduleTranslationRepository).eraseByOrgKey("my-org");
        verify(moduleAssetRepository).eraseByOrgKey("my-org");
        verify(appAssetRepository).eraseByOrgKey("my-org");
        verify(appTextRepository).eraseByOrgKey("my-org");
        verify(modelMapLayoutRepository).eraseByOrgKey("my-org");
        verify(assetSweeper).eraseAll("my-org");
    }

    /**
     * The phase is the whole correctness argument, and it is invisible in behaviour: an
     * {@code AFTER_COMMIT} listener would run with the deleting transaction already finished, and
     * these two deletes would be discarded without an error — orphaned app definitions and no failing
     * assertion anywhere. So the annotation itself is asserted.
     */
    @Test
    void runsBeforeCommitSoItsDeletesJoinTheDeletingTransaction() throws NoSuchMethodException {
        Method handler = TenantDataCleaner.class
                .getDeclaredMethod("onOrganizationDeleted", OrganizationDeletedEvent.class);

        TransactionalEventListener annotation = handler.getAnnotation(TransactionalEventListener.class);

        assertThat(annotation).isNotNull();
        assertThat(annotation.phase()).isEqualTo(TransactionPhase.BEFORE_COMMIT);
    }
}
