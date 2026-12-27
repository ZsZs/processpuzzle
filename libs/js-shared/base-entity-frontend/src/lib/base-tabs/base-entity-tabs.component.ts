import { Component, computed, effect, inject, input, OnDestroy, OnInit, untracked } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterOutlet } from '@angular/router';
import { MatTabLink, MatTabNav, MatTabNavPanel } from '@angular/material/tabs';
import { BaseEntityDescriptor, EntityTabDescriptor } from '../base-entity/base-entity.descriptor';
import { BaseEntityToolbarComponent } from '../base-toolbar/base-entity-toolbar.component';
import { BaseFormNavigatorSingletonStore } from '../base-form-navigator/base-form-navigator.store';
import { BaseEntityStatusbarComponent } from '../base-statusbar/base-entity-statusbar.component';
import { BaseEntity } from '../base-entity/base-entity';
import { BaseEntityStoreApi } from '../base-entity-store/base-entity.store';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { translateLabel } from '../i18n/entity-label.pipe';
import { BaseEntityTabService, DETAILS_SECTION, EntityTabSection, LIST_SECTION } from './base-entity-tab.service';

@Component({
  selector: 'base-entity-tabs',
  standalone: true,
  imports: [CommonModule, MatTabNav, MatTabLink, MatTabNavPanel, RouterOutlet, BaseEntityToolbarComponent, BaseEntityStatusbarComponent, TranslocoPipe],
  template: `
    <nav mat-tab-nav-bar [tabPanel]="tabPanel">
      <a mat-tab-link [attr.data-testid]="entityDescriptor().createTestId('show-list')" (click)="onShowList()" [active]="store.currentTab() === tabName(list)">{{
        'base_entity.tabs.list' | transloco: { entity: entityLabel() }
      }}</a>
      <a
        mat-tab-link
        [attr.data-testid]="entityDescriptor().createTestId('show-details')"
        [disabled]="!isAvailable(details)"
        (click)="onShowDetails()"
        [active]="store.currentTab() === tabName(details)"
        >{{ 'base_entity.tabs.details' | transloco: { entity: entityLabel() } }}</a
      >
      @for (tab of extraTabs(); track tab.segment) {
        <a
          mat-tab-link
          [attr.data-testid]="entityDescriptor().createTestId(tab.testIdSuffix ?? 'show-' + tab.segment)"
          [disabled]="!isAvailable(tab.segment)"
          (click)="onShowTab(tab)"
          [active]="store.currentTab() === tabName(tab.segment)"
          >{{ tab.i18nKey | transloco: { entity: entityLabel() } }}</a
        >
      }
    </nav>

    <mat-tab-nav-panel #tabPanel>
      @if (!hidesStatusbar()) {
        <base-entity-statusbar [entityDescriptor]="entityDescriptor()" />
      }
      <base-entity-toolbar [entityDescriptor]="entityDescriptor()" />
      <router-outlet [routerOutletData]="entityDescriptor()" />
    </mat-tab-nav-panel>
  `,
})
export class BaseEntityTabsComponent implements OnDestroy, OnInit {
  store!: BaseEntityStoreApi<BaseEntity>;
  entityDescriptor = input.required<BaseEntityDescriptor>();
  protected readonly list = LIST_SECTION;
  protected readonly details = DETAILS_SECTION;
  protected readonly subject = computed(() => this.tabService.subjectOf(this.entityDescriptor()));
  protected readonly hidesStatusbar = computed(() => this.extraTabs().some((tab) => tab.hideStatusbar && this.store?.currentTab() === this.tabName(tab.segment)));
  private readonly formNavigator = inject(BaseFormNavigatorSingletonStore);
  private readonly tabService = inject(BaseEntityTabService);
  private readonly transloco = inject(TranslocoService);
  /** Every name this bar has tracked in the store, so that they can all be taken back. */
  private readonly trackedTabs = new Set<string>();

  constructor() {
    this.registerEffects();
  }

  // region angular lifecycle hooks
  ngOnDestroy(): void {
    const sections = [LIST_SECTION, DETAILS_SECTION, ...this.extraTabs().map((tab) => tab.segment)];
    new Set([...sections.map((section) => this.tabName(section)), ...this.trackedTabs]).forEach((name) => this.store.tabIsInactive(name));
  }

  ngOnInit() {
    const descriptor = this.entityDescriptor();
    // Named rather than left to fail on the first `this.store.…`: the store is bound onto the descriptor by
    // whoever builds it (a facade does it in its `descriptor` getter, a container by hand), and forgetting
    // it used to surface here as `Cannot read properties of undefined (reading 'tabIsActive')` from an
    // effect, several frames away from the descriptor that is actually incomplete.
    if (!descriptor.store) {
      throw new Error(`'${descriptor.entityName}' descriptor has no store; bind it (descriptor.store = <store>) before rendering base-entity-container.`);
    }
    this.store = descriptor.store as BaseEntityStoreApi<BaseEntity>;
    this.formNavigator.setEntityName(descriptor.entityName);
    this.formNavigator.registerTabSegments(descriptor.extraTabs.map((tab) => tab.segment));
  }
  // endregion

  // region event handlers
  async onShowDetails() {
    await this.open(DETAILS_SECTION);
  }

  async onShowList() {
    await this.open(LIST_SECTION);
  }

  async onShowTab(tab: EntityTabDescriptor) {
    await this.open(tab.segment);
  }
  // endregion

  // region protected, private helper methods
  /** The tabs of the entity the bar is about, beyond List and Details. */
  protected extraTabs(): EntityTabDescriptor[] {
    return this.tabService.extraTabsOf(this.subject());
  }

  protected isAvailable(section: EntityTabSection): boolean {
    return this.tabService.isAvailable(this.subject(), section, this.store.currentEntity() !== undefined);
  }

  /** The entity name the whole tab bar is labelled with. */
  protected entityLabel(): string {
    const { descriptor, entityName } = this.subject();
    return translateLabel(this.transloco, descriptor?.i18nKey(), descriptor?.entityName ?? entityName);
  }

  /** Name a tab is tracked under in the store. */
  protected tabName(section: EntityTabSection): string {
    return this.entityDescriptor().entityName + ' - ' + section;
  }

  private async open(section: EntityTabSection) {
    await this.tabService.open(this.entityDescriptor(), section, this.store.currentId());
  }

  private registerEffects() {
    effect(() => {
      const section = this.tabService.activeSectionOf(this.entityDescriptor());
      if (section === undefined) return;
      const name = this.tabName(section);
      this.trackedTabs.add(name);
      untracked(() => this.store.tabIsActive(name));
    });
    // An embedded child's tab segments have to be known too, for its URL to be read as that tab.
    effect(() => {
      const segments = this.extraTabs().map((tab) => tab.segment);
      untracked(() => this.formNavigator.registerTabSegments(segments));
    });
  }
}
