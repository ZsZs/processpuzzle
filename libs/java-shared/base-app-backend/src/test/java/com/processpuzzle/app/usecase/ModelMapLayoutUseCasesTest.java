package com.processpuzzle.app.usecase;

import com.processpuzzle.app.domain.ModelMapLayout;
import com.processpuzzle.app.domain.ModelMapLayoutRepository;
import com.processpuzzle.app.domain.ModelMapPosition;
import com.processpuzzle.app.usecase.exception.ModelMapLayoutNotFoundException;
import com.processpuzzle.core.tenancy.OrganizationGuard;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** The model map layout use cases against a real repository. */
@DataJpaTest(showSql = false)
@EntityScan("com.processpuzzle.app.domain")
@EnableJpaRepositories("com.processpuzzle.app.domain")
class ModelMapLayoutUseCasesTest {

    private static final String ORG = "my-org";
    private static final String VIEW = "all";

    @Configuration
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestConfig {
    }

    @Autowired
    private ModelMapLayoutRepository repository;

    private OrganizationGuard guard;
    private FindModelMapLayout find;
    private SaveModelMapLayout save;
    private DeleteModelMapLayout delete;

    @BeforeEach
    void setUp() {
        guard = mock(OrganizationGuard.class);
        find = new FindModelMapLayout(repository, guard);
        save = new SaveModelMapLayout(repository, guard);
        delete = new DeleteModelMapLayout(repository, guard);
    }

    private static ModelMapPosition at(String id, double x, double y) {
        return new ModelMapPosition(id, x, y);
    }

    @Test
    void find_shouldFailWhenTheViewWasNeverArranged() {
        assertThatThrownBy(() -> find.execute(ORG, VIEW)).isInstanceOf(ModelMapLayoutNotFoundException.class);
    }

    @Test
    void save_shouldCreateThenReplace() {
        SaveModelMapLayout.Result first = save.execute(ORG, VIEW, List.of(at("entity:order", 1, 2)));
        SaveModelMapLayout.Result second = save.execute(ORG, VIEW, List.of(at("rule:r1", 3, 4)));

        assertThat(first.created()).isTrue();
        assertThat(second.created()).isFalse();
        assertThat(find.execute(ORG, VIEW).getPositions()).containsExactly(at("rule:r1", 3, 4));
    }

    @Test
    void save_shouldKeepTheLastRowOfAnElementListedTwice() {
        save.execute(ORG, VIEW, List.of(at("entity:order", 1, 2), at("rule:r1", 5, 6), at("entity:order", 9, 9)));

        assertThat(find.execute(ORG, VIEW).getPositions()).containsExactly(at("entity:order", 9, 9), at("rule:r1", 5, 6));
    }

    @Test
    void save_shouldKeepViewsAndOrganizationsApart() {
        save.execute(ORG, VIEW, List.of(at("entity:order", 1, 2)));
        save.execute(ORG, "other", List.of(at("entity:order", 7, 8)));
        save.execute("their-org", VIEW, List.of(at("entity:order", 0, 0)));

        assertThat(find.execute(ORG, VIEW).getPositions()).containsExactly(at("entity:order", 1, 2));
        assertThat(find.execute(ORG, "other").getPositions()).containsExactly(at("entity:order", 7, 8));
        assertThat(find.execute("their-org", VIEW).getPositions()).containsExactly(at("entity:order", 0, 0));
    }

    @Test
    void delete_shouldForgetTheArrangement() {
        save.execute(ORG, VIEW, List.of(at("entity:order", 1, 2)));

        delete.execute(ORG, VIEW);

        assertThatThrownBy(() -> find.execute(ORG, VIEW)).isInstanceOf(ModelMapLayoutNotFoundException.class);
    }

    @Test
    void delete_shouldFailWhenThereIsNothingToForget() {
        assertThatThrownBy(() -> delete.execute(ORG, VIEW)).isInstanceOf(ModelMapLayoutNotFoundException.class);
    }

    @Test
    void everyOperationChecksTheCallersAccessToTheOrganization() {
        save.execute(ORG, VIEW, List.of());
        find.execute(ORG, VIEW);
        delete.execute(ORG, VIEW);

        verify(guard, times(3)).requireDesign(ORG);
    }

    @Test
    void aRefusedCallerNeitherReadsNorWrites() {
        doThrow(new SecurityException("no")).when(guard).requireDesign(ORG);

        assertThatThrownBy(() -> save.execute(ORG, VIEW, List.of())).isInstanceOf(SecurityException.class);
        assertThat(repository.findAll()).isEmpty();
    }

    @Test
    void theEntityDoesNotMutateTheListItWasGiven() {
        List<ModelMapPosition> given = List.of(at("entity:order", 1, 2));

        ModelMapLayout layout = new ModelMapLayout(ORG, VIEW, given);
        layout.replacePositions(List.of());

        assertThat(given).hasSize(1);
    }
}
