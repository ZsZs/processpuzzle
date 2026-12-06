package com.processpuzzle.core.definition;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModuleMountPortTest {

    @Test
    void navDefaultsAbsentChildrenAndCopiesProvidedChildren() {
        ModuleMountPort.Nav withoutChildren = new ModuleMountPort.Nav("sailing", "module.name");
        ModuleMountPort.Nav withNullChildren = new ModuleMountPort.Nav("sailing", "module.name", null);
        ModuleMountPort.NavItem child = new ModuleMountPort.NavItem("races", "Races", null, null, "race", List.of());
        List<ModuleMountPort.NavItem> children = new ArrayList<>(List.of(child));
        ModuleMountPort.Nav withChildren = new ModuleMountPort.Nav("sailing", "module.name", children);
        children.clear();

        assertThat(withoutChildren.children()).isEmpty();
        assertThat(withNullChildren.children()).isEmpty();
        assertThat(withChildren.children()).containsExactly(child);
    }

    @Test
    void navItemDefaultsAbsentChildrenAndCopiesProvidedChildren() {
        ModuleMountPort.NavItem withoutChildren = new ModuleMountPort.NavItem("plan", "Plan", null, null, "plan", null);
        ModuleMountPort.NavItem child = new ModuleMountPort.NavItem("races", "Races", null, null, "race", List.of());
        List<ModuleMountPort.NavItem> children = new ArrayList<>(List.of(child));
        ModuleMountPort.NavItem withChildren = new ModuleMountPort.NavItem("plan", "Plan", null, null, "plan", children);
        children.clear();

        assertThat(withoutChildren.children()).isEmpty();
        assertThat(withChildren.children()).containsExactly(child);
    }
}