import { describe, expect, it } from 'vitest';
import { ApplicationDesignerComponent } from './application-designer/application-designer.component';
import { WorkflowDesignerComponent } from './workflow-designer/workflow-designer.component';
import { WORKFLOW_DESIGNER_TABS } from './workflow-designer/workflow-designer.tabs';
import { APPLICATION_DESIGNER_TABS } from './application-designer/application-designer.tabs';
import { DESIGN_ROUTES, DESIGN_SECTIONS } from './design.routes';
import { DesignWorkbenchComponent } from './workbench/design-workbench.component';
import { CalculationDesignerComponent } from './calculation-designer/calculation-designer.component';
import { CALCULATION_DESIGNER_TABS } from './calculation-designer/calculation-designer.tabs';
import { EntityDesignerComponent } from './entity-designer/entity-designer.component';
import { ENTITY_DESIGNER_TABS } from './entity-designer/entity-designer.tabs';
import { ReleasePanelComponent } from '@processpuzzle/base-release';
import { BASE_CHAT_ROUTES } from '@processpuzzle/base-chat';
import { BASE_ENTITY_AUTHORING_ROUTES } from '@processpuzzle/base-entity';
import { BASE_STATE_ROUTES } from '@processpuzzle/base-state';
import { BASE_EVENT_ROUTES } from '@processpuzzle/base-event';
import { AiDesignerComponent } from './ai-designer/ai-designer.component';
import { UnderConstructionComponent } from './under-construction/under-construction.component';

