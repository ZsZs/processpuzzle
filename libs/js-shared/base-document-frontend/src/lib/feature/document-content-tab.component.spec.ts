import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { NGXLogger, RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { DocumentContentTabComponent } from './document-content-tab.component';
import { DocumentEditorComponent } from './document-editor/document-editor.component';
import { DocumentContentStore } from './document-editor/document-content.store';

const SERVICE_ROOT = 'http://localhost:3000/organizations/processpuzzle-testbed';

describe('DocumentContentTabComponent', () => {
  let fixture: ComponentFixture<DocumentContentTabComponent>;
  let controller: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: NGXLogger, useValue: { trace: vi.fn(), debug: vi.fn(), info: vi.fn(), warn: vi.fn(), error: vi.fn(), fatal: vi.fn() } },
        // Flat dotted keys: TestTranslocoLoader drops nested objects when no scope is configured.
        provideTranslocoTesting({
          translations: {
            en: {
              'base_document.document.content.loading': 'Loading content…',
              'base_document.document.content.add_text_block': 'Add text block',
              'base_document.document.content.language': 'Language',
              'base_document.document.content.publish': 'Publish',
              'base_document.document.content.publishing': 'Publishing…',
              'base_document.document.content.published': 'Translation published',
              'base_document.document.content.status.label': 'Publication status',
              'base_document.document.content.status.not_created': 'Not created',
              'base_document.document.content.status.draft': 'Draft',
              'base_document.document.content.status.published': 'Published',
              'base_document.document.content.status.published_with_draft_changes': 'Published with draft changes',
            },
          },
        }),
        { provide: RUNTIME_CONFIGURATION, useValue: { BASE_CONFIGURATION: { BACKEND_SERVICE_ROOT: SERVICE_ROOT } } },
      ],
    });
    fixture = TestBed.createComponent(DocumentContentTabComponent);
    controller = TestBed.inject(HttpTestingController);
  });

  /** The store issues its own `load({})` on init; the content tab's own request is the translation GET. */
  function expectTranslationRequest(documentId = 'q3-plan', locale = 'en') {
    return controller.expectOne((candidate) => candidate.url === `${SERVICE_ROOT}/documents/${documentId}/translations/${locale}`);
  }

  async function render(documentId = 'q3-plan') {
    fixture.componentRef.setInput('entityId', documentId);
    fixture.detectChanges();
    await fixture.whenStable();
  }

  /** The fire-and-forget initial fetch settles on the following event-loop turn. */
  async function settleAndRender() {
    await new Promise<void>((resolve) => setTimeout(resolve, 0));
    fixture.detectChanges();
  }

  function editor(): DocumentEditorComponent | null {
    return fixture.debugElement.query(By.directive(DocumentEditorComponent))?.componentInstance ?? null;
  }

  function requiredEditor(): DocumentEditorComponent {
    const component = editor();
    if (!component) throw new Error('Document editor is not mounted');
    return component;
  }

  function editedBlocks() {
    return fixture.debugElement.query(By.directive(DocumentEditorComponent)).injector.get(DocumentContentStore).blocks();
  }

  /**
   * The blocks can only come from this call. `listDocuments` returns `DocumentSummary`, which the contract
   * defines as the metadata "minus block content", and the generic store loads through exactly that — so
   * reading blocks off the entity in the store would always show an empty document.
   */
  it('fetches the locale draft translation and feeds its blocks to the editor', async () => {
    await render();

    const request = expectTranslationRequest();
    expect(request.request.method).toBe('GET');
    expect(request.request.params.get('draft')).toBe('true');
    request.flush({ locale: 'en', status: 'DRAFT', blocks: [{ id: 'intro', kind: 'TEXT', content: { type: 'doc', content: [] } }] });
    await settleAndRender();

    expect(editor()?.blocks()).toHaveLength(1);
    expect(editor()?.locale()).toBe('en');
    expect(editor()?.documentId()).toBe('q3-plan');
    expect(fixture.nativeElement.querySelector('[data-testid="document-publication-status"]')?.dataset.status).toBe('DRAFT');
    expect(fixture.nativeElement.textContent).toContain('Draft');
  });

  it('displays the backend status when the published locale has draft changes', async () => {
    await render();
    expectTranslationRequest().flush({ locale: 'en', status: 'PUBLISHED_WITH_DRAFT_CHANGES', blocks: [] });
    await settleAndRender();

    const status = fixture.nativeElement.querySelector('[data-testid="document-publication-status"]') as HTMLElement;
    expect(status.dataset['status']).toBe('PUBLISHED_WITH_DRAFT_CHANGES');
    expect(status.textContent).toContain('Published with draft changes');
  });

  it('loads the selected supported language into the editor', async () => {
    await render();
    expectTranslationRequest().flush({ locale: 'en', status: 'DRAFT', blocks: [] });
    await settleAndRender();

    const selector = fixture.nativeElement.querySelector('[data-testid="document-content-locale"]') as HTMLSelectElement;
    selector.value = 'de';
    selector.dispatchEvent(new Event('change'));
    fixture.detectChanges();

    const request = expectTranslationRequest('q3-plan', 'de');
    expect(request.request.method).toBe('GET');
    request.flush({ locale: 'de', status: 'DRAFT', blocks: [{ id: 'intro-de', kind: 'TEXT' }] });
    await settleAndRender();

    expect(editor()?.locale()).toBe('de');
    expect(editor()?.blocks().map((block) => block.id)).toEqual(['intro-de']);
  });

  it('publishes the selected locale translation', async () => {
    await render();
    expectTranslationRequest().flush({ locale: 'en', status: 'DRAFT', blocks: [] });
    await settleAndRender();

    const publishButton = fixture.nativeElement.querySelector('[data-testid="document-publish"]') as HTMLButtonElement;
    expect(publishButton.disabled).toBe(false);
    publishButton.click();

    const request = controller.expectOne(`${SERVICE_ROOT}/documents/q3-plan/translations/en/publish`);
    expect(request.request.method).toBe('POST');
    request.flush({ locale: 'en', status: 'PUBLISHED', blocks: [] });
    await settleAndRender();

    expect(fixture.nativeElement.textContent).toContain('Translation published');
    const status = fixture.nativeElement.querySelector('[data-testid="document-publication-status"]') as HTMLElement;
    expect(status.dataset['status']).toBe('PUBLISHED');
    expect(status.textContent).toContain('Published');
  });

  it('shows draft changes after editing a published translation', async () => {
    await render();
    expectTranslationRequest().flush({ locale: 'en', status: 'PUBLISHED', blocks: [] });
    await settleAndRender();

    const append = requiredEditor().onAddTextBlock();
    controller.expectOne(`${SERVICE_ROOT}/documents/q3-plan/translations/en/blocks`).flush({ id: 'intro', kind: 'TEXT' });
    await append;
    await settleAndRender();

    const status = fixture.nativeElement.querySelector('[data-testid="document-publication-status"]') as HTMLElement;
    expect(status.dataset['status']).toBe('PUBLISHED_WITH_DRAFT_CHANGES');
    expect(status.textContent).toContain('Published with draft changes');
  });

  it('enables publishing a locale after the editor creates its first draft', async () => {
    await render();
    expectTranslationRequest().flush(
      { errorId: 'document.translation.not-found', errorText: 'No translation for this locale' },
      { status: 404, statusText: 'Not Found' },
    );
    await settleAndRender();

    const publishButton = fixture.nativeElement.querySelector('[data-testid="document-publish"]') as HTMLButtonElement;
    expect(publishButton.disabled).toBe(true);

    const append = requiredEditor().onAddTextBlock();
    controller.expectOne(`${SERVICE_ROOT}/documents/q3-plan/translations`).flush({ locale: 'en', status: 'DRAFT', blocks: [] });
    await new Promise<void>((resolve) => setTimeout(resolve, 0));
    controller.expectOne(`${SERVICE_ROOT}/documents/q3-plan/translations/en/blocks`).flush({ id: 'intro', kind: 'TEXT' });
    await append;
    fixture.detectChanges();

    expect(publishButton.disabled).toBe(false);
    expect(editedBlocks().map((block) => block.id)).toEqual(['intro']);
    const status = fixture.nativeElement.querySelector('[data-testid="document-publication-status"]') as HTMLElement;
    expect(status.dataset['status']).toBe('DRAFT');
    expect(status.textContent).toContain('Draft');
  });

  /**
   * 404 is the contract's documented answer for a locale that has never been translated. That is an empty
   * editor with a working Add button, not a failure — the first append creates the draft.
   */
  it('treats a missing translation as an empty draft rather than an error', async () => {
    await render();

    expectTranslationRequest().flush(
      { errorId: 'document.translation.not-found', errorText: 'No translation for this locale' },
      { status: 404, statusText: 'Not Found' },
    );
    await settleAndRender();

    expect(editor()).not.toBeNull();
    expect(editor()?.blocks()).toEqual([]);
    expect(editor()?.translationExists()).toBe(false);
    const status = fixture.nativeElement.querySelector('[data-testid="document-publication-status"]') as HTMLElement;
    expect(status.dataset['status']).toBe('');
    expect(status.textContent).toContain('Not created');
  });

  /** A 403 on a document the user may not read is a real failure, and is not silently shown as empty content. */
  it('surfaces any other failure instead of rendering an empty editor', async () => {
    await render();

    expectTranslationRequest().flush({ message: 'forbidden' }, { status: 403, statusText: 'Forbidden' });
    await settleAndRender();

    expect(editor()).toBeNull();
    expect(fixture.nativeElement.querySelector('[role="alert"]')).not.toBeNull();
  });

  it('surfaces a 404 for a missing document instead of treating it as an uncreated translation', async () => {
    await render();

    expectTranslationRequest().flush(
      { errorId: 'document.not-found', errorText: 'Document not found' },
      { status: 404, statusText: 'Not Found' },
    );
    await settleAndRender();

    expect(editor()).toBeNull();
    expect(fixture.nativeElement.querySelector('[role="alert"]')).not.toBeNull();
    expect(fixture.nativeElement.textContent).not.toContain('Not created');
    expect(fixture.nativeElement.querySelector('[role="alert"]')?.textContent).toContain('Document not found');
  });
});
