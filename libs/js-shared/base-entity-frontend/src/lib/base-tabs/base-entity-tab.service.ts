import { inject, Injectable } from '@angular/core';
import { BaseEntityDescriptor, EntityTabDescriptor } from '../base-entity/base-entity.descriptor';
import { BaseEntityDescriptorRegistry } from '../base-entity-facade/base-entity-descriptor.registry';
import { aggregateChainOf, EmbeddedBreadcrumbLevel } from '../base-entity-embedded/embedded-route-context';
import { BaseFormNavigatorSingletonStore, RouteSegments, snakeCaseName } from '../base-form-navigator/base-form-navigator.store';
import { BaseUrlSegments } from '../base-form-navigator/base-url-segments';

/** A section of an entity's screens: its list, its details form, or the segment of one of its extra tabs. */
export type EntityTabSection = string;

export const LIST_SECTION: EntityTabSection = BaseUrlSegments.ListForm;
export const DETAILS_SECTION: EntityTabSection = BaseUrlSegments.DetailsForm;

/** The entity a tab bar is about: the one the bar is mounted for, or the embedded child of it that is on display. */
export interface EntityTabSubject {
  entityName: string;
  descriptor: BaseEntityDescriptor | undefined;
  /** Set for an embedded child only: its level of the URL, which carries the row on display, if one is named. */
  level?: EmbeddedBreadcrumbLevel;
  /** The entity containing the embedded child. */
  parent?: BaseEntityDescriptor;
}

/**
 * The one place a tab bar asks what it is about and where its tabs lead. The label, the links, the disabled and active
 * states and the navigation of every tab follow from {@link subjectOf}, so no tab can disagree with another.
 */
@Injectable({ providedIn: 'root' })
export class BaseEntityTabService {
  private readonly formNavigator = inject(BaseFormNavigatorSingletonStore);
  private readonly descriptorRegistry = inject(BaseEntityDescriptorRegistry);

  /**
   * The innermost entity of the URL when it is part of `owner`'s aggregate, `owner` otherwise. Another entity's screens
   * hosted inside one of the owner's tabs (the designer's Preview) are not part of the aggregate: they are that tab.
   */
  subjectOf(owner: BaseEntityDescriptor): EntityTabSubject {
    const chain = this.formNavigator.breadcrumb();
    const innermost = chain.at(-1);
    if (innermost && innermost.entityName !== owner.entityName) {
      const descriptorOf = (entityName: string) => (entityName === owner.entityName ? owner : this.descriptorRegistry.getDescriptor(entityName));
      if (aggregateChainOf(chain, descriptorOf).some((level) => level.entityName === owner.entityName)) {
        const parent = chain.at(-2);
        return { entityName: innermost.entityName, descriptor: descriptorOf(innermost.entityName), level: innermost, parent: parent && descriptorOf(parent.entityName) };
      }
    }
    return { entityName: owner.entityName, descriptor: owner };
  }

  /** A method, not a signal: contributed tabs are written into the descriptor's array in place. */
  extraTabsOf(subject: EntityTabSubject): EntityTabDescriptor[] {
    return subject.descriptor?.extraTabs ?? [];
  }

  /** Every section but the list needs a row: the owner's current one, or the embedded child's named in the URL. */
  isAvailable(subject: EntityTabSubject, section: EntityTabSection, hasCurrentEntity: boolean): boolean {
    if (section === LIST_SECTION) return true;
    return subject.level ? subject.level.entityId !== undefined : hasCurrentEntity;
  }

  /** The section on display, `undefined` when the URL names none this bar knows. */
  activeSectionOf(owner: BaseEntityDescriptor): EntityTabSection | undefined {
    const subject = this.subjectOf(owner);
    const segment = this.formNavigator.activeRouteSegment();

    // Another entity's screens inside one of the owner's tabs keep that tab active.
    if (!subject.level && !this.formNavigator.showsScreenOf(owner.entityName)) {
      const segments = this.formNavigator.determineCurrentUrl().split('/');
      const hosting = owner.extraTabs.find((tab) => segments.includes(tab.segment));
      if (hosting) return hosting.segment;
    }

    if (segment === RouteSegments.DETAILS_ROUTE) return DETAILS_SECTION;
    if (segment === RouteSegments.ENTITY_TAB_ROUTE) {
      const activeTab = this.formNavigator.activeTabSegment();
      return this.extraTabsOf(subject).find((tab) => tab.segment === activeTab)?.segment;
    }
    return LIST_SECTION;
  }

  async open(owner: BaseEntityDescriptor, section: EntityTabSection, currentOwnerId: string | undefined): Promise<void> {
    const subject = this.subjectOf(owner);

    if (section === LIST_SECTION) {
      if (subject.level?.baseUrl.endsWith('/' + BaseUrlSegments.DetailsForm)) await this.openListBesideParentForm(subject, subject.level.baseUrl);
      else await this.formNavigator.navigateToList(subject.entityName);
      return;
    }

    const id = subject.level ? subject.level.entityId : (currentOwnerId ?? BaseUrlSegments.NewEntity);
    if (id === undefined) return;

    if (section === DETAILS_SECTION) await this.formNavigator.navigateToDetails(subject.entityName, id);
    else await this.formNavigator.navigateToTab(subject.entityName, id, section);
  }

  /**
   * The list of an embedded child reached through its parent's form. A parent that `canContextObject` lists its parts
   * straight from its own address (`race/<id>/lap/list`, without `details`); any other parent lists them on its form.
   */
  private async openListBesideParentForm(subject: EntityTabSubject, parentFormUrl: string): Promise<void> {
    if (!subject.parent?.canContextObject) return this.formNavigator.navigateToUrl(parentFormUrl);

    const parentUrl = parentFormUrl.slice(0, -(BaseUrlSegments.DetailsForm.length + 1));
    await this.formNavigator.navigateToUrl(`${parentUrl}/${snakeCaseName(subject.entityName)}/${BaseUrlSegments.ListForm}`);
  }
}