describe('DESIGN_ROUTES', () => {
  /** The workbench is what puts the assistant beside every section; it must not change any section's URL. */
  it('hosts every section in the workbench, under no path of its own', () => {
    expect(DESIGN_ROUTES).toEqual([{ path: '', component: DesignWorkbenchComponent, children: DESIGN_SECTIONS }]);
  });

  const applicationRoute = DESIGN_SECTIONS.find((route) => route.path === 'application');
  const workflowsRoute = DESIGN_SECTIONS.find((route) => route.path === 'workflows');
  const statesRoute = DESIGN_SECTIONS.find((route) => route.path === 'states');
  const entitiesRoute = DESIGN_SECTIONS.find((route) => route.path === 'entities');
  const chatsRoute = DESIGN_SECTIONS.find((route) => route.path === 'chats');
  const eventsRoute = DESIGN_SECTIONS.find((route) => route.path === 'events');
  const modelMapRoute = DESIGN_SECTIONS.find((route) => route.path === 'model-map');
  const calculationsRoute = DESIGN_SECTIONS.find((route) => route.path === 'calculations');

  it('hosts the application section on the tabbed designer page', () => {
    expect(applicationRoute?.component).toBe(ApplicationDesignerComponent);
    expect(applicationRoute?.data).toEqual({ icon: 'web', menuTitle: 'design.application' });
    expect(applicationRoute?.title).toBeDefined();
  });

  /** The tab bar carries its own scope, so the section adds nothing to what its tabs' screens resolve through. */
  it('registers no providers of its own', () => {
    expect(applicationRoute?.providers).toBeUndefined();
  });

  it('opens the first tab when the section itself is addressed', () => {
    expect(applicationRoute?.children?.[0]).toEqual({ path: '', pathMatch: 'full', redirectTo: 'app-definition' });
  });

  /**
   * What lets `APPLICATION_DESIGNER_TABS` name its tabs by path without being derived from the children:
   * a tab whose route is not mounted here would render a link the router answers with NG04002.
   */
  it('mounts a child route for every tab', () => {
    const childPaths = (applicationRoute?.children ?? []).map((child) => child.path);

    expect(childPaths).toEqual(expect.arrayContaining(APPLICATION_DESIGNER_TABS.map((tab) => tab.path)));
  });

  /** The section's whole point: three entities, one page. Asserted by name, not derived, so a lost tab fails. */
  it('shows the application, its modules and the widget types they place, in that order', () => {
    expect(APPLICATION_DESIGNER_TABS.map((tab) => tab.path)).toEqual(['app-definition', 'module-definition', 'widget-definition']);
  });

  it('no longer exposes the application entities as sections of their own', () => {
    const sectionPaths = DESIGN_SECTIONS.map((route) => route.path);

    expect(sectionPaths).not.toContain('app-definition');
    expect(sectionPaths).not.toContain('module-definition');
  });

  it('hosts the AI Designer section on a page of its own, before the sections that act on what it drafts', () => {
    const paths = DESIGN_SECTIONS.map((route) => route.path);

    expect(DESIGN_SECTIONS.find((route) => route.path === 'assistant')?.component).toBe(AiDesignerComponent);
    expect(DESIGN_SECTIONS.find((route) => route.path === 'assistant')?.data).toEqual({ icon: 'smart_toy', menuTitle: 'design.assistant' });
    expect(paths.indexOf('assistant')).toBeLessThan(paths.indexOf('release'));
  });

  it('ends with the Release section, the one place drafts reach the live application', () => {
    const releaseRoute = DESIGN_SECTIONS.at(-1);

    expect(releaseRoute?.path).toBe('release');
    expect(releaseRoute?.component).toBe(ReleasePanelComponent);
    expect(releaseRoute?.data).toEqual({ icon: 'rocket_launch', menuTitle: 'design.release' });
  });

  describe('the States section', () => {
    it('hosts the base-state branch instead of the placeholder', () => {
      expect(statesRoute?.component).toBeUndefined();
      expect(statesRoute?.component).not.toBe(UnderConstructionComponent);
      expect(statesRoute?.data).toEqual({ icon: 'flag_circle', menuTitle: 'design.states' });
      expect(statesRoute?.title).toBeDefined();
    });

    /** The branch declares its own `base_entity` and `base_state` scopes, so the section adds none. */
    it('registers no providers of its own', () => {
      expect(statesRoute?.providers).toBeUndefined();
    });

    /**
     * `/design/states` is what the sidenav entry and the Designer Home card address, while the branch
     * mounts at `snakeCaseName('State Machine Definition')` — a segment `BaseFormNavigatorSingletonStore`
     * builds its details URL from, and so one this section cannot rename.
     */
    it('opens the state machine definition when the section itself is addressed', () => {
      expect(statesRoute?.children?.[0]).toEqual({ path: '', pathMatch: 'full', redirectTo: 'state-machine-definition' });
    });

    it('mounts every branch of BASE_STATE_ROUTES below it', () => {
      const childPaths = (statesRoute?.children ?? []).map((child) => child.path);

      expect(childPaths).toEqual(expect.arrayContaining(BASE_STATE_ROUTES.map((route) => route.path)));
      expect(childPaths).toContain('state-machine-definition');
    });

    it('does not expose the state machine as a section of its own', () => {
      expect(DESIGN_SECTIONS.map((route) => route.path)).not.toContain('state-machine-definition');
    });
  });

  describe('the Entities section', () => {
    it('hosts the base-entity authoring branch instead of the placeholder, under its tab bar', () => {
      expect(entitiesRoute?.component).toBe(EntityDesignerComponent);
      expect(entitiesRoute?.component).not.toBe(UnderConstructionComponent);
      expect(entitiesRoute?.data).toEqual({ icon: 'checkbook', menuTitle: 'design.entities' });
      expect(entitiesRoute?.title).toBeDefined();
    });

    /** The branch registers the `base_entity` scope and binds the active facade, so the section adds none. */
    it('registers no providers of its own', () => {
      expect(entitiesRoute?.providers).toBeUndefined();
    });

    /**
     * `/design/entities` is what the sidenav entry and the Designer Home card address, while the branch
     * mounts at `snakeCaseName('Entity Definition')` — a segment `BaseFormNavigatorSingletonStore` builds
     * its details URL from, and so one this section cannot rename.
     */
    it('opens the entity definition when the section itself is addressed', () => {
      expect(entitiesRoute?.children?.[0]).toEqual({ path: '', pathMatch: 'full', redirectTo: 'entity-definition' });
    });

    it('mounts every branch of BASE_ENTITY_AUTHORING_ROUTES below it', () => {
      const childPaths = (entitiesRoute?.children ?? []).map((child) => child.path);

      expect(childPaths).toEqual(expect.arrayContaining(BASE_ENTITY_AUTHORING_ROUTES.map((route) => route.path)));
      expect(childPaths).toContain('entity-definition');
    });

    it('has a tab for each of them: the entity definitions, the units, then the exchange rates', () => {
      const childPaths = (entitiesRoute?.children ?? []).map((child) => child.path);

      expect(ENTITY_DESIGNER_TABS.map((tab) => tab.path)).toEqual(['entity-definition', 'organization-unit', 'exchange-rate']);
      expect(childPaths).toEqual(expect.arrayContaining(ENTITY_DESIGNER_TABS.map((tab) => tab.path)));
    });

    it('does not expose the entity definition as a section of its own', () => {
      expect(DESIGN_SECTIONS.map((route) => route.path)).not.toContain('entity-definition');
    });
  });

  describe('the Calculations section', () => {
    it('hosts the base-calculation branches on the tabbed designer page', () => {
      expect(calculationsRoute?.component).toBe(CalculationDesignerComponent);
      expect(calculationsRoute?.data).toEqual({ icon: 'calculate', menuTitle: 'design.calculations' });
      expect(calculationsRoute?.title).toBeDefined();
    });

    /** The tab bar carries its own scope, so the section adds nothing to what its tabs' screens resolve through. */
    it('registers no providers of its own', () => {
      expect(calculationsRoute?.providers).toBeUndefined();
    });

    it('opens the calculation definition when the section itself is addressed', () => {
      expect(calculationsRoute?.children?.[0]).toEqual({ path: '', pathMatch: 'full', redirectTo: 'calculation-definition' });
    });

    /** A tab whose route is not mounted here would render a link the router answers with NG04002. */
    it('mounts a child route for every tab', () => {
      const childPaths = (calculationsRoute?.children ?? []).map((child) => child.path);

      expect(childPaths).toEqual(expect.arrayContaining(CALCULATION_DESIGNER_TABS.map((tab) => tab.path)));
    });

    it('shows the definitions and then their runs', () => {
      expect(CALCULATION_DESIGNER_TABS.map((tab) => tab.path)).toEqual(['calculation-definition', 'calculation-runs']);
    });

    it('sits between the States and the Workflows sections', () => {
      const sectionPaths = DESIGN_SECTIONS.map((route) => route.path);

      expect(sectionPaths.indexOf('calculations')).toBe(sectionPaths.indexOf('states') + 1);
      expect(sectionPaths.indexOf('workflows')).toBe(sectionPaths.indexOf('calculations') + 1);
    });

    it('does not expose the calculation entities as sections of their own', () => {
      const sectionPaths = DESIGN_SECTIONS.map((route) => route.path);

      expect(sectionPaths).not.toContain('calculation-definition');
      expect(sectionPaths).not.toContain('calculation-runs');
    });
  });

  describe('the Chat section', () => {
    it('hosts the base-chat authoring branch, componentless like the other single-entity sections', () => {
      expect(chatsRoute?.component).toBeUndefined();
      expect(chatsRoute?.data).toEqual({ icon: 'forum', menuTitle: 'design.chat' });
      expect(chatsRoute?.title).toBeDefined();
      expect(chatsRoute?.providers).toBeUndefined();
    });

    it('opens the chat definition when the section itself is addressed', () => {
      expect(chatsRoute?.children?.[0]).toEqual({ path: '', pathMatch: 'full', redirectTo: 'chat-definition' });
    });

    it('mounts every branch of BASE_CHAT_ROUTES below it, and none beside it', () => {
      const childPaths = (chatsRoute?.children ?? []).map((child) => child.path);

      expect(childPaths).toEqual(expect.arrayContaining(BASE_CHAT_ROUTES.map((route) => route.path)));
      expect(DESIGN_SECTIONS.map((route) => route.path)).not.toContain('chat-definition');
    });
  });

  describe('the Workflows section', () => {
    it('hosts the base-workflow branches on the tabbed designer page', () => {
      expect(workflowsRoute?.component).toBe(WorkflowDesignerComponent);
      expect(workflowsRoute?.data).toEqual({ icon: 'schema', menuTitle: 'design.workflows' });
      expect(workflowsRoute?.title).toBeDefined();
    });

    /** The tab bar carries its own scope, so the section adds nothing to what its tabs' screens resolve through. */
    it('registers no providers of its own', () => {
      expect(workflowsRoute?.providers).toBeUndefined();
    });

    it('opens the workflow branch when the section itself is addressed', () => {
      expect(workflowsRoute?.children?.[0]).toEqual({ path: '', pathMatch: 'full', redirectTo: 'workflow' });
    });

    /** A tab whose route is not mounted here would render a link the router answers with NG04002. */
    it('mounts a child route for every tab', () => {
      const childPaths = (workflowsRoute?.children ?? []).map((child) => child.path);

      expect(childPaths).toEqual(expect.arrayContaining(WORKFLOW_DESIGNER_TABS.map((tab) => tab.path)));
    });

    /**
     * Every segment is `snakeCaseName(entityName)`, which `BaseFormNavigatorSingletonStore` depends on to
     * build a details URL — a renamed tab path silently breaks the Name column and Edit navigation of that
     * branch. Asserted by name, not derived, so a lost or reordered tab fails.
     */
    it('shows the workflow, the four workflow catalog definitions and the runs, in that order', () => {
      expect(WORKFLOW_DESIGNER_TABS.map((tab) => tab.path)).toEqual([
        'workflow',
        'workflow-role-definition',
        'task-definition',
        'artifact-definition',
        'tool-definition',
        'workflow-instance',
      ]);
    });

    it('leaves the event catalog to its own Designer Tools section', () => {
      expect((workflowsRoute?.children ?? []).map((route) => route.path)).not.toContain('event-definition');
    });

    it('no longer exposes the workflow entities as sections of their own', () => {
      const sectionPaths = DESIGN_SECTIONS.map((route) => route.path);

      expect(sectionPaths).not.toContain('workflow');
      expect(sectionPaths).not.toContain('workflow-instance');
    });
  });

  describe('the Model Map section', () => {
    it('is a Designer Tools section that loads its page lazily', () => {
      expect(modelMapRoute?.data).toEqual({ icon: 'hub', menuTitle: 'design.model-map' });
      expect(modelMapRoute?.title).toBeDefined();
      expect(modelMapRoute?.component).toBeUndefined();
      expect(modelMapRoute?.loadComponent).toBeTypeOf('function');
    });
  });

  describe('the Events section', () => {
    it('hosts the base-event catalog as its own Designer Tools section', () => {
      expect(eventsRoute?.component).toBeUndefined();
      expect(eventsRoute?.data).toEqual({ icon: 'bolt', menuTitle: 'design.events' });
      expect(eventsRoute?.title).toBeDefined();
      expect(eventsRoute?.providers).toBeUndefined();
    });

    it('opens the event definition when the section itself is addressed', () => {
      expect(eventsRoute?.children?.[0]).toEqual({ path: '', pathMatch: 'full', redirectTo: 'event-definition' });
    });

    it('mounts every base-event branch below the section', () => {
      const childPaths = (eventsRoute?.children ?? []).map((route) => route.path);

      expect(childPaths).toEqual(expect.arrayContaining(BASE_EVENT_ROUTES.map((route) => route.path)));
      expect(childPaths).toContain('event-definition');
    });
  });
});
