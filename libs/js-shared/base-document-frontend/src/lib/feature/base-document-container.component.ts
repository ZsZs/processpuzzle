import { Component, inject } from '@angular/core';
import { BaseEntityContainerComponent, BaseEntityDescriptor } from '@processpuzzle/base-entity';
import { createDocumentDescriptor } from '../domain/base-document.descriptors';
import { BaseDocumentStore } from '../domain/base-document.store';

/**
 * Wraps the generic document screens and binds the document store to the descriptor used by the tab bar.
 * The shared descriptor declares the document-specific tabs for both these screens and facade-generated routes.
 */
@Component({
  selector: 'pp-base-document-container',
  standalone: true,
  imports: [BaseEntityContainerComponent],
  template: ` <base-entity-container [entityDescriptor]="entityDescriptor"></base-entity-container> `,
})
export class BaseDocumentContainerComponent {
  protected readonly entityDescriptor: BaseEntityDescriptor;

  private readonly store = inject(BaseDocumentStore);

  constructor() {
    // BaseEntityTabsComponent takes its store from the descriptor it is handed, so the descriptor built
    // here has to carry this container's store. DocumentFacade binds its own descriptor instance instead.
    this.entityDescriptor = createDocumentDescriptor();
    this.entityDescriptor.store = this.store;
  }
}
