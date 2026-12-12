import { Component, inject } from '@angular/core';
import { provideTranslocoScope, TranslocoDirective } from '@jsverse/transloco';
import { DESIGN_ROUTE_PREFIX } from '@processpuzzle/util';
import { CardsGridSpec, MatCardsGridComponent } from '@processpuzzle/widgets';

@Component({
  selector: 'pp-design-content',
  standalone: true,
  imports: [TranslocoDirective, MatCardsGridComponent],
  providers: [provideTranslocoScope({ scope: 'design' })],
  template: `
    <div>
      <ng-container *transloco="let t; prefix: 'design'">
        <pp-cards-grid [cards]="cards"></pp-cards-grid>
      </ng-container>
    </div>
  `,
})
export class DesignContentComponent {
  /**
   * `''` unless the hosting application mounts the designer under a path — see
   * {@link DESIGN_ROUTE_PREFIX}. The card links are absolute, so without it every card on the
   * Designer Home of a path-mounted shell navigates out of the tenant.
   */
  private readonly prefix = inject(DESIGN_ROUTE_PREFIX);

  readonly cards: CardsGridSpec[] = [
    {
      icon: 'checkbook',
      title: 'base-entity_card_title',
      subtitle: 'base-entity_card_subtitle',
      content: ['base-entity_card_content', 'base-entity_card_content_1', 'base-entity_card_content_2', 'base-entity_card_content_3'],
      actions: [{ link: `${this.prefix}/design/entities`, caption: 'base-entity_card_button', colour: 'primary' }],
      menuItems: [{ icon: 'play_circle', label: 'tutorial.menu_entity', link: `${this.prefix}/design/tutorials/entity-designer` }],
      translocoPrefix: 'design',
    },
    {
      icon: 'article',
      title: 'base-document_card_title',
      subtitle: 'base-document_card_subtitle',
      content: ['base-document_card_content', 'base-document_card_content_1', 'base-document_card_content_2', 'base-document_card_content_3'],
      // Singular, matching the snake-cased entity name BASE_DOCUMENT_ROUTES mounts at — see the comment there.
      actions: [{ link: `${this.prefix}/design/document`, caption: 'base-document_card_button', colour: 'primary' }],
      menuItems: [{ icon: 'play_circle', label: 'tutorial.menu_documents', link: `${this.prefix}/design/tutorials/documents` }],
      translocoPrefix: 'design',
    },
    {
      icon: 'gavel',
      title: 'base-rule_card_title',
      subtitle: 'base-rule_card_subtitle',
      content: ['base-rule_card_content', 'base-rule_card_content_1', 'base-rule_card_content_2', 'base-rule_card_content_3'],
      actions: [{ link: `${this.prefix}/design/base-rule`, caption: 'base-rule_card_button', colour: 'primary' }],
      menuItems: [{ icon: 'play_circle', label: 'tutorial.menu_rules', link: `${this.prefix}/design/tutorials/rules` }],
      translocoPrefix: 'design',
    },
    {
      icon: 'flag_circle',
      title: 'base-state_card_title',
      subtitle: 'base-state_card_subtitle',
      content: ['base-state_card_content', 'base-state_card_content_1', 'base-state_card_content_2', 'base-state_card_content_3'],
      actions: [{ link: `${this.prefix}/design/states`, caption: 'base-state_card_button', colour: 'primary' }],
      menuItems: [{ icon: 'play_circle', label: 'tutorial.menu_states', link: `${this.prefix}/design/tutorials/states` }],
      translocoPrefix: 'design',
    },
    {
      icon: 'calculate',
      title: 'base-calculation_card_title',
      subtitle: 'base-calculation_card_subtitle',
      content: ['base-calculation_card_content', 'base-calculation_card_content_1', 'base-calculation_card_content_2', 'base-calculation_card_content_3'],
      actions: [{ link: `${this.prefix}/design/calculations`, caption: 'base-calculation_card_button', colour: 'primary' }],
      menuItems: [{ icon: 'play_circle', label: 'tutorial.menu_calculations', link: `${this.prefix}/design/tutorials/calculations` }],
      translocoPrefix: 'design',
    },
    {
      icon: 'schema',
      title: 'base-workflow_card_title',
      subtitle: 'base-workflow_card_subtitle',
      content: ['base-workflow_card_content', 'base-workflow_card_content_1', 'base-workflow_card_content_2', 'base-workflow_card_content_3'],
      actions: [{ link: `${this.prefix}/design/workflows`, caption: 'base-workflow_card_button', colour: 'primary' }],
      menuItems: [{ icon: 'play_circle', label: 'tutorial.menu_workflows', link: `${this.prefix}/design/tutorials/workflows` }],
      translocoPrefix: 'design',
    },
    {
      icon: 'bolt',
      title: 'base-event_card_title',
      subtitle: 'base-event_card_subtitle',
      content: ['base-event_card_content', 'base-event_card_content_1', 'base-event_card_content_2', 'base-event_card_content_3'],
      actions: [{ link: `${this.prefix}/design/events`, caption: 'base-event_card_button', colour: 'primary' }],
      translocoPrefix: 'design',
    },
    {
      icon: 'hub',
      title: 'model-map_card_title',
      subtitle: 'model-map_card_subtitle',
      content: ['model-map_card_content', 'model-map_card_content_1', 'model-map_card_content_2', 'model-map_card_content_3'],
      actions: [{ link: `${this.prefix}/design/model-map`, caption: 'model-map_card_button', colour: 'primary' }],
      translocoPrefix: 'design',
    },
    {
      icon: 'forum',
      title: 'base-chat_card_title',
      subtitle: 'base-chat_card_subtitle',
      content: ['base-chat_card_content', 'base-chat_card_content_1', 'base-chat_card_content_2', 'base-chat_card_content_3'],
      actions: [{ link: `${this.prefix}/design/chats`, caption: 'base-chat_card_button', colour: 'primary' }],
      menuItems: [{ icon: 'play_circle', label: 'tutorial.menu_chats', link: `${this.prefix}/design/tutorials/chats` }],
      translocoPrefix: 'design',
    },
    {
      icon: 'web',
      title: 'base-app_card_title',
      subtitle: 'base-app_card_subtitle',
      content: ['base-app_card_content', 'base-app_card_content_1', 'base-app_card_content_2', 'base-app_card_content_3'],
      // The section, not one of its tabs: `application` redirects to the App Definition tab on its own.
      actions: [{ link: `${this.prefix}/design/application`, caption: 'base-app_card_button', colour: 'primary' }],
      menuItems: [{ icon: 'play_circle', label: 'tutorial.menu_applications', link: `${this.prefix}/design/tutorials/applications` }],
      translocoPrefix: 'design',
    },
    {
      icon: 'smart_toy',
      title: 'base-ai_card_title',
      subtitle: 'base-ai_card_subtitle',
      content: ['base-ai_card_content', 'base-ai_card_content_1', 'base-ai_card_content_2', 'base-ai_card_content_3'],
      actions: [{ link: `${this.prefix}/design/assistant`, caption: 'base-ai_card_button', colour: 'primary' }],
      translocoPrefix: 'design',
    },
    {
      icon: 'inventory_2',
      title: 'base-starter_card_title',
      subtitle: 'base-starter_card_subtitle',
      content: ['base-starter_card_content', 'base-starter_card_content_1', 'base-starter_card_content_2', 'base-starter_card_content_3'],
      actions: [{ link: `${this.prefix}/design/starters`, caption: 'base-starter_card_button', colour: 'primary' }],
      menuItems: [{ icon: 'play_circle', label: 'tutorial.menu_starters', link: `${this.prefix}/design/tutorials/starters` }],
      translocoPrefix: 'design',
    },
    {
      icon: 'rocket_launch',
      title: 'base-release_card_title',
      subtitle: 'base-release_card_subtitle',
      content: ['base-release_card_content', 'base-release_card_content_1', 'base-release_card_content_2', 'base-release_card_content_3'],
      actions: [{ link: `${this.prefix}/design/release`, caption: 'base-release_card_button', colour: 'primary' }],
      menuItems: [{ icon: 'play_circle', label: 'tutorial.menu_release', link: `${this.prefix}/design/tutorials/release` }],
      translocoPrefix: 'design',
    },
  ];
}
