import { Component, computed, effect, inject, input, OnDestroy, OnInit, Signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterOutlet } from '@angular/router';
import { BaseUrlSegments } from '../base-form-navigator/base-url-segments';
import { MatTabLink, MatTabNav, MatTabNavPanel } from '@angular/material/tabs';
import { BaseEntityDescriptor, EntityTabDescriptor } from '../base-entity/base-entity.descriptor';
import { BaseEntityToolbarComponent } from '../base-toolbar/base-entity-toolbar.component';
import { BaseFormNavigatorSingletonStore, RouteSegments } from '../base-form-navigator/base-form-navigator.store';
import { BaseEntityStatusbarComponent } from '../base-statusbar/base-entity-statusbar.component';
import { BaseEntity } from '../base-entity/base-entity';
import { BaseEntityStoreApi } from '../base-entity-store/base-entity.store';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { translateLabel } from '../i18n/entity-label.pipe';
import { BaseEntityDescriptorRegistry } from '../base-entity-facade/base-entity-descriptor.registry';

@Component({
  selector: 'base-entity-tabs',
  standalone: true,
  imports: [CommonModule, MatTabNav, MatTabLink, MatTabNavPanel, RouterOutlet, BaseEntityToolbarComponent, BaseEntityStatusbarComponent, TranslocoPipe],
  template: `
    <nav mat-tab-nav-bar [tabPanel]="tabPanel">
      <a mat-tab-link [attr.data-testid]="entityDescriptor().createTestId('show-list')" (click)="onShowList()" [active]="store.currentTab() === listTabName()"
        >{{ 'base_entity.tabs.list' | transloco: { entity: entityLabel() } }}</a
      >
      <a
        mat-tab-link
        [attr.data-testid]="entityDescriptor().createTestId('show-details')"
        [disabled]="store.currentEntity() === undefined"
        (click)="onShowDetails()"
        [active]="store.currentTab() === detailsTabName()"
        >{{ 'base_entity.tabs.details' | transloco: { entity: entityLabel() } }}</a
      >
      @for (tab of entityDescriptor().extraTabs; track tab.segment) {
        <a
          mat-tab-link
          [attr.data-testid]="entityDescriptor().createTestId(tab.testIdSuffix ?? 'show-' + tab.segment)"
          [disabled]="store.currentEntity() === undefined"
          (click)="onShowTab(tab)"
          [active]="store.currentTab() === tabName(tab)"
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
  selectedEntityId: Signal<string | undefined> = computed(() => (this.store.currentId() ? this.store.currentId() : BaseUrlSegments.NewEntity));
  detailsTabName: Signal<string> = computed(() => this.entityDescriptor().entityName + ' - details');
  listTabName: Signal<string> = computed(() => this.entityDescriptor().entityName + ' - list');
  protected readonly hidesStatusbar = computed(() => this.entityDescriptor().extraTabs.some((tab) => tab.hideStatusbar && this.store?.currentTab() === this.tabName(tab)));
  protected readonly formNavigator = inject(BaseFormNavigatorSingletonStore);
  private readonly transloco = inject(TranslocoService);
  private readonly descriptorRegistry = inject(BaseEntityDescriptorRegistry);

  constructor() {
    this.registerEffects();
  }

  // region angular lifecycle hooks
  ngOnDestroy(): void {
    this.store.tabIsInactive(this.listTabName());
    this.store.tabIsInactive(this.detailsTabName());
    this.entityDescriptor().extraTabs.forEach((tab) => this.store.tabIsInactive(this.tabName(tab)));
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
    // With a Lap on display its Details tab opens the Lap's own form, under the same name the bar carries.
    const innermost = this.formNavigator.breadcrumb().at(-1);
    if (this.openEmbeddedChild() && innermost) {
      await this.formNavigator.navigateToUrl(innermost.url);
      return;
    }
    if (this.formNavigator.activeRouteSegment() != RouteSegments.DETAILS_ROUTE) {
      const id = this.selectedEntityId() ?? BaseUrlSegments.NewEntity;
      await this.formNavigator.navigateToDetails(this.entityDescriptor().entityName, id);
      this.store.tabIsActive(this.detailsTabName());
    }
  }

  async onShowList() {
    if (this.formNavigator.activeRouteSegment() != RouteSegments.LIST_ROUTE) {
      await this.formNavigator.navigateToList(this.entityDescriptor().entityName);
      this.store.tabIsActive(this.listTabName());
    }
  }

  async onShowTab(tab: EntityTabDescriptor) {
    if (this.formNavigator.activeTabSegment() === tab.segment) return;

    // A screen of an embedded child on display: a tab the child offers too (its State Machine tab) belongs to the child,
    // so the owner's bar opens it for the row on display rather than for the owner.
    const innermost = this.formNavigator.breadcrumb().at(-1);
    if (innermost && innermost.entityName !== this.entityDescriptor().entityName && innermost.entityId) {
      const childTabs = this.descriptorRegistry.getDescriptor(innermost.entityName)?.extraTabs ?? [];
      if (childTabs.some((childTab) => childTab.segment === tab.segment)) {
        await this.formNavigator.navigateToTab(innermost.entityName, innermost.entityId, tab.segment);
        return;
      }
    }

    const id = this.selectedEntityId() ?? BaseUrlSegments.NewEntity;
    await this.formNavigator.navigateToTab(this.entityDescriptor().entityName, id, tab.segment);
    this.store.tabIsActive(this.tabName(tab));
  }
  // endregion

  // region protected, private helper methods
  /**
   * The entity name the whole tab bar is labelled with, decided once for every tab. When the screen open is one of an
   * embedded child's tabs (a Lap's State Machine tab), the bar names that child; otherwise it names the owner.
   */
  protected entityLabel(): string {
    const owner = this.entityDescriptor();
    const child = this.openEmbeddedChild();
    if (child) return translateLabel(this.transloco, child.i18nKey(), child.entityName);

    const displayedEntityName = this.hostedTab() ? owner.entityName : (this.formNavigator.breadcrumb().at(-1)?.entityName ?? owner.entityName);
    const descriptor = displayedEntityName === owner.entityName ? owner : this.descriptorRegistry.getDescriptor(displayedEntityName);
    return translateLabel(this.transloco, descriptor?.i18nKey(), descriptor?.entityName ?? displayedEntityName);
  }

  /** The embedded child on display, while its row is the screen open. */
  private openEmbeddedChild(): BaseEntityDescriptor | undefined {
    const innermost = this.formNavigator.breadcrumb().at(-1);
    if (!innermost || innermost.entityName === this.entityDescriptor().entityName || !innermost.entityId) return undefined;
    return this.descriptorRegistry.getDescriptor(innermost.entityName);
  }

  /** Name this tab is tracked under in the store, in the same `<entity> - <what>` shape as the two generic ones. */
  protected tabName(tab: EntityTabDescriptor): string {
    return this.entityDescriptor().entityName + ' - ' + tab.segment;
  }

  /**
   * The extra tab of *this* entity that the URL is inside, when the screen on display belongs to an entity
   * outside this one's aggregate altogether.
   *
   * `showsScreenOf` is what decides it, shared with `BaseEntityToolbarComponent`, which has the same problem
   * for the same reason: `activeRouteSegment` is a singleton naming the **innermost** screen in the URL. The
   * designer's Preview tab is where they diverge — a previewed application's own list lives at
   * `…/preview/order-list/order/list`, so the *hosting* `App Definition` tab bar read `LIST_ROUTE` and lit its
   * own List link up while the Preview tab was the thing on display.
   *
   * Deciding it by "is the innermost screen mine?" rather than by the URL's shape is what makes this hold for
   * any depth: an embedded child of this entity *is* mine to follow (drilling into `App Region` keeps the
   * owner's Details tab active, as before), while another entity's screens hosted inside one of my tabs are
   * not — they are that tab.
   */
  private hostedTab(): EntityTabDescriptor | undefined {
    if (this.formNavigator.showsScreenOf(this.entityDescriptor().entityName)) return undefined;

    // This entity's own tabs, not the store's merged list: another entity's tab segment says nothing here.
    const segments = this.formNavigator.determineCurrentUrl().split('/');
    return this.entityDescriptor().extraTabs.find((tab) => segments.includes(tab.segment));
  }

  private registerEffects() {
    effect(() => {
      const activeSegment = this.formNavigator.activeRouteSegment();
      // Read before the three-way below, because the URL may end on a screen that is not this entity's at all.
      const hostedTab = this.hostedTab();
      if (hostedTab) {
        this.store.tabIsActive(this.tabName(hostedTab));
        return;
      }
      if (activeSegment === RouteSegments.DETAILS_ROUTE) {
        this.store.tabIsActive(this.detailsTabName());
      } else if (activeSegment === RouteSegments.ENTITY_TAB_ROUTE) {
        // Three-way rather than "details or else list": an extra tab's URL is neither, and the old else
        // branch lit the List link up while the extra tab's own screen was on display.
        const openTab = this.entityDescriptor().extraTabs.find((tab) => tab.segment === this.formNavigator.activeTabSegment());
        if (openTab) this.store.tabIsActive(this.tabName(openTab));
      } else {
        this.store.tabIsActive(this.listTabName());
      }
    });
  }
}
